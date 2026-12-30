package digital.tonima.core.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidGoogleAuthRepositoryTest {
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kairos_google_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `completeSignIn persists account and fetchGoogleCalendars parses calendars`() =
        runTest {
            val client =
                fakeOkHttpClient { method, url ->
                    when {
                        url.endsWith("/oauth2/v3/userinfo") ->
                            200 to """{"email":"ana@example.com","name":"Ana Silva"}"""
                        url.endsWith("/users/me/calendarList") ->
                            200 to
                                """{"items":[{"id":"primary","summary":"Pessoal",""" +
                                """"backgroundColor":"#4285F4","accessRole":"owner"}]}"""
                        url.contains("/events") && method == "POST" ->
                            200 to """{"id":"evt_created"}"""
                        url.contains("/events") ->
                            200 to
                                """{"items":[{"id":"evt1","summary":"Daily",""" +
                                """"start":{"dateTime":"2026-12-28T10:00:00Z"},""" +
                                """"end":{"dateTime":"2026-12-28T10:30:00Z"},""" +
                                """"hangoutLink":"https://meet.google.com/abc-defg-hij"}]}"""
                        else -> 404 to "{}"
                    }
                }
            val repo =
                AndroidGoogleAuthRepositoryImpl(
                    context = context,
                    okHttpClient = client,
                    baseApiUrl = "https://mock.local",
                    baseCalendarUrl = "https://mock.local/calendar/v3",
                )

            val signInResult = repo.completeSignIn("token-123")
            assertTrue(signInResult.exceptionOrNull()?.stackTraceToString().orEmpty(), signInResult.isSuccess)
            assertEquals("ana@example.com", repo.account.value.email)
            assertEquals("Ana Silva", repo.account.value.displayName)
            assertTrue(repo.account.value.isSignedIn)

            val calendars = repo.fetchGoogleCalendars()
            assertEquals(1, calendars.size)
            assertEquals("Pessoal", calendars.first().displayName)
            assertTrue(calendars.first().id >= AndroidGoogleAuthRepositoryImpl.GOOGLE_CALENDAR_ID_OFFSET)

            val events = repo.fetchGoogleEventsForMonth(1_760_000_000_000L, 1_800_000_000_000L)
            assertEquals(1, events.size)
            assertEquals("Daily", events.first().title)
            assertEquals("https://meet.google.com/abc-defg-hij", events.first().meetingUrl)

            val createdId =
                repo.insertGoogleEvent(
                    calendarId = calendars.first().id,
                    title = "Novo",
                    description = null,
                    location = null,
                    startTime = 1_767_000_000_000L,
                    endTime = 1_767_003_600_000L,
                    isAllDay = false,
                )
            assertNotNull(createdId)

            repo.signOut()
            assertFalse(repo.account.value.isSignedIn)
        }

    @Test
    fun `completeSignIn returns GoogleAuthUnauthorizedException on HTTP 401`() =
        runTest {
            val client = fakeOkHttpClient { _, _ -> 401 to """{"error":"invalid_token"}""" }
            val repo =
                AndroidGoogleAuthRepositoryImpl(
                    context = context,
                    okHttpClient = client,
                    baseApiUrl = "https://mock.local",
                    baseCalendarUrl = "https://mock.local/calendar/v3",
                )

            val result = repo.completeSignIn("revoked-token")
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is GoogleAuthUnauthorizedException)
        }

    @Test
    fun `fetchGoogleCalendars clears local session on HTTP 401`() =
        runTest {
            val client =
                fakeOkHttpClient { _, url ->
                    when {
                        url.endsWith("/oauth2/v3/userinfo") ->
                            200 to """{"email":"ana@example.com","name":"Ana Silva"}"""
                        url.endsWith("/users/me/calendarList") ->
                            401 to """{"error":"invalid_token"}"""
                        else -> 404 to "{}"
                    }
                }
            val repo =
                AndroidGoogleAuthRepositoryImpl(
                    context = context,
                    okHttpClient = client,
                    baseApiUrl = "https://mock.local",
                    baseCalendarUrl = "https://mock.local/calendar/v3",
                )

            assertTrue(repo.completeSignIn("token-123").isSuccess)
            assertTrue(repo.account.value.isSignedIn)

            val calendars = repo.fetchGoogleCalendars()
            assertTrue(calendars.isEmpty())
            assertFalse(repo.account.value.isSignedIn)
            assertEquals(null, repo.getCurrentAccessToken())
        }

    private fun fakeOkHttpClient(handler: (String, String) -> Pair<Int, String>): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val (code, body) = handler(req.method, req.url.toString())
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code in 200..299) "OK" else "ERR")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
}
