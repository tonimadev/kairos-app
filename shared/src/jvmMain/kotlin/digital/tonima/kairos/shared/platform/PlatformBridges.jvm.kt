package digital.tonima.kairos.shared.platform

import digital.tonima.kairos.shared.google.JvmGoogleAuthBridge
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.Locale

actual fun createPlatformHttpClient(): HttpClient =
    HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }

actual fun systemLanguageCode(): String = Locale.getDefault().language.lowercase()

actual fun createPlatformServices(): KairosPlatformServices {
    val urlOpener = JvmUrlOpener()
    return KairosPlatformServices(
        storage = JvmPlatformStorage(),
        calendarBridge = DesktopCalendarBridge(),
        alarmNotifier = JvmAlarmNotifier(),
        urlOpener = urlOpener,
        filePicker = JvmFilePicker(),
        httpClient = createPlatformHttpClient(),
        googleAuthBridge = JvmGoogleAuthBridge(urlOpener),
    )
}
