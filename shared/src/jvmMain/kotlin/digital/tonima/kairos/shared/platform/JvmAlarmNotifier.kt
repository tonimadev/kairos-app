package digital.tonima.kairos.shared.platform

import digital.tonima.kairos.shared.model.ActiveAlarm
import digital.tonima.kairos.shared.model.ScheduledAlarmEntry
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineUnavailableException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

object DesktopNotificationBridge {
    var onNotificationCallback: ((title: String, body: String) -> Unit)? = null
}

class JvmAlarmNotifier : PlatformAlarmNotifier {
    private val isPlaying = AtomicBoolean(false)
    private var audioThread: Thread? = null

    override fun schedulePlatformNotification(entry: ScheduledAlarmEntry) {
        // Desktop scheduling is driven in real time by AlarmRuntimeController while the tray app runs.
    }

    override fun cancelAllScheduled() {
        // Handled by AlarmRuntimeController state replacement.
    }

    override fun onAlarmTriggered(activeAlarm: ActiveAlarm) {
        // Handled by ActiveAlarm window observer in :desktopApp.
    }

    override fun startAlarmSound(escalating: Boolean) {
        if (!isPlaying.compareAndSet(false, true)) return
        audioThread =
            thread(isDaemon = true, name = "kairos-alarm-audio") {
                playChimeLoop(escalating)
            }
    }

    override fun stopAlarmSound() {
        isPlaying.set(false)
        audioThread?.interrupt()
        audioThread = null
    }

    override fun showSystemNotification(
        title: String,
        body: String,
    ) {
        DesktopNotificationBridge.onNotificationCallback?.invoke(title, body)
        when (DesktopOs.current()) {
            DesktopOs.MACOS -> sendMacNotification(title, body)
            DesktopOs.LINUX -> sendLinuxNotification(title, body)
            DesktopOs.WINDOWS -> Unit
        }
    }

    private fun playChimeLoop(escalating: Boolean) {
        val format = AudioFormat(SAMPLE_RATE, 16, 1, true, false)
        val line =
            try {
                AudioSystem.getSourceDataLine(format).apply {
                    open(format, SAMPLE_RATE.toInt())
                    start()
                }
            } catch (_: LineUnavailableException) {
                isPlaying.set(false)
                return
            } catch (_: IllegalArgumentException) {
                isPlaying.set(false)
                return
            }

        try {
            var cycle = 0
            val frequencies = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
            while (isPlaying.get()) {
                val gain =
                    if (escalating) {
                        (0.25 + (cycle * 0.12)).coerceAtMost(0.9)
                    } else {
                        0.75
                    }
                for (freq in frequencies) {
                    if (!isPlaying.get()) break
                    val samples = synthesizeTone(freq, TONE_DURATION_MS, gain)
                    line.write(samples, 0, samples.size)
                }
                if (!isPlaying.get()) break
                val pauseBytes = ByteArray((SAMPLE_RATE * PAUSE_DURATION_MS / 1000).toInt() * 2)
                line.write(pauseBytes, 0, pauseBytes.size)
                cycle++
            }
        } finally {
            line.stop()
            line.close()
        }
    }

    private fun synthesizeTone(
        freqHz: Double,
        durationMs: Int,
        gain: Double,
    ): ByteArray {
        val sampleCount = (SAMPLE_RATE * durationMs / 1000.0).toInt()
        val buffer = ByteArray(sampleCount * 2)
        val fadeSamples = (sampleCount * 0.1).toInt().coerceAtLeast(1)

        for (i in 0 until sampleCount) {
            val env =
                when {
                    i < fadeSamples -> i.toDouble() / fadeSamples
                    i > sampleCount - fadeSamples -> (sampleCount - i).toDouble() / fadeSamples
                    else -> 1.0
                }
            val angle = 2.0 * PI * freqHz * i / SAMPLE_RATE
            val value =
                (sin(angle) * gain * env * Short.MAX_VALUE).toInt().coerceIn(
                    Short.MIN_VALUE.toInt(),
                    Short.MAX_VALUE.toInt(),
                )
            buffer[i * 2] = (value and 0xFF).toByte()
            buffer[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return buffer
    }

    private fun sendMacNotification(
        title: String,
        body: String,
    ) {
        val safeTitle = title.replace("\"", "\\\"")
        val safeBody = body.replace("\"", "\\\"")
        val script = "display notification \"$safeBody\" with title \"$safeTitle\" sound name \"Glass\""
        try {
            ProcessBuilder("osascript", "-e", script).start()
        } catch (_: IOException) {
            // Notification daemon unavailable.
        }
    }

    private fun sendLinuxNotification(
        title: String,
        body: String,
    ) {
        try {
            ProcessBuilder("notify-send", title, body).start()
        } catch (_: IOException) {
            // notify-send not installed.
        }
    }

    companion object {
        private const val SAMPLE_RATE = 44_100f
        private const val TONE_DURATION_MS = 180
        private const val PAUSE_DURATION_MS = 450
    }
}
