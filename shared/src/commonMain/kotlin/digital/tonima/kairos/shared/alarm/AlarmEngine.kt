package digital.tonima.kairos.shared.alarm

import digital.tonima.kairos.core.model.AlarmChallengeType
import digital.tonima.kairos.core.model.AlarmRuleEvaluator
import digital.tonima.kairos.core.model.ChecklistItem
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.model.MathChallengeGenerator
import digital.tonima.kairos.core.model.isAlarmPausedAt
import digital.tonima.kairos.shared.model.ActiveAlarm
import digital.tonima.kairos.shared.model.KmpPreferences
import digital.tonima.kairos.shared.model.ScheduledAlarmEntry
import digital.tonima.kairos.shared.platform.PlatformAlarmNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
object AlarmEngine {
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val BACK_TO_BACK_WINDOW_MS = 5 * 60_000L

    fun computeUpcomingAlarms(
        eventsWithCalendar: List<Pair<Event, Long>>,
        prefs: KmpPreferences,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        snoozedAlarms: List<ScheduledAlarmEntry> = emptyList(),
    ): List<ScheduledAlarmEntry> {
        if (!prefs.isGlobalAlarmEnabled) return emptyList()

        val entries = mutableListOf<ScheduledAlarmEntry>()
        for ((event, calendarId) in eventsWithCalendar) {
            if (!isEventEligible(event, calendarId, prefs)) continue
            val eval = AlarmRuleEvaluator.evaluate(event, prefs.alarmRules, calendarId)
            if (eval.skipAlarm) continue

            val baseTriggerTime = computeBaseEventTime(event, prefs, timeZone) ?: continue
            val primaryOffset = eval.overrideOffsetMinutes ?: prefs.alarmOffsetMinutes
            val offsets = buildOffsetsList(primaryOffset, prefs.cascadeOffsetsMinutes)

            val vibrateOnly =
                when {
                    eval.forceRing -> false
                    eval.forceVibrateOnly -> true
                    prefs.vibrateOnlyEventIds.contains(event.id.toString()) -> true
                    else -> prefs.vibrateOnly
                }
            val challenge = eval.requiredChallenge ?: prefs.alarmChallengeType

            for (offsetMinutes in offsets) {
                val triggerMillis = baseTriggerTime - offsetMinutes * MILLIS_PER_MINUTE
                if (triggerMillis < nowMillis - MILLIS_PER_MINUTE) continue
                if (isAlarmPausedAt(prefs.pauseUntilEpochMillis, triggerMillis)) continue
                if (prefs.skipWeekendsEnabled && isWeekend(triggerMillis, timeZone)) continue

                entries.add(
                    ScheduledAlarmEntry(
                        event = event,
                        calendarId = calendarId,
                        triggerEpochMillis = triggerMillis,
                        offsetMinutes = offsetMinutes,
                        vibrateOnly = vibrateOnly,
                        requiredChallenge = challenge,
                    ),
                )
            }
        }

        for (snoozed in snoozedAlarms) {
            if (snoozed.triggerEpochMillis >= nowMillis - MILLIS_PER_MINUTE) {
                entries.add(snoozed)
            }
        }

        return entries.sortedBy { it.triggerEpochMillis }
    }

    fun annotateConflictsAndBackToBack(
        events: List<Event>,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<Event> {
        if (events.size <= 1) return events
        val sorted = events.sortedBy { it.startTime }
        val conflictIds = mutableSetOf<Long>()
        val backToBackIds = mutableSetOf<Long>()

        for (i in sorted.indices) {
            val current = sorted[i]
            if (current.isAllDay) continue
            val currentDate = Instant.fromEpochMilliseconds(current.startTime).toLocalDateTime(timeZone).date
            val currentEnd = if (current.endTime > current.startTime) current.endTime else current.startTime

            for (j in i + 1 until sorted.size) {
                val other = sorted[j]
                if (other.isAllDay) continue
                val otherDate = Instant.fromEpochMilliseconds(other.startTime).toLocalDateTime(timeZone).date
                if (otherDate != currentDate) break

                if (other.startTime < currentEnd) {
                    conflictIds.add(current.id)
                    conflictIds.add(other.id)
                } else if (other.startTime - currentEnd <= BACK_TO_BACK_WINDOW_MS) {
                    backToBackIds.add(current.id)
                    backToBackIds.add(other.id)
                }
            }
        }

        return events.map { ev ->
            ev.copy(
                hasConflict = ev.id in conflictIds,
                isBackToBack = ev.id in backToBackIds,
            )
        }
    }

    private fun isEventEligible(
        event: Event,
        calendarId: Long,
        prefs: KmpPreferences,
    ): Boolean {
        if (prefs.enabledCalendarIds.isNotEmpty() && calendarId !in prefs.enabledCalendarIds) {
            return false
        }
        val key = event.id.toString()
        if (key in prefs.disabledEventIds || key in prefs.disabledSeriesIds) {
            return false
        }
        return !event.isAllDay || prefs.allDayAlarmsEnabled
    }

    private fun computeBaseEventTime(
        event: Event,
        prefs: KmpPreferences,
        timeZone: TimeZone,
    ): Long? {
        if (!event.isAllDay) return event.startTime
        val utcDate = Instant.fromEpochMilliseconds(event.startTime).toLocalDateTime(TimeZone.UTC).date
        val hour = prefs.allDayAlarmHour.coerceIn(0, 23)
        return LocalDateTime(utcDate, LocalTime(hour, 0, 0)).toInstant(timeZone).toEpochMilliseconds()
    }

    private fun buildOffsetsList(
        primaryOffset: Long,
        cascades: List<Long>,
    ): List<Long> {
        val all = linkedSetOf(primaryOffset)
        for (c in cascades) {
            all.add(c)
        }
        return all.toList()
    }

    private fun isWeekend(
        epochMillis: Long,
        timeZone: TimeZone,
    ): Boolean {
        val dow = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(timeZone).dayOfWeek
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY
    }
}

@OptIn(ExperimentalTime::class)
class AlarmRuntimeController(
    private val scope: CoroutineScope,
    private val notifier: PlatformAlarmNotifier,
    private val checklistsProvider: (Long) -> List<ChecklistItem>,
    private val preferencesProvider: () -> KmpPreferences,
) {
    private val _activeAlarm = MutableStateFlow<ActiveAlarm?>(null)
    val activeAlarm: StateFlow<ActiveAlarm?> = _activeAlarm.asStateFlow()

    private val _scheduledAlarms = MutableStateFlow<List<ScheduledAlarmEntry>>(emptyList())
    val scheduledAlarms: StateFlow<List<ScheduledAlarmEntry>> = _scheduledAlarms.asStateFlow()

    private val snoozedEntries = mutableListOf<ScheduledAlarmEntry>()
    private val firedKeys = mutableSetOf<String>()
    private var monitorJob: Job? = null

    fun startMonitoring() {
        if (monitorJob?.isActive == true) return
        monitorJob =
            scope.launch {
                while (isActive) {
                    checkDueAlarms()
                    delay(TICK_INTERVAL_MS)
                }
            }
    }

    fun updateSchedule(
        eventsWithCalendar: List<Pair<Event, Long>>,
        prefs: KmpPreferences,
    ) {
        val now = Clock.System.now().toEpochMilliseconds()
        val computed =
            AlarmEngine.computeUpcomingAlarms(
                eventsWithCalendar = eventsWithCalendar,
                prefs = prefs,
                nowMillis = now,
                snoozedAlarms = snoozedEntries.toList(),
            )
        _scheduledAlarms.value = computed
        notifier.cancelAllScheduled()
        computed.take(MAX_PLATFORM_SCHEDULED).forEach { entry ->
            notifier.schedulePlatformNotification(entry)
        }
    }

    fun triggerTestAlarm(event: Event? = null) {
        val now = Clock.System.now().toEpochMilliseconds()
        val prefs = preferencesProvider()
        val targetEvent =
            event ?: Event(
                id = TEST_ALARM_EVENT_ID,
                title = "Kairós Test Alarm",
                startTime = now,
                endTime = now + 30 * MILLIS_PER_MINUTE,
            )
        val challenge = prefs.alarmChallengeType
        val math =
            if (challenge == AlarmChallengeType.MATH) {
                MathChallengeGenerator.generate(prefs.challengeDifficulty)
            } else {
                null
            }
        val alarm =
            ActiveAlarm(
                event = targetEvent,
                calendarId = 1L,
                triggerEpochMillis = now,
                challengeType = challenge,
                difficulty = prefs.challengeDifficulty,
                mathChallenge = math,
                checklistItems = checklistsProvider(targetEvent.id),
                isSnoozed = false,
                vibrateOnly = prefs.vibrateOnly,
                cascadeOffsetMinutes = 0L,
            )
        activateAlarm(alarm, prefs)
    }

    fun snoozeActiveAlarm() {
        val current = _activeAlarm.value ?: return
        val prefs = preferencesProvider()
        val snoozeMs = prefs.snoozeTimeMinutes.coerceAtLeast(1) * MILLIS_PER_MINUTE
        val nextTrigger = Clock.System.now().toEpochMilliseconds() + snoozeMs
        snoozedEntries.add(
            ScheduledAlarmEntry(
                event = current.event,
                calendarId = current.calendarId,
                triggerEpochMillis = nextTrigger,
                offsetMinutes = 0L,
                vibrateOnly = current.vibrateOnly,
                requiredChallenge = current.challengeType,
                isSnoozed = true,
            ),
        )
        stopAndClear()
    }

    fun dismissActiveAlarm() {
        stopAndClear()
    }

    fun refreshChecklistForActiveAlarm() {
        val current = _activeAlarm.value ?: return
        _activeAlarm.value = current.copy(checklistItems = checklistsProvider(current.event.id))
    }

    private fun checkDueAlarms() {
        val now = Clock.System.now().toEpochMilliseconds()
        val prefs = preferencesProvider()
        val current = _activeAlarm.value
        if (current != null) {
            val autoDismissMs = prefs.autoDismissMinutes * MILLIS_PER_MINUTE
            if (autoDismissMs > 0L && now - current.triggerEpochMillis >= autoDismissMs) {
                stopAndClear()
            }
            return
        }

        val due =
            _scheduledAlarms.value.firstOrNull { entry ->
                entry.triggerEpochMillis <= now &&
                    now - entry.triggerEpochMillis <= FIRING_GRACE_MS &&
                    entry.firingKey !in firedKeys
            } ?: return

        firedKeys.add(due.firingKey)
        if (due.isSnoozed) {
            snoozedEntries.removeAll { it.firingKey == due.firingKey }
        }
        val math =
            if (due.requiredChallenge == AlarmChallengeType.MATH) {
                MathChallengeGenerator.generate(prefs.challengeDifficulty)
            } else {
                null
            }
        val alarm =
            ActiveAlarm(
                event = due.event,
                calendarId = due.calendarId,
                triggerEpochMillis = due.triggerEpochMillis,
                challengeType = due.requiredChallenge,
                difficulty = prefs.challengeDifficulty,
                mathChallenge = math,
                checklistItems = checklistsProvider(due.event.id),
                isSnoozed = due.isSnoozed,
                vibrateOnly = due.vibrateOnly,
                cascadeOffsetMinutes = due.offsetMinutes,
            )
        activateAlarm(alarm, prefs)
    }

    private fun activateAlarm(
        alarm: ActiveAlarm,
        prefs: KmpPreferences,
    ) {
        _activeAlarm.value = alarm
        notifier.onAlarmTriggered(alarm)
        if (!alarm.vibrateOnly) {
            notifier.startAlarmSound(prefs.isEscalatingVolumeEnabled)
        }
        notifier.showSystemNotification(
            title = alarm.event.title,
            body = alarm.event.location ?: "Kairós Alarm",
        )
    }

    private fun stopAndClear() {
        notifier.stopAlarmSound()
        _activeAlarm.value = null
    }

    companion object {
        private const val TICK_INTERVAL_MS = 1_000L
        private const val MILLIS_PER_MINUTE = 60_000L
        private const val FIRING_GRACE_MS = 65_000L
        private const val MAX_PLATFORM_SCHEDULED = 20
        private const val TEST_ALARM_EVENT_ID = -999L
    }
}
