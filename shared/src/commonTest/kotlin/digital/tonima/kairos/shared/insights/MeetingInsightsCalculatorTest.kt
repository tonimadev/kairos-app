package digital.tonima.kairos.shared.insights

import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.model.InsightsPeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class MeetingInsightsCalculatorTest {
    @Test
    fun `calculates total minutes, conflicts and back-to-back transitions`() {
        val base = 1_798_452_000_000L // 2026-12-28T10:00:00Z
        val events =
            listOf(
                Event(id = 1L, title = "A", startTime = base, endTime = base + 30 * 60_000L),
                Event(id = 2L, title = "B", startTime = base + 15 * 60_000L, endTime = base + 60 * 60_000L),
                Event(id = 3L, title = "C", startTime = base + 62 * 60_000L, endTime = base + 92 * 60_000L),
                Event(id = 4L, title = "AllDay", startTime = base, isAllDay = true),
            )

        val summary =
            MeetingInsightsCalculator.calculate(
                events = events,
                period = InsightsPeriod.DAY,
                anchorDate = LocalDate(2026, 12, 28),
                timeZone = TimeZone.UTC,
            )

        assertEquals(3, summary.totalEvents)
        assertEquals(105, summary.totalMinutes)
        assertEquals(1, summary.conflictCount)
        assertEquals(1, summary.backToBackCount)
        assertEquals(1, summary.dailyBars.size)
    }
}
