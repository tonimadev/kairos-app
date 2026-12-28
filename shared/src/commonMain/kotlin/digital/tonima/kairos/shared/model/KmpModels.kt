package digital.tonima.kairos.shared.model

import digital.tonima.kairos.core.model.AlarmChallengeType
import digital.tonima.kairos.core.model.AlarmRule
import digital.tonima.kairos.core.model.ChallengeDifficulty
import digital.tonima.kairos.core.model.ChecklistItem
import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.model.IcsSubscription
import digital.tonima.kairos.core.model.MathChallenge
import digital.tonima.kairos.shared.google.GoogleAuthState
import kotlinx.serialization.Serializable

@Serializable
data class KmpPreferences(
    val isGlobalAlarmEnabled: Boolean = true,
    val vibrateOnly: Boolean = false,
    val allDayAlarmsEnabled: Boolean = true,
    val allDayAlarmHour: Int = 9,
    val alarmOffsetMinutes: Long = 10L,
    val snoozeTimeMinutes: Int = 10,
    val autoDismissMinutes: Int = 10,
    val skipWeekendsEnabled: Boolean = false,
    val isTemperatureInCelsius: Boolean = true,
    val isEscalatingVolumeEnabled: Boolean = false,
    val isAnnounceEventEnabled: Boolean = false,
    val isLiveCountdownEnabled: Boolean = true,
    val isMeetingEndGuardEnabled: Boolean = false,
    val meetingEndGuardMinutes: Int = 5,
    val icsSubscriptions: List<IcsSubscription> = emptyList(),
    val alarmRules: List<AlarmRule> = emptyList(),
    val cascadeOffsetsMinutes: List<Long> = emptyList(),
    val pauseUntilEpochMillis: Long? = null,
    val alarmChallengeType: AlarmChallengeType = AlarmChallengeType.NONE,
    val challengeDifficulty: ChallengeDifficulty = ChallengeDifficulty.EASY,
    val challengeTargetCode: String? = null,
    val enabledCalendarIds: Set<Long> = emptySet(),
    val disabledEventIds: Set<String> = emptySet(),
    val disabledSeriesIds: Set<String> = emptySet(),
    val vibrateOnlyEventIds: Set<String> = emptySet(),
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val languageCode: String = "system",
    val appleCalendarSyncEnabled: Boolean = true,
    val googleDesktopClientId: String = "",
    val googleDesktopClientSecret: String = "",
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
    }
}

@Serializable
data class StoredCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String = "Local",
    val color: Int = DEFAULT_COLOR,
    val isWritable: Boolean = true,
    val subscriptionId: String? = null,
) {
    fun toDeviceCalendar(): DeviceCalendar =
        DeviceCalendar(
            id = id,
            displayName = displayName,
            accountName = accountName,
            color = color,
            isWritable = isWritable,
        )

    companion object {
        const val DEFAULT_COLOR = 0xFF4F46E5.toInt()
    }
}

@Serializable
data class StoredEvent(
    val id: Long,
    val calendarId: Long,
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val isAllDay: Boolean = false,
    val location: String? = null,
    val description: String? = null,
    val meetingUrl: String? = null,
    val rrule: String? = null,
    val uid: String? = null,
)

@Serializable
data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampMillis: Long,
    val pendingAction: PendingAiAction? = null,
)

@Serializable
data class PendingAiAction(
    val toolName: String,
    val summary: String,
    val title: String? = null,
    val startTimeMillis: Long? = null,
    val endTimeMillis: Long? = null,
    val location: String? = null,
    val isAllDay: Boolean = false,
)

@Serializable
data class ChatSession(
    val id: String,
    val title: String,
    val createdAtMillis: Long,
    val messages: List<ChatMessage> = emptyList(),
)

@Serializable
data class KairosPersistedState(
    val preferences: KmpPreferences = KmpPreferences(),
    val localCalendars: List<StoredCalendar> = defaultLocalCalendars(),
    val localEvents: List<StoredEvent> = emptyList(),
    val checklists: List<ChecklistItem> = emptyList(),
    val chatSessions: List<ChatSession> = emptyList(),
    val cachedBriefingDate: String? = null,
    val cachedBriefingText: String? = null,
    val googleAuthState: GoogleAuthState = GoogleAuthState(),
) {
    companion object {
        fun defaultLocalCalendars(): List<StoredCalendar> =
            listOf(
                StoredCalendar(
                    id = 1L,
                    displayName = "Kairós Personal",
                    accountName = "Local",
                    color = StoredCalendar.DEFAULT_COLOR,
                    isWritable = true,
                ),
            )
    }
}

data class ScheduledAlarmEntry(
    val event: Event,
    val calendarId: Long,
    val triggerEpochMillis: Long,
    val offsetMinutes: Long,
    val vibrateOnly: Boolean,
    val requiredChallenge: AlarmChallengeType,
    val isSnoozed: Boolean = false,
) {
    val firingKey: String
        get() = "${event.id}_${event.startTime}_$triggerEpochMillis"
}

data class ActiveAlarm(
    val event: Event,
    val calendarId: Long,
    val triggerEpochMillis: Long,
    val challengeType: AlarmChallengeType,
    val difficulty: ChallengeDifficulty,
    val mathChallenge: MathChallenge?,
    val checklistItems: List<ChecklistItem>,
    val isSnoozed: Boolean,
    val vibrateOnly: Boolean,
    val cascadeOffsetMinutes: Long,
)

data class DailyMeetingBar(
    val dayLabel: String,
    val totalMinutes: Int,
    val eventCount: Int,
)

data class MeetingInsightsSummary(
    val totalEvents: Int,
    val totalMinutes: Int,
    val averageMinutesPerEvent: Int,
    val conflictCount: Int,
    val backToBackCount: Int,
    val busiestDayLabel: String?,
    val dailyBars: List<DailyMeetingBar>,
)

data class PlatformCapabilities(
    val platformName: String,
    val supportsNativeAppleCalendar: Boolean,
    val supportsSystemTray: Boolean,
    val supportsFilePicker: Boolean,
    val supportsNativeAlarmWindow: Boolean,
)
