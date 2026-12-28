package digital.tonima.kairos.shared.google

import digital.tonima.kairos.shared.platform.createPlatformHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GoogleCalendarApiServiceTest {
    @Test
    fun `parses RFC 3339 dateTime and all-day date`() {
        val api = GoogleCalendarApiService(createPlatformHttpClient())

        val timed = api.parseGoogleDateTime("2026-12-28T13:00:00Z", null)
        assertNotNull(timed)
        assertFalse(timed.second)
        assertEquals("2026-12-28T13:00:00Z", api.formatRfc3339Utc(timed.first))

        val allDay = api.parseGoogleDateTime(null, "2026-12-28")
        assertNotNull(allDay)
        assertTrue(allDay.second)
    }

    @Test
    fun `parses hex calendar color and builds OAuth authorization URL`() {
        val api = GoogleCalendarApiService(createPlatformHttpClient())
        assertEquals(0xFF9E69AF.toInt(), api.parseGoogleColor("#9e69af"))

        val oauth = GoogleOAuthService(createPlatformHttpClient())
        val url =
            oauth.buildAuthorizationUrl(
                clientId = "test-client-id",
                redirectUri = "http://127.0.0.1:8080/callback",
                codeChallenge = "challenge123",
                state = "state456",
            )
        assertTrue(url.contains("client_id=test-client-id"))
        assertTrue(url.contains("code_challenge=challenge123"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("access_type=offline"))
    }
}
