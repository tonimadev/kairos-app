package digital.tonima.kairos.shared.platform

import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.shared.ics.KmpIcsParser
import digital.tonima.kairos.shared.model.PlatformCapabilities
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.EventKit.EKAuthorizationStatusAuthorized
import platform.EventKit.EKAuthorizationStatusFullAccess
import platform.EventKit.EKCalendar
import platform.EventKit.EKEntityType
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStore
import platform.EventKit.EKSpan
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import kotlin.coroutines.resume
import kotlin.math.abs

@OptIn(ExperimentalForeignApi::class)
class IosEventKitBridge : PlatformCalendarBridge {
    private val store = EKEventStore()
    private val calendarIdMap = mutableMapOf<Long, String>()

    override fun capabilities(): PlatformCapabilities =
        PlatformCapabilities(
            platformName = "iOS",
            supportsNativeAppleCalendar = true,
            supportsSystemTray = false,
            supportsFilePicker = false,
            supportsNativeAlarmWindow = false,
        )

    override suspend fun hasPermission(): Boolean {
        val status = EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent)
        return status == EKAuthorizationStatusAuthorized || status == EKAuthorizationStatusFullAccess
    }

    override suspend fun requestPermission(): Boolean {
        if (hasPermission()) return true
        return suspendCancellableCoroutine { cont ->
            store.requestFullAccessToEventsWithCompletion { granted, _ ->
                if (cont.isActive) cont.resume(granted)
            }
        }
    }

    override suspend fun fetchNativeCalendars(): List<DeviceCalendar> {
        if (!hasPermission()) return emptyList()
        val calendars = store.calendarsForEntityType(EKEntityType.EKEntityTypeEvent)
        return calendars.mapNotNull { raw ->
            val cal = raw as? EKCalendar ?: return@mapNotNull null
            val identifier = cal.calendarIdentifier
            val numericId = stableId(identifier)
            calendarIdMap[numericId] = identifier
            DeviceCalendar(
                id = numericId,
                displayName = cal.title,
                accountName = cal.source?.title ?: "iCloud / Apple",
                color = DEFAULT_IOS_CALENDAR_COLOR,
                isWritable = cal.allowsContentModifications,
            )
        }
    }

    override suspend fun fetchNativeEvents(
        startMillis: Long,
        endMillis: Long,
        allowedCalendarIds: Set<Long>,
    ): List<Event> {
        if (!hasPermission()) return emptyList()
        val startDate = NSDate.dateWithTimeIntervalSince1970(startMillis / 1000.0)
        val endDate = NSDate.dateWithTimeIntervalSince1970(endMillis / 1000.0)
        val predicate = store.predicateForEventsWithStartDate(startDate, endDate, calendars = null)
        val events = store.eventsMatchingPredicate(predicate)
        return events.mapNotNull { raw ->
            val ev = raw as? EKEvent ?: return@mapNotNull null
            val calIdentifier = ev.calendar?.calendarIdentifier ?: ""
            val calNumericId = stableId(calIdentifier)
            if (allowedCalendarIds.isNotEmpty() && calNumericId !in allowedCalendarIds) {
                return@mapNotNull null
            }
            val startDateVal = ev.startDate ?: return@mapNotNull null
            val endDateVal = ev.endDate ?: return@mapNotNull null
            val startMs = (startDateVal.timeIntervalSince1970 * 1000.0).toLong()
            val endMs = (endDateVal.timeIntervalSince1970 * 1000.0).toLong()
            val meetingUrl =
                KmpIcsParser.extractMeetingUrl(
                    ev.URL?.absoluteString,
                    ev.location,
                    ev.notes,
                )
            Event(
                id = stableId((ev.eventIdentifier ?: ev.title.orEmpty()) + "_$startMs"),
                title = ev.title ?: "Event",
                startTime = startMs,
                endTime = endMs,
                isAllDay = ev.allDay,
                isRecurring = ev.hasRecurrenceRules,
                calendarColor = DEFAULT_IOS_CALENDAR_COLOR,
                meetingUrl = meetingUrl,
                location = ev.location?.takeIf { it.isNotBlank() },
            )
        }
    }

    override suspend fun createNativeEvent(
        calendarId: Long,
        title: String,
        startTimeMillis: Long,
        endTimeMillis: Long,
        isAllDay: Boolean,
        location: String?,
        description: String?,
    ): Boolean {
        if (!hasPermission()) return false
        val identifier = calendarIdMap[calendarId] ?: return false
        val cal = store.calendarWithIdentifier(identifier) ?: return false
        val ev = EKEvent.eventWithEventStore(store)
        ev.calendar = cal
        ev.title = title
        ev.startDate = NSDate.dateWithTimeIntervalSince1970(startTimeMillis / 1000.0)
        ev.endDate = NSDate.dateWithTimeIntervalSince1970(endTimeMillis / 1000.0)
        ev.allDay = isAllDay
        if (!location.isNullOrBlank()) ev.location = location
        if (!description.isNullOrBlank()) ev.notes = description
        return store.saveEvent(ev, span = EKSpan.EKSpanThisEvent, commit = true, error = null)
    }

    private fun stableId(seed: String): Long = abs(seed.hashCode().toLong()).coerceAtLeast(100_000L)

    companion object {
        private const val DEFAULT_IOS_CALENDAR_COLOR = 0xFF4F46E5.toInt()
    }
}
