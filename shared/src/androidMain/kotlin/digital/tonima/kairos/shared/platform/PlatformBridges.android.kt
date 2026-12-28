package digital.tonima.kairos.shared.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.shared.google.AndroidStubGoogleAuthBridge
import digital.tonima.kairos.shared.model.ActiveAlarm
import digital.tonima.kairos.shared.model.PlatformCapabilities
import digital.tonima.kairos.shared.model.ScheduledAlarmEntry
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.Locale

object AndroidBridgeContext {
    @Volatile
    var appContext: Context? = null
}

class AndroidPlatformStorage : PlatformStorage {
    private val baseDir: File by lazy {
        val ctx = AndroidBridgeContext.appContext
        val root = ctx?.filesDir ?: File(System.getProperty("java.io.tmpdir").orEmpty().ifBlank { "." })
        File(root, "kairos_kmp").apply { mkdirs() }
    }

    override fun readText(fileName: String): String? {
        val file = File(baseDir, fileName)
        if (!file.exists()) return null
        return try {
            file.readText(Charsets.UTF_8)
        } catch (_: IOException) {
            null
        }
    }

    override fun writeText(
        fileName: String,
        content: String,
    ): Boolean =
        try {
            File(baseDir, fileName).writeText(content, Charsets.UTF_8)
            true
        } catch (_: IOException) {
            false
        }

    override fun storageDirectoryPath(): String = baseDir.absolutePath
}

class AndroidStubCalendarBridge : PlatformCalendarBridge {
    override fun capabilities(): PlatformCapabilities =
        PlatformCapabilities(
            platformName = "Android",
            supportsNativeAppleCalendar = false,
            supportsSystemTray = false,
            supportsFilePicker = false,
            supportsNativeAlarmWindow = false,
        )

    override suspend fun hasPermission(): Boolean = false

    override suspend fun requestPermission(): Boolean = false

    override suspend fun fetchNativeCalendars(): List<DeviceCalendar> = emptyList()

    override suspend fun fetchNativeEvents(
        startMillis: Long,
        endMillis: Long,
        allowedCalendarIds: Set<Long>,
    ): List<Event> = emptyList()

    override suspend fun createNativeEvent(
        calendarId: Long,
        title: String,
        startTimeMillis: Long,
        endTimeMillis: Long,
        isAllDay: Boolean,
        location: String?,
        description: String?,
    ): Boolean = false
}

class AndroidStubAlarmNotifier : PlatformAlarmNotifier {
    override fun schedulePlatformNotification(entry: ScheduledAlarmEntry) = Unit

    override fun cancelAllScheduled() = Unit

    override fun onAlarmTriggered(activeAlarm: ActiveAlarm) = Unit

    override fun startAlarmSound(escalating: Boolean) = Unit

    override fun stopAlarmSound() = Unit

    override fun showSystemNotification(
        title: String,
        body: String,
    ) = Unit
}

class AndroidUrlOpener : PlatformUrlOpener {
    override fun openUrl(url: String): Boolean {
        val ctx = AndroidBridgeContext.appContext ?: return false
        return try {
            val intent =
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            ctx.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}

class AndroidFilePicker(
    private val storage: PlatformStorage,
) : PlatformFilePicker {
    override suspend fun pickTextFile(
        title: String,
        extensions: List<String>,
    ): String? = null

    override suspend fun saveTextFile(
        title: String,
        suggestedName: String,
        content: String,
    ): Boolean = storage.writeText(suggestedName, content)
}

actual fun createPlatformHttpClient(): HttpClient =
    HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }

actual fun systemLanguageCode(): String = Locale.getDefault().language.lowercase()

actual fun createPlatformServices(): KairosPlatformServices {
    val storage = AndroidPlatformStorage()
    return KairosPlatformServices(
        storage = storage,
        calendarBridge = AndroidStubCalendarBridge(),
        alarmNotifier = AndroidStubAlarmNotifier(),
        urlOpener = AndroidUrlOpener(),
        filePicker = AndroidFilePicker(storage),
        httpClient = createPlatformHttpClient(),
        googleAuthBridge = AndroidStubGoogleAuthBridge(),
    )
}
