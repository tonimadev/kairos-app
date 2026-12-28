package digital.tonima.kairos.shared.insights

import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.model.InsightsPeriod
import digital.tonima.kairos.shared.model.DailyMeetingBar
import digital.tonima.kairos.shared.model.MeetingInsightsSummary
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
object MeetingInsightsCalculator {
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val DEFAULT_DURATION_MINUTES = 30
    private const val BACK_TO_BACK_MS = 5 * 60_000L

    fun calculate(
        events: List<Event>,
        period: InsightsPeriod,
        anchorDate: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): MeetingInsightsSummary {
        val (rangeStart, rangeEnd) = resolveDateRange(period, anchorDate)
        val rangeStartMs = rangeStart.atStartOfDayIn(timeZone).toEpochMilliseconds()
        val rangeEndMs = rangeEnd.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone).toEpochMilliseconds() - 1L

        val timedEvents =
            events
                .filter { !it.isAllDay && it.startTime in rangeStartMs..rangeEndMs }
                .sortedBy { it.startTime }

        val totalMinutes =
            timedEvents.sumOf { ev ->
                if (ev.endTime > ev.startTime) {
                    ((ev.endTime - ev.startTime) / MILLIS_PER_MINUTE).toInt()
                } else {
                    DEFAULT_DURATION_MINUTES
                }
            }

        var conflicts = 0
        var backToBack = 0
        for (i in 0 until timedEvents.size - 1) {
            val current = timedEvents[i]
            val next = timedEvents[i + 1]
            val currentEnd =
                if (current.endTime > current.startTime) {
                    current.endTime
                } else {
                    current.startTime + DEFAULT_DURATION_MINUTES * MILLIS_PER_MINUTE
                }
            when {
                next.startTime < currentEnd -> conflicts++
                next.startTime - currentEnd <= BACK_TO_BACK_MS -> backToBack++
            }
        }

        val bars = buildDailyBars(timedEvents, rangeStart, rangeEnd, timeZone)
        val busiest = bars.maxByOrNull { it.totalMinutes }?.takeIf { it.totalMinutes > 0 }?.dayLabel
        val avg = if (timedEvents.isNotEmpty()) totalMinutes / timedEvents.size else 0

        return MeetingInsightsSummary(
            totalEvents = timedEvents.size,
            totalMinutes = totalMinutes,
            averageMinutesPerEvent = avg,
            conflictCount = conflicts,
            backToBackCount = backToBack,
            busiestDayLabel = busiest,
            dailyBars = bars,
        )
    }

    private fun resolveDateRange(
        period: InsightsPeriod,
        anchorDate: LocalDate,
    ): Pair<LocalDate, LocalDate> =
        when (period) {
            InsightsPeriod.DAY -> anchorDate to anchorDate
            InsightsPeriod.WEEK -> {
                val monday = anchorDate.minus(anchorDate.dayOfWeek.ordinal, DateTimeUnit.DAY)
                monday to monday.plus(6, DateTimeUnit.DAY)
            }
            InsightsPeriod.MONTH -> {
                val first = LocalDate(anchorDate.year, anchorDate.month, 1)
                val nextMonthFirst = first.plus(1, DateTimeUnit.MONTH)
                val last = nextMonthFirst.minus(1, DateTimeUnit.DAY)
                first to last
            }
        }

    private fun buildDailyBars(
        events: List<Event>,
        start: LocalDate,
        end: LocalDate,
        timeZone: TimeZone,
    ): List<DailyMeetingBar> {
        val grouped =
            events.groupBy { ev ->
                Instant.fromEpochMilliseconds(ev.startTime).toLocalDateTime(timeZone).date
            }
        val bars = mutableListOf<DailyMeetingBar>()
        var cursor = start
        while (cursor <= end) {
            val dayEvents = grouped[cursor].orEmpty()
            val minutes =
                dayEvents.sumOf { ev ->
                    if (ev.endTime > ev.startTime) {
                        ((ev.endTime - ev.startTime) / MILLIS_PER_MINUTE).toInt()
                    } else {
                        DEFAULT_DURATION_MINUTES
                    }
                }
            val label = "${cursor.day.toString().padStart(2, '0')}/${cursor.month.ordinal + 1}"
            bars.add(DailyMeetingBar(dayLabel = label, totalMinutes = minutes, eventCount = dayEvents.size))
            cursor = cursor.plus(1, DateTimeUnit.DAY)
        }
        return bars
    }
}
