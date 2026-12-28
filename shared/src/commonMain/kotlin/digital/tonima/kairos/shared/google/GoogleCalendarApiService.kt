package digital.tonima.kairos.shared.google

import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.shared.ics.KmpIcsParser
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class GoogleCalendarApiService(
    private val httpClient: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listCalendars(accessToken: String): Result<List<GoogleCalendarRecord>> =
        try {
            val response =
                httpClient.get("$BASE_URL/users/me/calendarList") {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                Result.failure(IllegalStateException("Google Calendar list HTTP ${response.status.value}"))
            } else {
                val dto = json.decodeFromString<GoogleCalendarListDto>(raw)
                val records =
                    dto.items.map { item ->
                        val numericId = stableGoogleCalendarId(item.id)
                        val writable = item.accessRole == "owner" || item.accessRole == "writer"
                        GoogleCalendarRecord(
                            googleCalendarId = item.id,
                            deviceCalendar =
                                DeviceCalendar(
                                    id = numericId,
                                    displayName = item.summaryOverride ?: item.summary ?: item.id,
                                    accountName = "Google Calendar",
                                    color = parseGoogleColor(item.backgroundColor),
                                    isWritable = writable,
                                ),
                        )
                    }
                Result.success(records)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun listEvents(
        accessToken: String,
        googleCalendarId: String,
        calendarNumericId: Long,
        calendarColor: Int,
        timeMinMillis: Long,
        timeMaxMillis: Long,
    ): Result<List<GoogleEventRecord>> =
        try {
            val encodedCalId = googleCalendarId.encodeURLPathPart()
            val urlBuilder = URLBuilder("$BASE_URL/calendars/$encodedCalId/events")
            urlBuilder.parameters.append("singleEvents", "true")
            urlBuilder.parameters.append("orderBy", "startTime")
            urlBuilder.parameters.append("maxResults", "250")
            urlBuilder.parameters.append("timeMin", formatRfc3339Utc(timeMinMillis))
            urlBuilder.parameters.append("timeMax", formatRfc3339Utc(timeMaxMillis))

            val response =
                httpClient.get(urlBuilder.buildString()) {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                Result.failure(IllegalStateException("Google Events HTTP ${response.status.value}"))
            } else {
                val dto = json.decodeFromString<GoogleEventsListDto>(raw)
                val records =
                    dto.items.mapNotNull { item ->
                        if (item.status == "cancelled") return@mapNotNull null
                        val (startMs, isAllDay) =
                            parseGoogleDateTime(item.start?.dateTime, item.start?.date)
                                ?: return@mapNotNull null
                        val endPair = parseGoogleDateTime(item.end?.dateTime, item.end?.date)
                        val endMs =
                            endPair?.first ?: if (isAllDay) startMs + 86_400_000L else startMs + 3_600_000L
                        val conferenceUri =
                            item.conferenceData
                                ?.entryPoints
                                ?.firstOrNull { it.entryPointType == "video" && !it.uri.isNullOrBlank() }
                                ?.uri
                        val meetingUrl =
                            item.hangoutLink?.takeIf { it.isNotBlank() }
                                ?: conferenceUri
                                ?: KmpIcsParser.extractMeetingUrl(item.location, item.description)
                        val numericEventId = stableGoogleEventId(item.id, startMs)
                        GoogleEventRecord(
                            googleEventId = item.id,
                            googleCalendarId = googleCalendarId,
                            calendarNumericId = calendarNumericId,
                            event =
                                Event(
                                    id = numericEventId,
                                    title = item.summary?.takeIf { it.isNotBlank() } ?: "Event",
                                    startTime = startMs,
                                    endTime = endMs,
                                    isAllDay = isAllDay,
                                    isRecurring = !item.recurringEventId.isNullOrBlank(),
                                    calendarColor = calendarColor,
                                    meetingUrl = meetingUrl,
                                    location = item.location?.takeIf { it.isNotBlank() },
                                ),
                        )
                    }
                Result.success(records)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun createEvent(
        accessToken: String,
        googleCalendarId: String,
        title: String,
        startMillis: Long,
        endMillis: Long,
        isAllDay: Boolean,
        location: String?,
        description: String?,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): Result<String> =
        try {
            val encodedCalId = googleCalendarId.encodeURLPathPart()
            val body =
                if (isAllDay) {
                    val startDate = Instant.fromEpochMilliseconds(startMillis).toLocalDateTime(TimeZone.UTC).date
                    val endDate = Instant.fromEpochMilliseconds(endMillis).toLocalDateTime(TimeZone.UTC).date
                    GoogleCreateEventDto(
                        summary = title,
                        location = location,
                        description = description,
                        start = GoogleEventTimeDto(date = startDate.toString()),
                        end = GoogleEventTimeDto(date = endDate.toString()),
                    )
                } else {
                    GoogleCreateEventDto(
                        summary = title,
                        location = location,
                        description = description,
                        start = GoogleEventTimeDto(dateTime = formatRfc3339Utc(startMillis), timeZone = timeZone.id),
                        end = GoogleEventTimeDto(dateTime = formatRfc3339Utc(endMillis), timeZone = timeZone.id),
                    )
                }

            val response =
                httpClient.post("$BASE_URL/calendars/$encodedCalId/events") {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                Result.failure(IllegalStateException("Create Google Event HTTP ${response.status.value}"))
            } else {
                val created = json.decodeFromString<GoogleEventDto>(raw)
                Result.success(created.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun deleteEvent(
        accessToken: String,
        googleCalendarId: String,
        googleEventId: String,
    ): Result<Unit> =
        try {
            val encodedCalId = googleCalendarId.encodeURLPathPart()
            val encodedEvId = googleEventId.encodeURLPathPart()
            val response =
                httpClient.delete("$BASE_URL/calendars/$encodedCalId/events/$encodedEvId") {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                }
            if (!response.status.isSuccess()) {
                Result.failure(IllegalStateException("Delete Google Event HTTP ${response.status.value}"))
            } else {
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    internal fun parseGoogleDateTime(
        dateTime: String?,
        date: String?,
    ): Pair<Long, Boolean>? {
        if (!dateTime.isNullOrBlank()) {
            return try {
                Instant.parse(dateTime).toEpochMilliseconds() to false
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        if (!date.isNullOrBlank()) {
            return try {
                LocalDate.parse(date).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() to true
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return null
    }

    internal fun formatRfc3339Utc(epochMillis: Long): String {
        val dt = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.UTC)
        val yyyy = dt.year.toString().padStart(4, '0')
        val mm = (dt.month.ordinal + 1).toString().padStart(2, '0')
        val dd = dt.day.toString().padStart(2, '0')
        val hh = dt.hour.toString().padStart(2, '0')
        val min = dt.minute.toString().padStart(2, '0')
        val ss = dt.second.toString().padStart(2, '0')
        return "$yyyy-$mm-${dd}T$hh:$min:${ss}Z"
    }

    internal fun parseGoogleColor(hex: String?): Int {
        val cleaned = hex?.removePrefix("#")?.trim().orEmpty()
        if (cleaned.length != 6) return DEFAULT_GOOGLE_COLOR
        val rgb = cleaned.toIntOrNull(16) ?: return DEFAULT_GOOGLE_COLOR
        return (0xFF shl 24) or rgb
    }

    private fun stableGoogleCalendarId(googleCalendarId: String): Long =
        GOOGLE_ID_OFFSET + abs(googleCalendarId.hashCode().toLong())

    private fun stableGoogleEventId(
        googleEventId: String,
        startMillis: Long,
    ): Long = GOOGLE_EVENT_ID_OFFSET + abs((googleEventId + "_" + startMillis).hashCode().toLong())

    @Serializable
    private data class GoogleCalendarListDto(
        val items: List<GoogleCalendarItemDto> = emptyList(),
    )

    @Serializable
    private data class GoogleCalendarItemDto(
        val id: String,
        val summary: String? = null,
        val summaryOverride: String? = null,
        val backgroundColor: String? = null,
        val accessRole: String? = null,
    )

    @Serializable
    private data class GoogleEventsListDto(
        val items: List<GoogleEventDto> = emptyList(),
    )

    @Serializable
    private data class GoogleEventDto(
        val id: String = "",
        val status: String? = null,
        val summary: String? = null,
        val location: String? = null,
        val description: String? = null,
        val hangoutLink: String? = null,
        val recurringEventId: String? = null,
        val start: GoogleEventTimeDto? = null,
        val end: GoogleEventTimeDto? = null,
        val conferenceData: GoogleConferenceDataDto? = null,
    )

    @Serializable
    private data class GoogleEventTimeDto(
        val dateTime: String? = null,
        val date: String? = null,
        val timeZone: String? = null,
    )

    @Serializable
    private data class GoogleConferenceDataDto(
        val entryPoints: List<GoogleEntryPointDto> = emptyList(),
    )

    @Serializable
    private data class GoogleEntryPointDto(
        val entryPointType: String? = null,
        val uri: String? = null,
    )

    @Serializable
    private data class GoogleCreateEventDto(
        val summary: String,
        val location: String? = null,
        val description: String? = null,
        val start: GoogleEventTimeDto,
        val end: GoogleEventTimeDto,
    )

    companion object {
        private const val BASE_URL = "https://www.googleapis.com/calendar/v3"
        private const val DEFAULT_GOOGLE_COLOR = 0xFF4285F4.toInt()
        private const val GOOGLE_ID_OFFSET = 500_000L
        private const val GOOGLE_EVENT_ID_OFFSET = 5_000_000L
    }
}
