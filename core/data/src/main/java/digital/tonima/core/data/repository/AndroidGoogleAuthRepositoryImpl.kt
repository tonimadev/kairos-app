package digital.tonima.core.data.repository

import android.content.Context
import android.graphics.Color
import com.paulrybitskyi.hiltbinder.BindType
import dagger.hilt.android.qualifiers.ApplicationContext
import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import logcat.LogPriority
import logcat.logcat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@BindType(installIn = BindType.Component.SINGLETON, to = AndroidGoogleAuthRepository::class)
class AndroidGoogleAuthRepositoryImpl internal constructor(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val baseApiUrl: String = GOOGLE_APIS_BASE_URL,
    private val baseCalendarUrl: String = GOOGLE_CALENDAR_BASE_URL,
) : AndroidGoogleAuthRepository {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        context = context,
        okHttpClient = OkHttpClient(),
    )

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _account = MutableStateFlow(loadSavedAccount())
    override val account: StateFlow<AndroidGoogleAccount> = _account.asStateFlow()

    private val numericToGoogleCalendarId = ConcurrentHashMap<Long, String>()
    private val numericToCalendarColor = ConcurrentHashMap<Long, Int>()

    override fun getCurrentAccessToken(): String? = prefs.getString(KEY_ACCESS_TOKEN, null)

    private fun loadSavedAccount(): AndroidGoogleAccount {
        val token = prefs.getString(KEY_ACCESS_TOKEN, null)
        val email = prefs.getString(KEY_EMAIL, null)
        val displayName = prefs.getString(KEY_DISPLAY_NAME, null)
        return if (!token.isNullOrBlank()) {
            AndroidGoogleAccount(email = email, displayName = displayName, isSignedIn = true)
        } else {
            AndroidGoogleAccount()
        }
    }

    override suspend fun completeSignIn(
        accessToken: String,
        expiresInSeconds: Long,
    ): Result<AndroidGoogleAccount> =
        withContext(Dispatchers.IO) {
            val request =
                Request.Builder()
                    .url("$baseApiUrl/oauth2/v3/userinfo")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

            try {
                okHttpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = "Google userinfo failed with HTTP ${response.code}"
                        logcat(LogPriority.WARN) { msg }
                        val err =
                            if (response.code == HTTP_UNAUTHORIZED) {
                                GoogleAuthUnauthorizedException(msg)
                            } else {
                                IOException(msg)
                            }
                        return@withContext Result.failure(err)
                    }
                    val userInfo = JSONObject(body)
                    val email = userInfo.optString("email").takeIf { it.isNotBlank() }
                    val displayName = userInfo.optString("name").takeIf { it.isNotBlank() }
                    val expiresAt = System.currentTimeMillis() + (expiresInSeconds * MILLIS_PER_SECOND)
                    prefs.edit()
                        .putString(KEY_ACCESS_TOKEN, accessToken)
                        .putLong(KEY_EXPIRES_AT, expiresAt)
                        .putString(KEY_EMAIL, email)
                        .putString(KEY_DISPLAY_NAME, displayName)
                        .apply()
                    val signedIn =
                        AndroidGoogleAccount(
                            email = email,
                            displayName = displayName,
                            isSignedIn = true,
                        )
                    _account.value = signedIn
                    Result.success(signedIn)
                }
            } catch (e: IOException) {
                logcat(LogPriority.WARN) { "Network error completing Google sign-in: ${e.message}" }
                Result.failure(e)
            } catch (e: JSONException) {
                logcat(LogPriority.WARN) { "Invalid Google userinfo JSON: ${e.message}" }
                Result.failure(e)
            }
        }

    override suspend fun fetchGoogleCalendars(): List<DeviceCalendar> =
        withContext(Dispatchers.IO) {
            val token = validAccessToken() ?: return@withContext emptyList()
            val request =
                Request.Builder()
                    .url("$baseCalendarUrl/users/me/calendarList")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()

            val result =
                try {
                    okHttpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            logcat(LogPriority.WARN) { "Google calendarList failed: HTTP ${response.code}" }
                            if (response.code == HTTP_UNAUTHORIZED) {
                                clearLocalSession()
                            }
                            emptyList()
                        } else {
                            val body = response.body?.string().orEmpty()
                            parseCalendarsJson(body)
                        }
                    }
                } catch (e: IOException) {
                    logcat(LogPriority.WARN) { "Failed to fetch Google calendars: ${e.message}" }
                    emptyList()
                } catch (e: JSONException) {
                    logcat(LogPriority.WARN) { "Failed to parse Google calendars: ${e.message}" }
                    emptyList()
                }
            result
        }

    override suspend fun fetchGoogleEventsForMonth(
        yearMonthStartMillis: Long,
        yearMonthEndMillis: Long,
        allowedCalendarIds: List<Long>,
    ): List<Event> =
        withContext(Dispatchers.IO) {
            val token = validAccessToken() ?: return@withContext emptyList()
            if (numericToGoogleCalendarId.isEmpty()) {
                fetchGoogleCalendars()
            }
            val targetCalendars =
                if (allowedCalendarIds.isEmpty()) {
                    numericToGoogleCalendarId.entries.toList()
                } else {
                    numericToGoogleCalendarId.entries.filter { it.key in allowedCalendarIds }
                }

            val timeMin = URLEncoder.encode(Instant.ofEpochMilli(yearMonthStartMillis).toString(), "UTF-8")
            val timeMax = URLEncoder.encode(Instant.ofEpochMilli(yearMonthEndMillis).toString(), "UTF-8")
            val collected = mutableListOf<Event>()
            for ((numericCalId, googleCalId) in targetCalendars) {
                val encodedCalId = URLEncoder.encode(googleCalId, "UTF-8")
                val url =
                    "$baseCalendarUrl/calendars/$encodedCalId/events" +
                        "?singleEvents=true&orderBy=startTime&timeMin=$timeMin&timeMax=$timeMax"
                collected += fetchEventsFromUrl(token, url, numericToCalendarColor[numericCalId] ?: DEFAULT_COLOR)
            }
            collected
        }

    private fun fetchEventsFromUrl(
        token: String,
        url: String,
        calendarColor: Int,
    ): List<Event> {
        val request =
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    logcat(LogPriority.WARN) { "Google events fetch failed: HTTP ${response.code}" }
                    if (response.code == HTTP_UNAUTHORIZED) {
                        clearLocalSession()
                    }
                    emptyList()
                } else {
                    val body = response.body?.string().orEmpty()
                    parseEventsJson(body, calendarColor)
                }
            }
        } catch (e: IOException) {
            logcat(LogPriority.WARN) { "Network error fetching Google events: ${e.message}" }
            emptyList()
        } catch (e: JSONException) {
            logcat(LogPriority.WARN) { "JSON error parsing Google events: ${e.message}" }
            emptyList()
        }
    }

    private fun parseCalendarsJson(body: String): List<DeviceCalendar> {
        val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
        val accountEmail = _account.value.email ?: "Google"
        return buildList(items.length()) {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val summary = item.optString("summary").takeIf { it.isNotBlank() } ?: id
                val color = parseHexColor(item.optString("backgroundColor").takeIf { it.isNotBlank() })
                val accessRole = item.optString("accessRole")
                val numericId = toGoogleCalendarNumericId(id)
                numericToGoogleCalendarId[numericId] = id
                numericToCalendarColor[numericId] = color
                add(
                    DeviceCalendar(
                        id = numericId,
                        displayName = summary,
                        accountName = accountEmail,
                        color = color,
                        isWritable = accessRole == "owner" || accessRole == "writer",
                    ),
                )
            }
        }
    }

    private fun parseEventsJson(
        body: String,
        calendarColor: Int,
    ): List<Event> {
        val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
        return buildList(items.length()) {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                mapGoogleEvent(item, calendarColor)?.let { add(it) }
            }
        }
    }

    private fun mapGoogleEvent(
        item: JSONObject,
        calendarColor: Int,
    ): Event? {
        val id = item.optString("id")
        val isSkipped = item.optString("status") == "cancelled" || item.optString("transparency") == "transparent"
        if (id.isBlank() || isSkipped) {
            return null
        }
        val startObj = item.optJSONObject("start")
        val endObj = item.optJSONObject("end")
        val isAllDay =
            startObj != null &&
                !startObj.optString("date").isNullOrBlank() &&
                startObj.optString("dateTime").isNullOrBlank()
        val startMillis = parseGoogleTime(startObj) ?: return null
        val endMillis = parseGoogleTime(endObj) ?: startMillis
        val description = item.optString("description").takeIf { it.isNotBlank() }
        val location = item.optString("location").takeIf { it.isNotBlank() }
        val meetingUrl =
            item.optString("hangoutLink").takeIf { it.isNotBlank() }
                ?: extractConferenceVideoUri(item.optJSONObject("conferenceData"))
                ?: extractMeetingLink(description, location)
        return Event(
            id = toGoogleEventNumericId(id),
            title = item.optString("summary"),
            startTime = startMillis,
            endTime = endMillis,
            isRecurring = item.optString("recurringEventId").isNotBlank(),
            isAllDay = isAllDay,
            calendarColor = calendarColor,
            meetingUrl = meetingUrl,
            location = location,
        )
    }

    private fun extractConferenceVideoUri(conferenceData: JSONObject?): String? {
        val entryPoints = conferenceData?.optJSONArray("entryPoints") ?: return null
        for (i in 0 until entryPoints.length()) {
            val entry = entryPoints.optJSONObject(i) ?: continue
            if (entry.optString("entryPointType") == "video") {
                val uri = entry.optString("uri")
                if (uri.isNotBlank()) return uri
            }
        }
        return null
    }

    override suspend fun insertGoogleEvent(
        calendarId: Long,
        title: String,
        description: String?,
        location: String?,
        startTime: Long,
        endTime: Long,
        isAllDay: Boolean,
    ): Long? =
        withContext(Dispatchers.IO) {
            val token = validAccessToken() ?: return@withContext null
            val googleCalId = numericToGoogleCalendarId[calendarId] ?: return@withContext null
            val payload =
                JSONObject().apply {
                    put("summary", title)
                    if (!description.isNullOrBlank()) put("description", description)
                    if (!location.isNullOrBlank()) put("location", location)
                    put(
                        "start",
                        JSONObject().apply {
                            if (isAllDay) {
                                put("date", toIsoDate(startTime))
                            } else {
                                put("dateTime", Instant.ofEpochMilli(startTime).toString())
                            }
                        },
                    )
                    put(
                        "end",
                        JSONObject().apply {
                            if (isAllDay) {
                                put("date", toIsoDate(endTime))
                            } else {
                                put("dateTime", Instant.ofEpochMilli(endTime).toString())
                            }
                        },
                    )
                }
            val encodedCalId = URLEncoder.encode(googleCalId, "UTF-8")
            val requestBody = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
            val request =
                Request.Builder()
                    .url("$baseCalendarUrl/calendars/$encodedCalId/events")
                    .header("Authorization", "Bearer $token")
                    .post(requestBody)
                    .build()

            try {
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        logcat(LogPriority.WARN) { "Google insertEvent failed: HTTP ${response.code}" }
                        null
                    } else {
                        val body = response.body?.string().orEmpty()
                        val createdId = JSONObject(body).optString("id")
                        if (createdId.isNotBlank()) toGoogleEventNumericId(createdId) else null
                    }
                }
            } catch (e: IOException) {
                logcat(LogPriority.WARN) { "Network error inserting Google event: ${e.message}" }
                null
            } catch (e: JSONException) {
                logcat(LogPriority.WARN) { "JSON error parsing created Google event: ${e.message}" }
                null
            }
        }

    override suspend fun signOut() {
        withContext(Dispatchers.IO) {
            val token = prefs.getString(KEY_ACCESS_TOKEN, null)
            if (!token.isNullOrBlank()) {
                val encodedToken = URLEncoder.encode(token, "UTF-8")
                val request =
                    Request.Builder()
                        .url("$baseApiUrl/oauth2/v2/revoke?token=$encodedToken")
                        .post("".toRequestBody(null))
                        .build()
                try {
                    okHttpClient.newCall(request).execute().close()
                } catch (e: IOException) {
                    logcat(LogPriority.DEBUG) { "Google token revoke failed (ignored): ${e.message}" }
                }
            }
            clearLocalSession()
        }
    }

    private fun clearLocalSession() {
        prefs.edit().clear().apply()
        numericToGoogleCalendarId.clear()
        numericToCalendarColor.clear()
        _account.value = AndroidGoogleAccount()
    }

    private fun validAccessToken(): String? {
        val token = prefs.getString(KEY_ACCESS_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        return if (!token.isNullOrBlank() && (expiresAt == 0L || System.currentTimeMillis() < expiresAt)) {
            token
        } else {
            null
        }
    }

    private fun parseGoogleTime(dt: JSONObject?): Long? {
        val dateTime = dt?.optString("dateTime")?.takeIf { it.isNotBlank() }
        val date = dt?.optString("date")?.takeIf { it.isNotBlank() }
        return when {
            dateTime != null ->
                runCatching { Instant.parse(dateTime).toEpochMilli() }.getOrNull()
            date != null ->
                runCatching {
                    LocalDate.parse(
                        date,
                    ).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }.getOrNull()
            else -> null
        }
    }

    private fun toIsoDate(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()

    private fun parseHexColor(hex: String?): Int {
        if (hex.isNullOrBlank()) return DEFAULT_COLOR
        return try {
            Color.parseColor(hex)
        } catch (e: IllegalArgumentException) {
            logcat(LogPriority.DEBUG) { "Invalid Google calendar color $hex: ${e.message}" }
            DEFAULT_COLOR
        }
    }

    private fun extractMeetingLink(
        description: String?,
        location: String?,
    ): String? {
        if (description == null && location == null) return null
        val combined = "${description.orEmpty()} ${location.orEmpty()}"
        return MEETING_LINK_REGEX.find(combined)?.value
    }

    companion object {
        const val GOOGLE_CALENDAR_ID_OFFSET = 500_000L
        private const val GOOGLE_EVENT_ID_OFFSET = 900_000_000L
        private const val PREFS_NAME = "kairos_google_auth_prefs"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_EXPIRES_AT = "expires_at_ms"
        private const val KEY_EMAIL = "email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val GOOGLE_APIS_BASE_URL = "https://www.googleapis.com"
        private const val GOOGLE_CALENDAR_BASE_URL = "https://www.googleapis.com/calendar/v3"
        private const val MILLIS_PER_SECOND = 1_000L
        private const val HTTP_UNAUTHORIZED = 401
        private const val DEFAULT_COLOR = 0xFF4285F4.toInt()
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val MEETING_LINK_REGEX =
            listOf(
                """meet\.google\.com/[a-z]{3}-[a-z]{4}-[a-z]{3}""",
                """zoom\.us/(?:j|my)/[^\s"'<>]+""",
                """teams\.microsoft\.com/l/meetup-join/[^\s"'<>]+""",
            ).joinToString(
                separator = "|",
                prefix = """https?://(?:[a-zA-Z0-9-]+\.)*(?:""",
                postfix = ")",
            ).toRegex(RegexOption.IGNORE_CASE)

        fun toGoogleCalendarNumericId(googleCalendarId: String): Long =
            GOOGLE_CALENDAR_ID_OFFSET + (googleCalendarId.hashCode().toLong() and 0x7FFF_FFFFL)

        fun toGoogleEventNumericId(googleEventId: String): Long =
            GOOGLE_EVENT_ID_OFFSET + (googleEventId.hashCode().toLong() and 0x7FFF_FFFFL)
    }
}
