package digital.tonima.kairos.shared.alarm

import digital.tonima.kairos.core.model.AlarmChallengeType
import digital.tonima.kairos.core.model.AlarmRule
import digital.tonima.kairos.core.model.AlarmRuleAction
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.shared.model.KmpPreferences
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlarmEngineTest {
    @Test
    fun `respects global toggle, vacation pause and weekend skipping`() {
        // 2026-12-26 is Saturday, 2026-12-28 is Monday
        val satMs = 1_798_279_200_000L // 2026-12-26T10:00:00Z
        val monMs = 1_798_452_000_000L // 2026-12-28T10:00:00Z
        val events =
            listOf(
                Event(id = 1L, title = "Weekend Coffee", startTime = satMs, endTime = satMs + 3_600_000L) to 1L,
                Event(id = 2L, title = "Monday Sync", startTime = monMs, endTime = monMs + 3_600_000L) to 1L,
            )

        val disabled =
            AlarmEngine.computeUpcomingAlarms(
                eventsWithCalendar = events,
                prefs = KmpPreferences(isGlobalAlarmEnabled = false),
                nowMillis = satMs - 3_600_000L,
                timeZone = TimeZone.UTC,
            )
        assertTrue(disabled.isEmpty())

        val skipWeekends =
            AlarmEngine.computeUpcomingAlarms(
                eventsWithCalendar = events,
                prefs = KmpPreferences(skipWeekendsEnabled = true, alarmOffsetMinutes = 0L),
                nowMillis = satMs - 3_600_000L,
                timeZone = TimeZone.UTC,
            )
        assertEquals(1, skipWeekends.size)
        assertEquals("Monday Sync", skipWeekends.first().event.title)

        val paused =
            AlarmEngine.computeUpcomingAlarms(
                eventsWithCalendar = events,
                prefs = KmpPreferences(pauseUntilEpochMillis = monMs + 1_000_000L, alarmOffsetMinutes = 0L),
                nowMillis = satMs - 3_600_000L,
                timeZone = TimeZone.UTC,
            )
        assertTrue(paused.isEmpty())
    }

    @Test
    fun `applies AlarmRules and cascade offsets`() {
        val base = 1_798_452_000_000L
        val events =
            listOf(
                Event(id = 10L, title = "Optional Lunch", startTime = base, endTime = base + 3_600_000L) to 1L,
                Event(
                    id = 11L,
                    title = "Board Pitch",
                    startTime = base + 7_200_000L,
                    endTime = base + 10_800_000L,
                ) to 1L,
            )
        val rules =
            listOf(
                AlarmRule(
                    id = "r1",
                    name = "Skip Optional",
                    titleContains = "Optional",
                    action = AlarmRuleAction.SKIP_ALARM,
                ),
                AlarmRule(
                    id = "r2",
                    name = "Board Math",
                    titleContains = "Board",
                    action = AlarmRuleAction.REQUIRE_CHALLENGE,
                    challengeType = AlarmChallengeType.MATH,
                ),
            )
        val prefs =
            KmpPreferences(
                alarmOffsetMinutes = 15L,
                cascadeOffsetsMinutes = listOf(5L),
                alarmRules = rules,
            )

        val scheduled =
            AlarmEngine.computeUpcomingAlarms(
                eventsWithCalendar = events,
                prefs = prefs,
                nowMillis = base - 3_600_000L,
                timeZone = TimeZone.UTC,
            )
        assertEquals(2, scheduled.size)
        assertTrue(scheduled.all { it.event.id == 11L })
        assertTrue(scheduled.all { it.requiredChallenge == AlarmChallengeType.MATH })
        assertEquals(listOf(15L, 5L), scheduled.map { it.offsetMinutes })
    }
}
