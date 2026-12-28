package digital.tonima.kairos.shared.ics

import digital.tonima.kairos.core.model.Event
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

data class KmpIcsParsedEvent(
    val event: Event,
    val description: String? = null,
    val rrule: String? = null,
    val uid: String? = null,
)

@OptIn(ExperimentalTime::class)
object KmpIcsParser {
    private const val MILLIS_PER_SECOND = 1_000L
    private const val DEFAULT_TIMED_DURATION_MS = 3_600_000L
    private const val DEFAULT_ALL_DAY_DURATION_MS = 86_400_000L
    private const val MAX_RRULE_OCCURRENCES = 500
    private const val COMPACT_DATE_LEN = 8
    private const val COMPACT_DATETIME_LEN = 15

    private val MEETING_URL_REGEX =
        Regex(
            "https?://(?:meet\\.google\\.com/[A-Za-z0-9-]+|" +
                "[A-Za-z0-9.-]*zoom\\.us/j/[^\\s\"<>]+|" +
                "teams\\.microsoft\\.com/l/meetup-join/[^\\s\"<>]+|" +
                "[A-Za-z0-9.-]*webex\\.com/[^\\s\"<>]+|" +
                "meet\\.jit\\.si/[^\\s\"<>]+)",
            RegexOption.IGNORE_CASE,
        )

    private val DURATION_REGEX =
        Regex("^P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$")

    fun parseIcs(content: String): List<Event> = parseIcsWithMetadata(content).map { it.event }

    fun parseIcsWithMetadata(content: String): List<KmpIcsParsedEvent> {
        val events = mutableListOf<KmpIcsParsedEvent>()
        val unfolded = content.replace(Regex("\\r?\\n[ \t]"), "")
        val lines = unfolded.lines()

        var inEvent = false
        var inAlarm = false
        var current = MutableEventState()

        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed == "BEGIN:VEVENT" -> {
                    inEvent = true
                    inAlarm = false
                    current = MutableEventState()
                }
                trimmed == "END:VEVENT" -> {
                    if (inEvent) {
                        current.toParsedEvent(events.size)?.let { events.add(it) }
                    }
                    inEvent = false
                    inAlarm = false
                }
                inEvent && trimmed == "BEGIN:VALARM" -> inAlarm = true
                inEvent && trimmed == "END:VALARM" -> inAlarm = false
                inEvent && !inAlarm -> applyField(trimmed, current)
            }
        }
        return events
    }

    fun expandOccurrences(
        parsed: KmpIcsParsedEvent,
        windowStartMillis: Long,
        windowEndMillis: Long,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<KmpIcsParsedEvent> {
        val rrule = parsed.rrule
        val base = parsed.event
        if (rrule.isNullOrBlank()) {
            val inWindow = base.endTime >= windowStartMillis && base.startTime <= windowEndMillis
            return if (inWindow) listOf(parsed) else emptyList()
        }

        val ruleParams = parseRruleParams(rrule)
        val freq = ruleParams["FREQ"]?.uppercase()
        if (freq == null) {
            return if (base.endTime >= windowStartMillis && base.startTime <= windowEndMillis) {
                listOf(parsed)
            } else {
                emptyList()
            }
        }

        val interval = (ruleParams["INTERVAL"]?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val maxCount =
            ruleParams["COUNT"]?.toIntOrNull()?.coerceIn(1, MAX_RRULE_OCCURRENCES)
                ?: MAX_RRULE_OCCURRENCES
        val untilMillis = ruleParams["UNTIL"]?.let { parseTime(it, null).first }?.takeIf { it > 0L }
        val byDays = ruleParams["BYDAY"]?.let(::parseByDays).orEmpty()
        val durationMs = (base.endTime - base.startTime).coerceAtLeast(DEFAULT_TIMED_DURATION_MS)
        val eventZone = if (base.isAllDay) TimeZone.UTC else timeZone

        val results = mutableListOf<KmpIcsParsedEvent>()
        var currentStart = Instant.fromEpochMilliseconds(base.startTime).toLocalDateTime(eventZone)
        var generatedCount = 0

        for (step in 0 until MAX_RRULE_OCCURRENCES * 4) {
            if (generatedCount >= maxCount) break
            val startMillis = currentStart.toInstant(eventZone).toEpochMilliseconds()
            if (untilMillis != null && startMillis > untilMillis) break
            if (startMillis > windowEndMillis) break

            if (freq == "WEEKLY" && byDays.isNotEmpty()) {
                val weekResults =
                    expandWeeklyStep(
                        baseDateTime = currentStart,
                        byDays = byDays,
                        eventZone = eventZone,
                        durationMs = durationMs,
                        parsed = parsed,
                        windowStartMillis = windowStartMillis,
                        windowEndMillis = windowEndMillis,
                        untilMillis = untilMillis,
                        remaining = maxCount - generatedCount,
                    )
                generatedCount += weekResults.totalChecked
                results.addAll(weekResults.inWindow)
                currentStart = advanceDateTime(currentStart, freq, interval)
                continue
            }

            generatedCount++
            val endMillis = startMillis + durationMs
            if (endMillis >= windowStartMillis && startMillis <= windowEndMillis) {
                val occurrenceId = abs((base.id.toString() + "_" + startMillis).hashCode().toLong())
                results.add(
                    parsed.copy(
                        event =
                            base.copy(
                                id = occurrenceId,
                                startTime = startMillis,
                                endTime = endMillis,
                                isRecurring = true,
                            ),
                    ),
                )
            }
            currentStart = advanceDateTime(currentStart, freq, interval)
        }
        return results
    }

    fun extractMeetingUrl(vararg sources: String?): String? {
        for (source in sources) {
            if (source.isNullOrBlank()) continue
            val match = MEETING_URL_REGEX.find(source)
            if (match != null) return match.value.trimEnd('.', ',', ')', ';')
        }
        return null
    }

    private data class WeeklyStepResult(
        val totalChecked: Int,
        val inWindow: List<KmpIcsParsedEvent>,
    )

    private fun expandWeeklyStep(
        baseDateTime: LocalDateTime,
        byDays: Set<DayOfWeek>,
        eventZone: TimeZone,
        durationMs: Long,
        parsed: KmpIcsParsedEvent,
        windowStartMillis: Long,
        windowEndMillis: Long,
        untilMillis: Long?,
        remaining: Int,
    ): WeeklyStepResult {
        val base = parsed.event
        val dayOffsetFromMonday = baseDateTime.dayOfWeek.ordinal
        val mondayDate = baseDateTime.date.plus(-dayOffsetFromMonday, DateTimeUnit.DAY)
        val inWindow = mutableListOf<KmpIcsParsedEvent>()
        var checked = 0

        for (offset in 0..6) {
            if (checked >= remaining) break
            val candidateDate = mondayDate.plus(offset, DateTimeUnit.DAY)
            if (candidateDate.dayOfWeek !in byDays) continue
            val candidateDateTime = LocalDateTime(candidateDate, baseDateTime.time)
            val startMillis = candidateDateTime.toInstant(eventZone).toEpochMilliseconds()
            if (startMillis < base.startTime) continue
            if (untilMillis != null && startMillis > untilMillis) break

            checked++
            val endMillis = startMillis + durationMs
            if (endMillis >= windowStartMillis && startMillis <= windowEndMillis) {
                val occurrenceId = abs((base.id.toString() + "_" + startMillis).hashCode().toLong())
                inWindow.add(
                    parsed.copy(
                        event =
                            base.copy(
                                id = occurrenceId,
                                startTime = startMillis,
                                endTime = endMillis,
                                isRecurring = true,
                            ),
                    ),
                )
            }
        }
        return WeeklyStepResult(checked, inWindow)
    }

    private fun advanceDateTime(
        dt: LocalDateTime,
        freq: String,
        interval: Int,
    ): LocalDateTime {
        val unit =
            when (freq) {
                "DAILY" -> DateTimeUnit.DAY
                "WEEKLY" -> DateTimeUnit.WEEK
                "MONTHLY" -> DateTimeUnit.MONTH
                "YEARLY" -> DateTimeUnit.YEAR
                else -> DateTimeUnit.DAY
            }
        val nextDate = dt.date.plus(interval, unit)
        return LocalDateTime(nextDate, dt.time)
    }

    private fun parseRruleParams(rrule: String): Map<String, String> =
        rrule
            .removePrefix("RRULE:")
            .split(';')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) {
                    null
                } else {
                    part.substring(0, idx).trim().uppercase() to part.substring(idx + 1).trim()
                }
            }.toMap()

    private fun parseByDays(raw: String): Set<DayOfWeek> =
        raw
            .split(',')
            .mapNotNull { token ->
                val code = token.trim().takeLast(2).uppercase()
                when (code) {
                    "MO" -> DayOfWeek.MONDAY
                    "TU" -> DayOfWeek.TUESDAY
                    "WE" -> DayOfWeek.WEDNESDAY
                    "TH" -> DayOfWeek.THURSDAY
                    "FR" -> DayOfWeek.FRIDAY
                    "SA" -> DayOfWeek.SATURDAY
                    "SU" -> DayOfWeek.SUNDAY
                    else -> null
                }
            }.toSet()

    private fun applyField(
        trimmedLine: String,
        current: MutableEventState,
    ) {
        val splitIndex = findPropertySeparatorIndex(trimmedLine)
        if (splitIndex == -1) return

        val keyPart = trimmedLine.substring(0, splitIndex)
        val valuePart = trimmedLine.substring(splitIndex + 1)
        val propName = keyPart.substringBefore(';').uppercase()

        when (propName) {
            "SUMMARY" -> current.title = valuePart
            "DTSTART" -> {
                val (time, allDay) = parseTime(valuePart, extractTzid(keyPart))
                current.startTime = time
                if (allDay) current.isAllDay = true
            }
            "DTEND" -> current.endTime = parseTime(valuePart, extractTzid(keyPart)).first
            "DURATION" -> current.durationMs = parseDurationMillis(valuePart)
            "LOCATION" -> current.location = valuePart
            "DESCRIPTION" -> current.description = valuePart
            "URL" -> current.url = valuePart
            "RRULE" -> current.rrule = valuePart
            "UID" -> current.uid = valuePart
        }
    }

    private fun findPropertySeparatorIndex(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ':' -> if (!inQuotes) return i
            }
        }
        return -1
    }

    private fun extractTzid(keyPart: String): String? =
        keyPart
            .split(";")
            .drop(1)
            .firstOrNull { it.startsWith("TZID=", ignoreCase = true) }
            ?.substringAfter("=")
            ?.trim('"')

    fun parseTime(
        value: String,
        tzid: String?,
    ): Pair<Long, Boolean> {
        val cleaned = value.trim()
        return when {
            cleaned.endsWith("Z") && cleaned.length >= COMPACT_DATETIME_LEN + 1 ->
                Pair(parseCompactDateTime(cleaned.dropLast(1), TimeZone.UTC), false)
            cleaned.length == COMPACT_DATE_LEN && cleaned.all { it.isDigit() } ->
                Pair(parseCompactDate(cleaned), true)
            cleaned.length >= COMPACT_DATETIME_LEN -> {
                val zone = resolveTimeZone(tzid)
                Pair(parseCompactDateTime(cleaned, zone), false)
            }
            else -> Pair(0L, false)
        }
    }

    private fun resolveTimeZone(tzid: String?): TimeZone {
        if (tzid.isNullOrBlank()) return TimeZone.currentSystemDefault()
        return try {
            TimeZone.of(tzid)
        } catch (_: IllegalArgumentException) {
            TimeZone.currentSystemDefault()
        }
    }

    private fun parseCompactDate(raw: String): Long {
        val year = raw.substring(0, 4).toIntOrNull() ?: return 0L
        val month = raw.substring(4, 6).toIntOrNull() ?: return 0L
        val day = raw.substring(6, 8).toIntOrNull() ?: return 0L
        return try {
            LocalDate(year, month, day).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        } catch (_: IllegalArgumentException) {
            0L
        }
    }

    private fun parseCompactDateTime(
        raw: String,
        zone: TimeZone,
    ): Long {
        val digits = raw.filter { it.isDigit() }
        if (digits.length < 14) return 0L
        val year = digits.substring(0, 4).toIntOrNull() ?: return 0L
        val month = digits.substring(4, 6).toIntOrNull() ?: return 0L
        val day = digits.substring(6, 8).toIntOrNull() ?: return 0L
        val hour = digits.substring(8, 10).toIntOrNull() ?: return 0L
        val minute = digits.substring(10, 12).toIntOrNull() ?: return 0L
        val second = digits.substring(12, 14).toIntOrNull() ?: return 0L
        return try {
            val dt = LocalDateTime(LocalDate(year, month, day), LocalTime(hour, minute, second))
            dt.toInstant(zone).toEpochMilliseconds()
        } catch (_: IllegalArgumentException) {
            0L
        }
    }

    private fun parseDurationMillis(value: String): Long? {
        val match = DURATION_REGEX.matchEntire(value.trim()) ?: return null
        val weeks = match.groupValues[1].toLongOrNull() ?: 0L
        val days = match.groupValues[2].toLongOrNull() ?: 0L
        val hours = match.groupValues[3].toLongOrNull() ?: 0L
        val minutes = match.groupValues[4].toLongOrNull() ?: 0L
        val seconds = match.groupValues[5].toLongOrNull() ?: 0L
        val totalSeconds = (((weeks * 7 + days) * 24 + hours) * 60 + minutes) * 60 + seconds
        return if (totalSeconds > 0L) totalSeconds * MILLIS_PER_SECOND else null
    }

    private class MutableEventState {
        var title = ""
        var startTime = 0L
        var endTime = 0L
        var durationMs: Long? = null
        var location: String? = null
        var description: String? = null
        var url: String? = null
        var rrule: String? = null
        var isAllDay = false
        var uid = ""

        fun toParsedEvent(eventIndex: Int): KmpIcsParsedEvent? {
            if (title.isEmpty() || startTime == 0L) return null
            val resolvedEndTime =
                when {
                    endTime > startTime -> endTime
                    durationMs != null -> startTime + (durationMs ?: 0L)
                    isAllDay -> startTime + DEFAULT_ALL_DAY_DURATION_MS
                    else -> startTime + DEFAULT_TIMED_DURATION_MS
                }
            val id =
                if (uid.isNotEmpty()) {
                    abs(uid.hashCode().toLong())
                } else {
                    Clock.System.now().toEpochMilliseconds() + eventIndex
                }
            val normalizedRrule =
                rrule
                    ?.trim()
                    ?.removePrefix("RRULE:")
                    ?.takeIf { it.contains("FREQ=", ignoreCase = true) }
            val decodedLocation = location?.let(::unescapeIcsText)
            val decodedDescription = description?.let(::unescapeIcsText)
            val decodedUrl = url?.let(::unescapeIcsText)
            val meetingUrl = extractMeetingUrl(decodedUrl, decodedLocation, decodedDescription)
            val event =
                Event(
                    id = id,
                    title = unescapeIcsText(title),
                    startTime = startTime,
                    endTime = resolvedEndTime,
                    isAllDay = isAllDay,
                    isRecurring = normalizedRrule != null,
                    location = decodedLocation,
                    meetingUrl = meetingUrl,
                )
            return KmpIcsParsedEvent(
                event = event,
                description = decodedDescription,
                rrule = normalizedRrule,
                uid = uid.takeIf { it.isNotBlank() },
            )
        }

        private fun unescapeIcsText(raw: String): String =
            raw
                .replace("\\n", "\n")
                .replace("\\N", "\n")
                .replace("\\,", ",")
                .replace("\\;", ";")
                .replace("\\\\", "\\")
    }
}
