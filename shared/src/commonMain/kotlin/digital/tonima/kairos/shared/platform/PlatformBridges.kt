package digital.tonima.kairos.shared.platform

import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.shared.google.GoogleAuthResult
import digital.tonima.kairos.shared.google.GoogleOAuthConfig
import digital.tonima.kairos.shared.model.ActiveAlarm
import digital.tonima.kairos.shared.model.PlatformCapabilities
import digital.tonima.kairos.shared.model.ScheduledAlarmEntry
import io.ktor.client.HttpClient

interface PlatformStorage {
    fun readText(fileName: String): String?

    fun writeText(
        fileName: String,
        content: String,
    ): Boolean

    fun storageDirectoryPath(): String
}

interface PlatformCalendarBridge {
    fun capabilities(): PlatformCapabilities

    suspend fun hasPermission(): Boolean

    suspend fun requestPermission(): Boolean

    suspend fun fetchNativeCalendars(): List<DeviceCalendar>

    suspend fun fetchNativeEvents(
        startMillis: Long,
        endMillis: Long,
        allowedCalendarIds: Set<Long>,
    ): List<Event>

    suspend fun createNativeEvent(
        calendarId: Long,
        title: String,
        startTimeMillis: Long,
        endTimeMillis: Long,
        isAllDay: Boolean,
        location: String?,
        description: String?,
    ): Boolean
}

interface PlatformAlarmNotifier {
    fun schedulePlatformNotification(entry: ScheduledAlarmEntry)

    fun cancelAllScheduled()

    fun onAlarmTriggered(activeAlarm: ActiveAlarm)

    fun startAlarmSound(escalating: Boolean)

    fun stopAlarmSound()

    fun showSystemNotification(
        title: String,
        body: String,
    )
}

interface PlatformUrlOpener {
    fun openUrl(url: String): Boolean
}

interface PlatformFilePicker {
    suspend fun pickTextFile(
        title: String,
        extensions: List<String>,
    ): String?

    suspend fun saveTextFile(
        title: String,
        suggestedName: String,
        content: String,
    ): Boolean
}

interface PlatformGoogleAuthBridge {
    fun defaultOAuthConfig(): GoogleOAuthConfig

    suspend fun requestAuthorizationCode(
        clientId: String,
        scopes: List<String>,
        codeChallenge: String,
        state: String,
    ): GoogleAuthResult
}

data class KairosPlatformServices(
    val storage: PlatformStorage,
    val calendarBridge: PlatformCalendarBridge,
    val alarmNotifier: PlatformAlarmNotifier,
    val urlOpener: PlatformUrlOpener,
    val filePicker: PlatformFilePicker,
    val httpClient: HttpClient,
    val googleAuthBridge: PlatformGoogleAuthBridge,
)

expect fun createPlatformHttpClient(): HttpClient

expect fun systemLanguageCode(): String

expect fun createPlatformServices(): KairosPlatformServices
