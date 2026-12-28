package digital.tonima.kairos.shared.state

import digital.tonima.kairos.core.model.AlarmChallengeType
import digital.tonima.kairos.core.model.AlarmRule
import digital.tonima.kairos.core.model.ChallengeDifficulty
import digital.tonima.kairos.core.model.ChecklistItem
import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.model.IcsSubscription
import digital.tonima.kairos.core.model.InsightsPeriod
import digital.tonima.kairos.shared.ai.AiReplyResult
import digital.tonima.kairos.shared.ai.KairosAiService
import digital.tonima.kairos.shared.alarm.AlarmEngine
import digital.tonima.kairos.shared.alarm.AlarmRuntimeController
import digital.tonima.kairos.shared.google.GoogleAccountProfile
import digital.tonima.kairos.shared.google.GoogleAuthResult
import digital.tonima.kairos.shared.google.GoogleAuthState
import digital.tonima.kairos.shared.google.GoogleCalendarApiService
import digital.tonima.kairos.shared.google.GoogleCalendarRecord
import digital.tonima.kairos.shared.google.GoogleEventRecord
import digital.tonima.kairos.shared.google.GoogleOAuthConfig
import digital.tonima.kairos.shared.google.GoogleOAuthService
import digital.tonima.kairos.shared.google.PkceGenerator
import digital.tonima.kairos.shared.i18n.KairosStrings
import digital.tonima.kairos.shared.i18n.resolveStrings
import digital.tonima.kairos.shared.ics.KmpIcsParser
import digital.tonima.kairos.shared.ics.KmpIcsSyncService
import digital.tonima.kairos.shared.insights.MeetingInsightsCalculator
import digital.tonima.kairos.shared.model.ActiveAlarm
import digital.tonima.kairos.shared.model.ChatMessage
import digital.tonima.kairos.shared.model.ChatSession
import digital.tonima.kairos.shared.model.KmpPreferences
import digital.tonima.kairos.shared.model.MeetingInsightsSummary
import digital.tonima.kairos.shared.model.PendingAiAction
import digital.tonima.kairos.shared.model.PlatformCapabilities
import digital.tonima.kairos.shared.model.ScheduledAlarmEntry
import digital.tonima.kairos.shared.model.StoredEvent
import digital.tonima.kairos.shared.platform.KairosPlatformServices
import digital.tonima.kairos.shared.platform.systemLanguageCode
import digital.tonima.kairos.shared.storage.KairosRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

enum class KairosDestination {
    AGENDA,
    CALENDARS,
    INSIGHTS,
    AI,
    SETTINGS,
}

data class KairosAppUiState(
    val destination: KairosDestination = KairosDestination.AGENDA,
    val strings: KairosStrings = resolveStrings("system", "en"),
    val capabilities: PlatformCapabilities =
        PlatformCapabilities("Desktop", false, false, false, false),
    val preferences: KmpPreferences = KmpPreferences(),
    val calendars: List<DeviceCalendar> = emptyList(),
    val eventsWithCalendar: List<Pair<Event, Long>> = emptyList(),
    val selectedDate: LocalDate = LocalDate(2026, 1, 1),
    val displayedMonth: LocalDate = LocalDate(2026, 1, 1),
    val hasNativeCalendarPermission: Boolean = false,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null,
    val scheduledAlarms: List<ScheduledAlarmEntry> = emptyList(),
    val activeAlarm: ActiveAlarm? = null,
    val checklists: List<ChecklistItem> = emptyList(),
    val offlineBriefing: String = "",
    val aiBriefing: String? = null,
    val isGeneratingBriefing: Boolean = false,
    val insightsPeriod: InsightsPeriod = InsightsPeriod.WEEK,
    val insightsSummary: MeetingInsightsSummary? = null,
    val chatSessions: List<ChatSession> = emptyList(),
    val activeChatSessionId: String? = null,
    val isSendingChat: Boolean = false,
    val googleAccount: GoogleAccountProfile? = null,
    val isSigningInGoogle: Boolean = false,
) {
    val allEvents: List<Event>
        get() = eventsWithCalendar.map { it.first }
}

sealed interface KairosIntent {
    data class Navigate(val destination: KairosDestination) : KairosIntent

    data class SelectDate(val date: LocalDate) : KairosIntent

    data class ChangeMonth(val deltaMonths: Int) : KairosIntent

    data object SyncAll : KairosIntent

    data object RequestAppleCalendarPermission : KairosIntent

    data class ToggleGlobalAlarms(val enabled: Boolean) : KairosIntent

    data class ToggleCalendarEnabled(val calendarId: Long, val enabled: Boolean) : KairosIntent

    data class ToggleEventAlarm(val eventId: Long, val enabled: Boolean) : KairosIntent

    data class CreateLocalCalendar(val name: String, val color: Int) : KairosIntent

    data class DeleteLocalCalendar(val calendarId: Long) : KairosIntent

    data class SaveEvent(val event: StoredEvent) : KairosIntent

    data class DeleteEvent(val eventId: Long) : KairosIntent

    data class AddChecklistItem(val eventId: Long, val text: String) : KairosIntent

    data class ToggleChecklistItem(val itemId: Long, val isChecked: Boolean) : KairosIntent

    data class DeleteChecklistItem(val itemId: Long) : KairosIntent

    data class AddIcsSubscription(
        val name: String,
        val url: String,
        val alarmsEnabled: Boolean,
    ) : KairosIntent

    data class SyncSubscription(val subscriptionId: String) : KairosIntent

    data class RemoveSubscription(val subscriptionId: String) : KairosIntent

    data object ImportIcsFromFile : KairosIntent

    data class SelectInsightsPeriod(val period: InsightsPeriod) : KairosIntent

    data object GenerateAiBriefing : KairosIntent

    data class CreateChatSession(val title: String) : KairosIntent

    data class SelectChatSession(val sessionId: String) : KairosIntent

    data class DeleteChatSession(val sessionId: String) : KairosIntent

    data class SendChatMessage(val text: String) : KairosIntent

    data class ConfirmPendingAction(
        val sessionId: String,
        val messageId: String,
        val action: PendingAiAction,
    ) : KairosIntent

    data class DismissPendingAction(
        val sessionId: String,
        val messageId: String,
    ) : KairosIntent

    data class UpdatePreferences(val transform: (KmpPreferences) -> KmpPreferences) : KairosIntent

    data class AddAlarmRule(val rule: AlarmRule) : KairosIntent

    data class ToggleAlarmRule(val ruleId: String, val enabled: Boolean) : KairosIntent

    data class DeleteAlarmRule(val ruleId: String) : KairosIntent

    data class PauseAlarmsUntil(val durationMillis: Long?) : KairosIntent

    data class SetChallenge(
        val type: AlarmChallengeType,
        val difficulty: ChallengeDifficulty,
    ) : KairosIntent

    data object TriggerTestAlarm : KairosIntent

    data object SnoozeActiveAlarm : KairosIntent

    data object DismissActiveAlarm : KairosIntent

    data object ExportBackup : KairosIntent

    data object ImportBackup : KairosIntent

    data class OpenUrl(val url: String) : KairosIntent

    data object ClearStatusMessage : KairosIntent

    data object SignInWithGoogle : KairosIntent

    data object SignOutGoogle : KairosIntent
}

@OptIn(ExperimentalTime::class)
class KairosAppController(
    private val services: KairosPlatformServices,
    private val scope: CoroutineScope,
) {
    private val repository = KairosRepository(services.storage)
    private val icsSyncService = KmpIcsSyncService(services.httpClient)
    private val aiService = KairosAiService(services.httpClient)
    private val googleOAuthService = GoogleOAuthService(services.httpClient)
    private val googleCalendarService = GoogleCalendarApiService(services.httpClient)
    private val timeZone = TimeZone.currentSystemDefault()

    private val alarmController =
        AlarmRuntimeController(
            scope = scope,
            notifier = services.alarmNotifier,
            checklistsProvider = { eventId -> repository.getChecklistsForEvent(eventId) },
            preferencesProvider = { repository.state.value.preferences },
        )

    private val today: LocalDate
        get() = Instant.fromEpochMilliseconds(Clock.System.now().toEpochMilliseconds()).toLocalDateTime(timeZone).date

    private val _uiState =
        MutableStateFlow(
            KairosAppUiState(
                capabilities = services.calendarBridge.capabilities(),
                selectedDate = today,
                displayedMonth = LocalDate(today.year, today.month, 1),
            ),
        )
    val uiState: StateFlow<KairosAppUiState> = _uiState.asStateFlow()

    private var nativeCalendars: List<DeviceCalendar> = emptyList()
    private var nativeEventsWithCal: List<Pair<Event, Long>> = emptyList()
    private var googleCalendarRecords: List<GoogleCalendarRecord> = emptyList()
    private var googleEventRecords: List<GoogleEventRecord> = emptyList()

    init {
        alarmController.startMonitoring()
        observeStateFlows()
        refreshAll()
    }

    private fun observeStateFlows() {
        scope.launch {
            repository.state.collect { persisted ->
                val resolvedStrings = resolveStrings(persisted.preferences.languageCode, systemLanguageCode())
                _uiState.update { current ->
                    current.copy(
                        strings = resolvedStrings,
                        preferences = persisted.preferences,
                        checklists = persisted.checklists,
                        chatSessions = persisted.chatSessions,
                        activeChatSessionId =
                            current.activeChatSessionId ?: persisted.chatSessions.firstOrNull()?.id,
                        aiBriefing = persisted.cachedBriefingText ?: current.aiBriefing,
                        googleAccount = persisted.googleAuthState.profile,
                    )
                }
                rebuildMergedAgenda()
            }
        }
        scope.launch {
            alarmController.activeAlarm.collect { active ->
                _uiState.update { it.copy(activeAlarm = active) }
            }
        }
        scope.launch {
            alarmController.scheduledAlarms.collect { scheduled ->
                _uiState.update { it.copy(scheduledAlarms = scheduled) }
            }
        }
    }

    fun handleIntent(intent: KairosIntent) {
        when (intent) {
            is KairosIntent.Navigate -> _uiState.update { it.copy(destination = intent.destination) }
            is KairosIntent.SelectDate -> _uiState.update { it.copy(selectedDate = intent.date) }
            is KairosIntent.ChangeMonth -> onChangeMonth(intent.deltaMonths)
            KairosIntent.SyncAll -> refreshAll(syncSubscriptions = true)
            KairosIntent.RequestAppleCalendarPermission -> onRequestAppleCalendar()
            is KairosIntent.ToggleGlobalAlarms ->
                repository.updatePreferences { it.copy(isGlobalAlarmEnabled = intent.enabled) }
            is KairosIntent.ToggleCalendarEnabled -> onToggleCalendarEnabled(intent.calendarId, intent.enabled)
            is KairosIntent.ToggleEventAlarm -> onToggleEventAlarm(intent.eventId, intent.enabled)
            is KairosIntent.CreateLocalCalendar -> repository.createLocalCalendar(intent.name, intent.color)
            is KairosIntent.DeleteLocalCalendar -> repository.deleteLocalCalendar(intent.calendarId)
            is KairosIntent.SaveEvent -> onSaveEvent(intent.event)
            is KairosIntent.DeleteEvent -> onDeleteEvent(intent.eventId)
            is KairosIntent.AddChecklistItem -> {
                repository.addChecklistItem(intent.eventId, intent.text)
                alarmController.refreshChecklistForActiveAlarm()
            }
            is KairosIntent.ToggleChecklistItem -> {
                repository.toggleChecklistItem(intent.itemId, intent.isChecked)
                alarmController.refreshChecklistForActiveAlarm()
            }
            is KairosIntent.DeleteChecklistItem -> {
                repository.deleteChecklistItem(intent.itemId)
                alarmController.refreshChecklistForActiveAlarm()
            }
            is KairosIntent.AddIcsSubscription -> onAddIcsSubscription(intent.name, intent.url, intent.alarmsEnabled)
            is KairosIntent.SyncSubscription -> onSyncSubscription(intent.subscriptionId)
            is KairosIntent.RemoveSubscription -> repository.removeSubscription(intent.subscriptionId)
            KairosIntent.ImportIcsFromFile -> onImportIcsFile()
            is KairosIntent.SelectInsightsPeriod -> onSelectInsightsPeriod(intent.period)
            KairosIntent.GenerateAiBriefing -> onGenerateAiBriefing()
            is KairosIntent.CreateChatSession -> {
                val created = repository.createChatSession(intent.title)
                _uiState.update { it.copy(activeChatSessionId = created.id) }
            }
            is KairosIntent.SelectChatSession -> _uiState.update { it.copy(activeChatSessionId = intent.sessionId) }
            is KairosIntent.DeleteChatSession -> repository.deleteChatSession(intent.sessionId)
            is KairosIntent.SendChatMessage -> onSendChatMessage(intent.text)
            is KairosIntent.ConfirmPendingAction -> onConfirmPendingAction(intent)
            is KairosIntent.DismissPendingAction ->
                repository.clearPendingAction(intent.sessionId, intent.messageId)
            is KairosIntent.UpdatePreferences -> repository.updatePreferences(intent.transform)
            is KairosIntent.AddAlarmRule ->
                repository.updatePreferences { it.copy(alarmRules = it.alarmRules + intent.rule) }
            is KairosIntent.ToggleAlarmRule ->
                repository.updatePreferences { prefs ->
                    prefs.copy(
                        alarmRules =
                            prefs.alarmRules.map { rule ->
                                if (rule.id == intent.ruleId) rule.copy(enabled = intent.enabled) else rule
                            },
                    )
                }
            is KairosIntent.DeleteAlarmRule ->
                repository.updatePreferences { prefs ->
                    prefs.copy(alarmRules = prefs.alarmRules.filterNot { it.id == intent.ruleId })
                }
            is KairosIntent.PauseAlarmsUntil -> {
                val target = intent.durationMillis?.let { Clock.System.now().toEpochMilliseconds() + it }
                repository.updatePreferences { it.copy(pauseUntilEpochMillis = target) }
            }
            is KairosIntent.SetChallenge ->
                repository.updatePreferences {
                    it.copy(alarmChallengeType = intent.type, challengeDifficulty = intent.difficulty)
                }
            KairosIntent.TriggerTestAlarm -> alarmController.triggerTestAlarm()
            KairosIntent.SnoozeActiveAlarm -> alarmController.snoozeActiveAlarm()
            KairosIntent.DismissActiveAlarm -> alarmController.dismissActiveAlarm()
            KairosIntent.ExportBackup -> onExportBackup()
            KairosIntent.ImportBackup -> onImportBackup()
            is KairosIntent.OpenUrl -> services.urlOpener.openUrl(intent.url)
            KairosIntent.ClearStatusMessage -> _uiState.update { it.copy(statusMessage = null) }
            KairosIntent.SignInWithGoogle -> onSignInWithGoogle()
            KairosIntent.SignOutGoogle -> onSignOutGoogle()
        }
    }

    private fun refreshAll(syncSubscriptions: Boolean = false) {
        scope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val hasPerm = services.calendarBridge.hasPermission()
            if (hasPerm && repository.state.value.preferences.appleCalendarSyncEnabled) {
                nativeCalendars = services.calendarBridge.fetchNativeCalendars()
                val (winStart, winEnd) = currentWindowRange()
                val nativeEvents =
                    services.calendarBridge.fetchNativeEvents(
                        startMillis = winStart,
                        endMillis = winEnd,
                        allowedCalendarIds = repository.state.value.preferences.enabledCalendarIds,
                    )
                nativeEventsWithCal = nativeEvents.map { it to (nativeCalendars.firstOrNull()?.id ?: 100_000L) }
            } else {
                nativeCalendars = emptyList()
                nativeEventsWithCal = emptyList()
            }

            if (syncSubscriptions) {
                val subs = repository.state.value.preferences.icsSubscriptions
                for (sub in subs) {
                    syncSingleSubscriptionInternal(sub)
                }
            }
            syncGoogleCalendarsInternal()
            _uiState.update { it.copy(hasNativeCalendarPermission = hasPerm, isSyncing = false) }
            rebuildMergedAgenda()
        }
    }

    private fun onSignInWithGoogle() {
        val config = resolveEffectiveOAuthConfig()
        if (config.clientId.isBlank()) {
            _uiState.update {
                it.copy(statusMessage = "Google OAuth Client ID is not configured. Set it in Settings.")
            }
            return
        }
        scope.launch {
            _uiState.update { it.copy(isSigningInGoogle = true) }
            val verifier = PkceGenerator.generateCodeVerifier()
            val challenge = PkceGenerator.codeChallengeS256(verifier)
            val oauthState = PkceGenerator.generateOAuthState()
            val authResult =
                services.googleAuthBridge.requestAuthorizationCode(
                    clientId = config.clientId,
                    scopes = GoogleOAuthService.SCOPES,
                    codeChallenge = challenge,
                    state = oauthState,
                )
            when (authResult) {
                is GoogleAuthResult.Success -> {
                    val tokensResult =
                        googleOAuthService.exchangeCodeForTokens(
                            clientId = config.clientId,
                            clientSecret = config.clientSecret,
                            code = authResult.code,
                            codeVerifier = verifier,
                            redirectUri = authResult.redirectUri,
                        )
                    tokensResult.fold(
                        onSuccess = { tokens ->
                            val profileResult = googleOAuthService.fetchUserProfile(tokens.accessToken)
                            profileResult.fold(
                                onSuccess = { profile ->
                                    repository.updateGoogleAuthState(GoogleAuthState(profile, tokens))
                                    _uiState.update {
                                        it.copy(
                                            isSigningInGoogle = false,
                                            statusMessage = "Signed in as ${profile.email}",
                                        )
                                    }
                                    refreshAll(syncSubscriptions = false)
                                },
                                onFailure = { err ->
                                    _uiState.update {
                                        it.copy(isSigningInGoogle = false, statusMessage = err.message)
                                    }
                                },
                            )
                        },
                        onFailure = { err ->
                            _uiState.update { it.copy(isSigningInGoogle = false, statusMessage = err.message) }
                        },
                    )
                }
                GoogleAuthResult.Cancelled ->
                    _uiState.update { it.copy(isSigningInGoogle = false) }
                is GoogleAuthResult.Error ->
                    _uiState.update { it.copy(isSigningInGoogle = false, statusMessage = authResult.message) }
            }
        }
    }

    private fun onSignOutGoogle() {
        val tokens = repository.state.value.googleAuthState.tokens
        scope.launch {
            if (tokens != null) {
                googleOAuthService.revokeToken(tokens.refreshToken ?: tokens.accessToken)
            }
            googleCalendarRecords = emptyList()
            googleEventRecords = emptyList()
            repository.clearGoogleAuthState()
            _uiState.update { it.copy(statusMessage = "Signed out of Google.") }
            rebuildMergedAgenda()
        }
    }

    private fun onSaveEvent(event: StoredEvent) {
        val googleCal = googleCalendarRecords.firstOrNull { it.deviceCalendar.id == event.calendarId }
        if (googleCal == null) {
            repository.createOrUpdateLocalEvent(event)
            return
        }
        scope.launch {
            val token = getValidGoogleAccessToken()
            if (token == null) {
                _uiState.update { it.copy(statusMessage = "Google session expired. Please sign in again.") }
                return@launch
            }
            val result =
                googleCalendarService.createEvent(
                    accessToken = token,
                    googleCalendarId = googleCal.googleCalendarId,
                    title = event.title,
                    startMillis = event.startTime,
                    endMillis = event.endTime,
                    isAllDay = event.isAllDay,
                    location = event.location,
                    description = event.description,
                    timeZone = timeZone,
                )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Saved to Google Calendar.") }
                    refreshAll(syncSubscriptions = false)
                },
                onFailure = { err -> _uiState.update { it.copy(statusMessage = err.message) } },
            )
        }
    }

    private fun onDeleteEvent(eventId: Long) {
        val googleEv = googleEventRecords.firstOrNull { it.event.id == eventId }
        if (googleEv == null) {
            repository.deleteLocalEvent(eventId)
            return
        }
        scope.launch {
            val token = getValidGoogleAccessToken() ?: return@launch
            val result =
                googleCalendarService.deleteEvent(
                    accessToken = token,
                    googleCalendarId = googleEv.googleCalendarId,
                    googleEventId = googleEv.googleEventId,
                )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Deleted from Google Calendar.") }
                    refreshAll(syncSubscriptions = false)
                },
                onFailure = { err -> _uiState.update { it.copy(statusMessage = err.message) } },
            )
        }
    }

    private suspend fun syncGoogleCalendarsInternal() {
        val authState = repository.state.value.googleAuthState
        if (!authState.isSignedIn) {
            googleCalendarRecords = emptyList()
            googleEventRecords = emptyList()
            return
        }
        val token = getValidGoogleAccessToken() ?: return
        val calResult = googleCalendarService.listCalendars(token)
        val calendars = calResult.getOrNull() ?: return
        googleCalendarRecords = calendars

        val enabledIds = repository.state.value.preferences.enabledCalendarIds
        val (winStart, winEnd) = currentWindowRange()
        val fetchedEvents = mutableListOf<GoogleEventRecord>()
        for (cal in calendars) {
            if (enabledIds.isNotEmpty() && cal.deviceCalendar.id !in enabledIds) continue
            val evRes =
                googleCalendarService.listEvents(
                    accessToken = token,
                    googleCalendarId = cal.googleCalendarId,
                    calendarNumericId = cal.deviceCalendar.id,
                    calendarColor = cal.deviceCalendar.color,
                    timeMinMillis = winStart,
                    timeMaxMillis = winEnd,
                )
            evRes.getOrNull()?.let { fetchedEvents.addAll(it) }
        }
        googleEventRecords = fetchedEvents
    }

    private suspend fun getValidGoogleAccessToken(): String? {
        val authState = repository.state.value.googleAuthState
        val tokens = authState.tokens ?: return null
        val now = Clock.System.now().toEpochMilliseconds()
        if (tokens.expiresAtEpochMillis - now > TOKEN_REFRESH_BUFFER_MS) {
            return tokens.accessToken
        }
        val refreshToken = tokens.refreshToken ?: return null
        val config = resolveEffectiveOAuthConfig()
        if (config.clientId.isBlank()) return null
        val refreshed =
            googleOAuthService.refreshAccessToken(
                clientId = config.clientId,
                clientSecret = config.clientSecret,
                refreshToken = refreshToken,
            ).getOrNull() ?: return null
        repository.updateGoogleAuthState(authState.copy(tokens = refreshed))
        return refreshed.accessToken
    }

    private fun resolveEffectiveOAuthConfig(): GoogleOAuthConfig {
        val prefs = repository.state.value.preferences
        val platformConfig = services.googleAuthBridge.defaultOAuthConfig()
        val clientId = prefs.googleDesktopClientId.trim().ifBlank { platformConfig.clientId }
        val clientSecret = prefs.googleDesktopClientSecret.trim().ifBlank { platformConfig.clientSecret }
        return GoogleOAuthConfig(
            clientId = clientId,
            clientSecret = clientSecret,
            redirectUri = platformConfig.redirectUri,
        )
    }

    private fun onChangeMonth(delta: Int) {
        _uiState.update { current ->
            val nextMonth =
                if (delta >= 0) {
                    current.displayedMonth.plus(delta, DateTimeUnit.MONTH)
                } else {
                    current.displayedMonth.minus(-delta, DateTimeUnit.MONTH)
                }
            current.copy(displayedMonth = nextMonth)
        }
        refreshAll(syncSubscriptions = false)
    }

    private fun onRequestAppleCalendar() {
        scope.launch {
            val granted = services.calendarBridge.requestPermission()
            _uiState.update { it.copy(hasNativeCalendarPermission = granted) }
            if (granted) {
                refreshAll(syncSubscriptions = false)
            } else {
                _uiState.update { it.copy(statusMessage = "Calendar permission was not granted.") }
            }
        }
    }

    private fun onToggleCalendarEnabled(
        calendarId: Long,
        enabled: Boolean,
    ) {
        val allIds = _uiState.value.calendars.map { it.id }.toSet()
        repository.updatePreferences { prefs ->
            val currentSet = prefs.enabledCalendarIds.ifEmpty { allIds }
            val nextSet = if (enabled) currentSet + calendarId else currentSet - calendarId
            prefs.copy(enabledCalendarIds = nextSet)
        }
    }

    private fun onToggleEventAlarm(
        eventId: Long,
        enabled: Boolean,
    ) {
        val idKey = eventId.toString()
        repository.updatePreferences { prefs ->
            val next = if (enabled) prefs.disabledEventIds - idKey else prefs.disabledEventIds + idKey
            prefs.copy(disabledEventIds = next)
        }
    }

    private fun onAddIcsSubscription(
        name: String,
        url: String,
        alarmsEnabled: Boolean,
    ) {
        if (name.isBlank() || url.isBlank()) return
        val now = Clock.System.now().toEpochMilliseconds()
        val sub =
            IcsSubscription(
                id = "ics_$now",
                url = icsSyncService.normalizeUrl(url),
                calendarName = name.trim(),
                alarmsEnabled = alarmsEnabled,
            )
        scope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val error = syncSingleSubscriptionInternal(sub)
            _uiState.update {
                it.copy(
                    isSyncing = false,
                    statusMessage = error ?: "Subscribed & synced: ${sub.calendarName}",
                )
            }
        }
    }

    private fun onSyncSubscription(subscriptionId: String) {
        val sub =
            repository.state.value.preferences.icsSubscriptions.firstOrNull { it.id == subscriptionId } ?: return
        scope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val error = syncSingleSubscriptionInternal(sub)
            _uiState.update {
                it.copy(
                    isSyncing = false,
                    statusMessage = error ?: "Synced ${sub.calendarName}",
                )
            }
        }
    }

    private suspend fun syncSingleSubscriptionInternal(subscription: IcsSubscription): String? {
        val result = icsSyncService.fetchSubscription(subscription)
        return result.fold(
            onSuccess = { outcome ->
                if (!outcome.wasNotModified) {
                    repository.replaceSubscriptionEvents(outcome.updatedSubscription, outcome.parsedEvents)
                } else {
                    repository.updatePreferences { prefs ->
                        val updatedList =
                            prefs.icsSubscriptions.map {
                                if (it.id == subscription.id) outcome.updatedSubscription else it
                            }
                        prefs.copy(icsSubscriptions = updatedList)
                    }
                }
                null
            },
            onFailure = { err ->
                val failed = subscription.copy(lastError = err.message ?: "Sync failed")
                repository.updatePreferences { prefs ->
                    val list = prefs.icsSubscriptions
                    val nextList =
                        if (list.any { it.id == failed.id }) {
                            list.map { if (it.id == failed.id) failed else it }
                        } else {
                            list + failed
                        }
                    prefs.copy(icsSubscriptions = nextList)
                }
                err.message ?: "Sync failed"
            },
        )
    }

    private fun onImportIcsFile() {
        scope.launch {
            val content = services.filePicker.pickTextFile("Import .ics Calendar", listOf("ics")) ?: return@launch
            val parsed = KmpIcsParser.parseIcsWithMetadata(content)
            if (parsed.isEmpty()) {
                _uiState.update { it.copy(statusMessage = "No valid events found in .ics file.") }
                return@launch
            }
            val cal = repository.createLocalCalendar("Imported ICS")
            for (item in parsed) {
                val ev = item.event
                repository.createOrUpdateLocalEvent(
                    StoredEvent(
                        id = 0L,
                        calendarId = cal.id,
                        title = ev.title,
                        startTime = ev.startTime,
                        endTime = ev.endTime,
                        isAllDay = ev.isAllDay,
                        location = ev.location,
                        description = item.description,
                        meetingUrl = ev.meetingUrl,
                        rrule = item.rrule,
                        uid = item.uid,
                    ),
                )
            }
            _uiState.update { it.copy(statusMessage = "Imported ${parsed.size} event(s).") }
        }
    }

    private fun onSelectInsightsPeriod(period: InsightsPeriod) {
        _uiState.update { it.copy(insightsPeriod = period) }
        rebuildMergedAgenda()
    }

    private fun onGenerateAiBriefing() {
        val prefs = repository.state.value.preferences
        val todayEvents = eventsForDay(today)
        scope.launch {
            _uiState.update { it.copy(isGeneratingBriefing = true) }
            val result =
                aiService.generateAiBriefing(
                    apiKey = prefs.geminiApiKey,
                    model = prefs.geminiModel,
                    eventsToday = todayEvents,
                    languageCode = resolveEffectiveLanguage(),
                    timeZone = timeZone,
                )
            when (result) {
                is AiReplyResult.Success -> {
                    repository.cacheBriefing(today.toString(), result.text)
                    _uiState.update { it.copy(aiBriefing = result.text, isGeneratingBriefing = false) }
                }
                is AiReplyResult.Failure -> {
                    _uiState.update { it.copy(isGeneratingBriefing = false, statusMessage = result.message) }
                }
            }
        }
    }

    private fun onSendChatMessage(text: String) {
        if (text.isBlank()) return
        val now = Clock.System.now().toEpochMilliseconds()
        val sessionId =
            _uiState.value.activeChatSessionId ?: repository.createChatSession(text.take(32)).id
        val userMsg =
            ChatMessage(
                id = "u_$now",
                isUser = true,
                text = text.trim(),
                timestampMillis = now,
            )
        repository.appendChatMessage(sessionId, userMsg)
        _uiState.update { it.copy(activeChatSessionId = sessionId, isSendingChat = true) }

        val history =
            repository.state.value.chatSessions.firstOrNull { it.id == sessionId }?.messages.orEmpty()
        val prefs = repository.state.value.preferences
        val upcoming =
            _uiState.value.allEvents.filter { it.endTime >= now }.sortedBy { it.startTime }

        scope.launch {
            val result =
                aiService.sendChatMessage(
                    apiKey = prefs.geminiApiKey,
                    model = prefs.geminiModel,
                    history = history,
                    userPrompt = text.trim(),
                    upcomingEvents = upcoming,
                    isGlobalAlarmEnabled = prefs.isGlobalAlarmEnabled,
                    languageCode = resolveEffectiveLanguage(),
                    timeZone = timeZone,
                )
            val replyNow = Clock.System.now().toEpochMilliseconds()
            val botMsg =
                when (result) {
                    is AiReplyResult.Success ->
                        ChatMessage(
                            id = "a_$replyNow",
                            isUser = false,
                            text = result.text,
                            timestampMillis = replyNow,
                            pendingAction = result.pendingAction,
                        )
                    is AiReplyResult.Failure ->
                        ChatMessage(
                            id = "a_$replyNow",
                            isUser = false,
                            text = result.message,
                            timestampMillis = replyNow,
                        )
                }
            repository.appendChatMessage(sessionId, botMsg)
            _uiState.update { it.copy(isSendingChat = false) }
        }
    }

    private fun onConfirmPendingAction(intent: KairosIntent.ConfirmPendingAction) {
        val action = intent.action
        when (action.toolName) {
            "create_event" -> {
                val now = Clock.System.now().toEpochMilliseconds()
                val start = action.startTimeMillis ?: (now + 3_600_000L)
                val end = action.endTimeMillis ?: (start + 1_800_000L)
                val targetGoogleCal = googleCalendarRecords.firstOrNull { it.deviceCalendar.isWritable }
                val defaultCalId =
                    targetGoogleCal?.deviceCalendar?.id
                        ?: repository.state.value.localCalendars.firstOrNull()?.id
                        ?: 1L
                onSaveEvent(
                    StoredEvent(
                        id = 0L,
                        calendarId = defaultCalId,
                        title = action.title?.takeIf { it.isNotBlank() } ?: "New Event",
                        startTime = start,
                        endTime = end,
                        isAllDay = action.isAllDay,
                        location = action.location,
                    ),
                )
                _uiState.update { it.copy(statusMessage = "Event created: ${action.title.orEmpty()}") }
            }
            "toggle_global_alarms" -> {
                val current = repository.state.value.preferences.isGlobalAlarmEnabled
                repository.updatePreferences { it.copy(isGlobalAlarmEnabled = !current) }
            }
        }
        repository.clearPendingAction(intent.sessionId, intent.messageId)
    }

    private fun onExportBackup() {
        scope.launch {
            val raw = repository.exportBackupJson()
            val ok = services.filePicker.saveTextFile("Export Kairos Backup", "kairos_backup.json", raw)
            _uiState.update {
                it.copy(statusMessage = if (ok) "Backup exported successfully." else "Backup export canceled.")
            }
        }
    }

    private fun onImportBackup() {
        scope.launch {
            val raw = services.filePicker.pickTextFile("Import Kairos Backup", listOf("json")) ?: return@launch
            val result = repository.importBackupJson(raw)
            _uiState.update {
                it.copy(
                    statusMessage =
                        result.fold(
                            onSuccess = { "Backup restored successfully." },
                            onFailure = { err -> err.message ?: "Invalid backup file." },
                        ),
                )
            }
        }
    }

    private fun rebuildMergedAgenda() {
        val persisted = repository.state.value
        val prefs = persisted.preferences
        val (winStart, winEnd) = currentWindowRange()
        val localExpanded = repository.getExpandedLocalEvents(winStart, winEnd, timeZone)
        val googleCalendars = googleCalendarRecords.map { it.deviceCalendar }
        val googleEventsWithCal = googleEventRecords.map { it.event to it.calendarNumericId }
        val allCalendars =
            persisted.localCalendars.map { it.toDeviceCalendar() } + googleCalendars + nativeCalendars
        val mergedRaw = (localExpanded + googleEventsWithCal + nativeEventsWithCal)

        val annotatedEvents =
            AlarmEngine.annotateConflictsAndBackToBack(mergedRaw.map { it.first }, timeZone)
        val annotatedByKey = annotatedEvents.associateBy { "${it.id}_${it.startTime}" }
        val mergedWithStatus =
            mergedRaw.map { (ev, calId) ->
                val base = annotatedByKey["${ev.id}_${ev.startTime}"] ?: ev
                val isDisabled = base.id.toString() in prefs.disabledEventIds
                base.copy(isAlarmEnabled = prefs.isGlobalAlarmEnabled && !isDisabled) to calId
            }.sortedBy { it.first.startTime }

        alarmController.updateSchedule(mergedWithStatus, prefs)

        val currentStrings = resolveStrings(prefs.languageCode, systemLanguageCode())
        val todayEvents =
            mergedWithStatus
                .map { it.first }
                .filter { isEventOnDate(it, today) }
        val offlineBriefingText =
            aiService.generateOfflineBriefing(
                eventsToday = todayEvents,
                strings = currentStrings.offlineBriefingStrings,
                timeZone = timeZone,
            )
        val insights =
            MeetingInsightsCalculator.calculate(
                events = mergedWithStatus.map { it.first },
                period = _uiState.value.insightsPeriod,
                anchorDate = _uiState.value.selectedDate,
                timeZone = timeZone,
            )

        _uiState.update { current ->
            current.copy(
                calendars = allCalendars,
                eventsWithCalendar = mergedWithStatus,
                offlineBriefing = offlineBriefingText,
                insightsSummary = insights,
            )
        }
    }

    private fun eventsForDay(date: LocalDate): List<Event> = _uiState.value.allEvents.filter { isEventOnDate(it, date) }

    private fun isEventOnDate(
        event: Event,
        date: LocalDate,
    ): Boolean {
        val zone = if (event.isAllDay) TimeZone.UTC else timeZone
        val eventDate = Instant.fromEpochMilliseconds(event.startTime).toLocalDateTime(zone).date
        return eventDate == date
    }

    private fun currentWindowRange(): Pair<Long, Long> {
        val month = _uiState.value.displayedMonth
        val start = month.minus(7, DateTimeUnit.DAY).atStartOfDayIn(timeZone).toEpochMilliseconds()
        val end = month.plus(45, DateTimeUnit.DAY).atStartOfDayIn(timeZone).toEpochMilliseconds()
        return start to end
    }

    private fun resolveEffectiveLanguage(): String {
        val code = repository.state.value.preferences.languageCode
        return if (code == "system") systemLanguageCode() else code
    }

    companion object {
        private const val TOKEN_REFRESH_BUFFER_MS = 60_000L
    }
}
