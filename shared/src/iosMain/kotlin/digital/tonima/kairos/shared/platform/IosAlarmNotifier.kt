package digital.tonima.kairos.shared.platform

import digital.tonima.kairos.shared.model.ActiveAlarm
import digital.tonima.kairos.shared.model.ScheduledAlarmEntry
import platform.AudioToolbox.AudioServicesPlaySystemSound
import platform.AudioToolbox.kSystemSoundID_Vibrate
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class IosAlarmNotifier : PlatformAlarmNotifier {
    private val center = UNUserNotificationCenter.currentNotificationCenter()

    init {
        center.requestAuthorizationWithOptions(
            options = UNAuthorizationOptionAlert or UNAuthorizationOptionSound,
            completionHandler = { _, _ -> },
        )
    }

    override fun schedulePlatformNotification(entry: ScheduledAlarmEntry) {
        val now = Clock.System.now().toEpochMilliseconds()
        val delaySec = ((entry.triggerEpochMillis - now) / 1000.0).coerceAtLeast(1.0)
        val content =
            UNMutableNotificationContent().apply {
                setTitle(entry.event.title)
                setBody(entry.event.location ?: "Kairós Alarm")
                setSound(UNNotificationSound.defaultSound())
            }
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(delaySec, repeats = false)
        val request =
            UNNotificationRequest.requestWithIdentifier(
                identifier = entry.firingKey,
                content = content,
                trigger = trigger,
            )
        center.addNotificationRequest(request, withCompletionHandler = null)
    }

    override fun cancelAllScheduled() {
        center.removeAllPendingNotificationRequests()
    }

    override fun onAlarmTriggered(activeAlarm: ActiveAlarm) {
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
    }

    override fun startAlarmSound(escalating: Boolean) {
        AudioServicesPlaySystemSound(ALARM_SYSTEM_SOUND_ID)
    }

    override fun stopAlarmSound() {
        // System sound is short-lived; notification sound stops on dismissal.
    }

    override fun showSystemNotification(
        title: String,
        body: String,
    ) {
        val content =
            UNMutableNotificationContent().apply {
                setTitle(title)
                setBody(body)
                setSound(UNNotificationSound.defaultSound())
            }
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(1.0, repeats = false)
        val id = "kairos_now_${Clock.System.now().toEpochMilliseconds()}"
        val request = UNNotificationRequest.requestWithIdentifier(id, content, trigger)
        center.addNotificationRequest(request, withCompletionHandler = null)
    }

    companion object {
        private const val ALARM_SYSTEM_SOUND_ID = 1005u
    }
}
