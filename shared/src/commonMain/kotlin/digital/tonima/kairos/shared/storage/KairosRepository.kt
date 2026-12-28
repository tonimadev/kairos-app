package digital.tonima.kairos.shared.storage

import digital.tonima.kairos.core.model.ChecklistItem
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.model.IcsSubscription
import digital.tonima.kairos.core.model.KairosBackupCodec
import digital.tonima.kairos.core.model.KairosBackupPayload
import digital.tonima.kairos.shared.google.GoogleAuthState
import digital.tonima.kairos.shared.ics.KmpIcsParsedEvent
import digital.tonima.kairos.shared.ics.KmpIcsParser
import digital.tonima.kairos.shared.model.ChatMessage
import digital.tonima.kairos.shared.model.ChatSession
import digital.tonima.kairos.shared.model.KairosPersistedState
import digital.tonima.kairos.shared.model.KmpPreferences
import digital.tonima.kairos.shared.model.StoredCalendar
import digital.tonima.kairos.shared.model.StoredEvent
import digital.tonima.kairos.shared.platform.PlatformStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.TimeZone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class KairosRepository(
    private val storage: PlatformStorage,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            prettyPrint = true
        }

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<KairosPersistedState> = _state.asStateFlow()

    fun updatePreferences(transform: (KmpPreferences) -> KmpPreferences) {
        updateState { current -> current.copy(preferences = transform(current.preferences)) }
    }

    fun createLocalCalendar(
        name: String,
        color: Int = StoredCalendar.DEFAULT_COLOR,
        subscriptionId: String? = null,
    ): StoredCalendar {
        val id = generateUniqueId(name)
        val cal =
            StoredCalendar(
                id = id,
                displayName = name,
                accountName = if (subscriptionId != null) "ICS Subscription" else "Local",
                color = color,
                isWritable = subscriptionId == null,
                subscriptionId = subscriptionId,
            )
        updateState { current ->
            val enabled = current.preferences.enabledCalendarIds
            val nextEnabled = if (enabled.isEmpty()) enabled else enabled + id
            current.copy(
                localCalendars = current.localCalendars + cal,
                preferences = current.preferences.copy(enabledCalendarIds = nextEnabled),
            )
        }
        return cal
    }

    fun deleteLocalCalendar(calendarId: Long) {
        updateState { current ->
            current.copy(
                localCalendars = current.localCalendars.filterNot { it.id == calendarId },
                localEvents = current.localEvents.filterNot { it.calendarId == calendarId },
                preferences =
                    current.preferences.copy(
                        enabledCalendarIds = current.preferences.enabledCalendarIds - calendarId,
                    ),
            )
        }
    }

    fun createOrUpdateLocalEvent(event: StoredEvent): StoredEvent {
        val resolvedId = if (event.id > 0L) event.id else generateUniqueId(event.title)
        val saved = event.copy(id = resolvedId)
        updateState { current ->
            val exists = current.localEvents.any { it.id == resolvedId }
            val nextEvents =
                if (exists) {
                    current.localEvents.map { if (it.id == resolvedId) saved else it }
                } else {
                    current.localEvents + saved
                }
            current.copy(localEvents = nextEvents)
        }
        return saved
    }

    fun deleteLocalEvent(eventId: Long) {
        updateState { current ->
            current.copy(
                localEvents = current.localEvents.filterNot { it.id == eventId },
                checklists = current.checklists.filterNot { it.eventId == eventId },
            )
        }
    }

    fun replaceSubscriptionEvents(
        subscription: IcsSubscription,
        parsedEvents: List<KmpIcsParsedEvent>,
    ): IcsSubscription {
        val existingCal =
            _state.value.localCalendars.firstOrNull {
                it.subscriptionId == subscription.id || it.id == subscription.calendarId
            }
        val calendarId =
            existingCal?.id ?: createLocalCalendar(
                name = subscription.calendarName,
                color = subscription.color,
                subscriptionId = subscription.id,
            ).id

        val newEvents =
            parsedEvents.mapIndexed { idx, parsed ->
                val ev = parsed.event
                StoredEvent(
                    id = abs((subscription.id + "_" + ev.id + "_" + idx).hashCode().toLong()).coerceAtLeast(1L),
                    calendarId = calendarId,
                    title = ev.title,
                    startTime = ev.startTime,
                    endTime = ev.endTime,
                    isAllDay = ev.isAllDay,
                    location = ev.location,
                    description = parsed.description,
                    meetingUrl = ev.meetingUrl,
                    rrule = parsed.rrule,
                    uid = parsed.uid,
                )
            }

        val updatedSub = subscription.copy(calendarId = calendarId)
        updateState { current ->
            val filteredEvents = current.localEvents.filterNot { it.calendarId == calendarId }
            val subs = current.preferences.icsSubscriptions
            val nextSubs =
                if (subs.any { it.id == updatedSub.id }) {
                    subs.map { if (it.id == updatedSub.id) updatedSub else it }
                } else {
                    subs + updatedSub
                }
            val nextDisabledSeries =
                if (!updatedSub.alarmsEnabled) {
                    current.preferences.disabledSeriesIds + newEvents.map { it.id.toString() }
                } else {
                    current.preferences.disabledSeriesIds
                }
            current.copy(
                localEvents = filteredEvents + newEvents,
                preferences =
                    current.preferences.copy(
                        icsSubscriptions = nextSubs,
                        disabledSeriesIds = nextDisabledSeries,
                    ),
            )
        }
        return updatedSub
    }

    fun removeSubscription(subscriptionId: String) {
        updateState { current ->
            val sub = current.preferences.icsSubscriptions.firstOrNull { it.id == subscriptionId }
            val calId = sub?.calendarId ?: -1L
            current.copy(
                localCalendars =
                    current.localCalendars.filterNot {
                        it.id == calId || it.subscriptionId == subscriptionId
                    },
                localEvents = current.localEvents.filterNot { it.calendarId == calId },
                preferences =
                    current.preferences.copy(
                        icsSubscriptions = current.preferences.icsSubscriptions.filterNot { it.id == subscriptionId },
                    ),
            )
        }
    }

    fun getExpandedLocalEvents(
        windowStartMillis: Long,
        windowEndMillis: Long,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<Pair<Event, Long>> {
        val current = _state.value
        val colorByCalendar = current.localCalendars.associate { it.id to it.color }
        val result = mutableListOf<Pair<Event, Long>>()

        for (stored in current.localEvents) {
            val baseEvent =
                Event(
                    id = stored.id,
                    title = stored.title,
                    startTime = stored.startTime,
                    endTime = stored.endTime,
                    isRecurring = !stored.rrule.isNullOrBlank(),
                    isAllDay = stored.isAllDay,
                    calendarColor = colorByCalendar[stored.calendarId] ?: StoredCalendar.DEFAULT_COLOR,
                    meetingUrl = stored.meetingUrl,
                    location = stored.location,
                )
            val parsed =
                KmpIcsParsedEvent(
                    event = baseEvent,
                    description = stored.description,
                    rrule = stored.rrule,
                    uid = stored.uid,
                )
            val expanded = KmpIcsParser.expandOccurrences(parsed, windowStartMillis, windowEndMillis, timeZone)
            for (occ in expanded) {
                result.add(occ.event to stored.calendarId)
            }
        }
        return result
    }

    fun getChecklistsForEvent(eventId: Long): List<ChecklistItem> =
        _state.value.checklists.filter { it.eventId == eventId }

    fun addChecklistItem(
        eventId: Long,
        text: String,
    ) {
        if (text.isBlank()) return
        val item =
            ChecklistItem(
                id = generateUniqueId("${eventId}_$text"),
                eventId = eventId,
                text = text.trim(),
                isChecked = false,
            )
        updateState { current -> current.copy(checklists = current.checklists + item) }
    }

    fun toggleChecklistItem(
        itemId: Long,
        isChecked: Boolean,
    ) {
        updateState { current ->
            current.copy(
                checklists =
                    current.checklists.map { item ->
                        if (item.id == itemId) item.copy(isChecked = isChecked) else item
                    },
            )
        }
    }

    fun deleteChecklistItem(itemId: Long) {
        updateState { current ->
            current.copy(checklists = current.checklists.filterNot { it.id == itemId })
        }
    }

    fun createChatSession(title: String): ChatSession {
        val now = Clock.System.now().toEpochMilliseconds()
        val session = ChatSession(id = "chat_$now", title = title, createdAtMillis = now)
        updateState { current -> current.copy(chatSessions = listOf(session) + current.chatSessions) }
        return session
    }

    fun appendChatMessage(
        sessionId: String,
        message: ChatMessage,
    ) {
        updateState { current ->
            val exists = current.chatSessions.any { it.id == sessionId }
            val nextSessions =
                if (exists) {
                    current.chatSessions.map { session ->
                        if (session.id == sessionId) {
                            val updatedTitle =
                                if (session.messages.isEmpty() && message.isUser) {
                                    message.text.take(36)
                                } else {
                                    session.title
                                }
                            session.copy(title = updatedTitle, messages = session.messages + message)
                        } else {
                            session
                        }
                    }
                } else {
                    listOf(
                        ChatSession(
                            id = sessionId,
                            title = message.text.take(36),
                            createdAtMillis = message.timestampMillis,
                            messages = listOf(message),
                        ),
                    ) + current.chatSessions
                }
            current.copy(chatSessions = nextSessions)
        }
    }

    fun clearPendingAction(
        sessionId: String,
        messageId: String,
    ) {
        updateState { current ->
            current.copy(
                chatSessions =
                    current.chatSessions.map { session ->
                        if (session.id == sessionId) {
                            session.copy(
                                messages =
                                    session.messages.map { msg ->
                                        if (msg.id == messageId) msg.copy(pendingAction = null) else msg
                                    },
                            )
                        } else {
                            session
                        }
                    },
            )
        }
    }

    fun deleteChatSession(sessionId: String) {
        updateState { current ->
            current.copy(chatSessions = current.chatSessions.filterNot { it.id == sessionId })
        }
    }

    fun cacheBriefing(
        dateKey: String,
        text: String,
    ) {
        updateState { current -> current.copy(cachedBriefingDate = dateKey, cachedBriefingText = text) }
    }

    fun updateGoogleAuthState(authState: GoogleAuthState) {
        updateState { current -> current.copy(googleAuthState = authState) }
    }

    fun clearGoogleAuthState() {
        updateState { current -> current.copy(googleAuthState = GoogleAuthState()) }
    }

    fun exportBackupJson(): String {
        val current = _state.value
        val prefs = current.preferences
        val payload =
            KairosBackupPayload(
                exportedAtEpochMillis = Clock.System.now().toEpochMilliseconds(),
                isGlobalAlarmEnabled = prefs.isGlobalAlarmEnabled,
                vibrateOnly = prefs.vibrateOnly,
                allDayAlarmsEnabled = prefs.allDayAlarmsEnabled,
                allDayAlarmHour = prefs.allDayAlarmHour,
                alarmOffsetMinutes = prefs.alarmOffsetMinutes,
                snoozeTimeMinutes = prefs.snoozeTimeMinutes,
                skipWeekendsEnabled = prefs.skipWeekendsEnabled,
                autoDismissMinutes = prefs.autoDismissMinutes,
                isTemperatureInCelsius = prefs.isTemperatureInCelsius,
                isAutoJoinEnabled = false,
                isAutoFocusModeEnabled = false,
                isEscalatingVolumeEnabled = prefs.isEscalatingVolumeEnabled,
                isAnnounceEventEnabled = prefs.isAnnounceEventEnabled,
                icsSubscriptions = prefs.icsSubscriptions,
                alarmRules = prefs.alarmRules,
                cascadeOffsetsMinutes = prefs.cascadeOffsetsMinutes,
                alarmChallengeType = prefs.alarmChallengeType,
                challengeDifficulty = prefs.challengeDifficulty,
                challengeTargetCode = prefs.challengeTargetCode,
                isLiveCountdownEnabled = prefs.isLiveCountdownEnabled,
                isMeetingEndGuardEnabled = prefs.isMeetingEndGuardEnabled,
                meetingEndGuardMinutes = prefs.meetingEndGuardMinutes,
                checklists = current.checklists,
            )
        return KairosBackupCodec.encode(payload)
    }

    fun importBackupJson(raw: String): Result<Unit> {
        val decoded = KairosBackupCodec.decode(raw)
        return decoded.map { payload ->
            updateState { current ->
                current.copy(
                    preferences =
                        current.preferences.copy(
                            isGlobalAlarmEnabled = payload.isGlobalAlarmEnabled,
                            vibrateOnly = payload.vibrateOnly,
                            allDayAlarmsEnabled = payload.allDayAlarmsEnabled,
                            allDayAlarmHour = payload.allDayAlarmHour,
                            alarmOffsetMinutes = payload.alarmOffsetMinutes,
                            snoozeTimeMinutes = payload.snoozeTimeMinutes,
                            skipWeekendsEnabled = payload.skipWeekendsEnabled,
                            autoDismissMinutes = payload.autoDismissMinutes,
                            isTemperatureInCelsius = payload.isTemperatureInCelsius,
                            isEscalatingVolumeEnabled = payload.isEscalatingVolumeEnabled,
                            isAnnounceEventEnabled = payload.isAnnounceEventEnabled,
                            icsSubscriptions = payload.icsSubscriptions,
                            alarmRules = payload.alarmRules,
                            cascadeOffsetsMinutes = payload.cascadeOffsetsMinutes,
                            alarmChallengeType = payload.alarmChallengeType,
                            challengeDifficulty = payload.challengeDifficulty,
                            challengeTargetCode = payload.challengeTargetCode,
                            isLiveCountdownEnabled = payload.isLiveCountdownEnabled,
                            isMeetingEndGuardEnabled = payload.isMeetingEndGuardEnabled,
                            meetingEndGuardMinutes = payload.meetingEndGuardMinutes,
                        ),
                    checklists = payload.checklists,
                )
            }
        }
    }

    private fun updateState(transform: (KairosPersistedState) -> KairosPersistedState) {
        val next = transform(_state.value)
        _state.value = next
        persistState(next)
    }

    private fun loadInitialState(): KairosPersistedState {
        val raw = storage.readText(STATE_FILE_NAME) ?: return KairosPersistedState()
        return try {
            json.decodeFromString<KairosPersistedState>(raw)
        } catch (_: IllegalArgumentException) {
            KairosPersistedState()
        }
    }

    private fun persistState(state: KairosPersistedState) {
        val encoded = json.encodeToString(state)
        storage.writeText(STATE_FILE_NAME, encoded)
    }

    private fun generateUniqueId(seed: String): Long {
        val now = Clock.System.now().toEpochMilliseconds()
        return abs((now.toString() + "_" + seed).hashCode().toLong()).coerceAtLeast(2L)
    }

    companion object {
        private const val STATE_FILE_NAME = "kairos_state.json"
    }
}
