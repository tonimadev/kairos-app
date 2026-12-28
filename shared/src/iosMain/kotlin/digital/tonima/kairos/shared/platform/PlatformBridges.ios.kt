package digital.tonima.kairos.shared.platform

import digital.tonima.kairos.shared.google.IosGoogleAuthBridge
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import platform.Foundation.preferredLanguages
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard

class IosUrlOpener : PlatformUrlOpener {
    override fun openUrl(url: String): Boolean {
        val nsUrl = NSURL.URLWithString(url.trim()) ?: return false
        UIApplication.sharedApplication.openURL(nsUrl, options = emptyMap<Any?, Any?>(), completionHandler = null)
        return true
    }
}

class IosFilePicker(
    private val storage: PlatformStorage,
) : PlatformFilePicker {
    override suspend fun pickTextFile(
        title: String,
        extensions: List<String>,
    ): String? {
        val pasted = UIPasteboard.generalPasteboard.string
        return pasted?.takeIf { it.isNotBlank() }
    }

    override suspend fun saveTextFile(
        title: String,
        suggestedName: String,
        content: String,
    ): Boolean {
        UIPasteboard.generalPasteboard.string = content
        return storage.writeText(suggestedName, content)
    }
}

actual fun createPlatformHttpClient(): HttpClient =
    HttpClient(Darwin) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }

actual fun systemLanguageCode(): String {
    val first = NSLocale.preferredLanguages.firstOrNull() as? String ?: "en"
    return first.substringBefore('-').substringBefore('_').lowercase()
}

actual fun createPlatformServices(): KairosPlatformServices {
    val storage = IosPlatformStorage()
    return KairosPlatformServices(
        storage = storage,
        calendarBridge = IosEventKitBridge(),
        alarmNotifier = IosAlarmNotifier(),
        urlOpener = IosUrlOpener(),
        filePicker = IosFilePicker(storage),
        httpClient = createPlatformHttpClient(),
        googleAuthBridge = IosGoogleAuthBridge(),
    )
}
