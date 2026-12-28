package digital.tonima.kairos.shared.platform

import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.shared.ics.KmpIcsParser
import digital.tonima.kairos.shared.model.PlatformCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class DesktopCalendarBridge : PlatformCalendarBridge {
    private val json = Json { ignoreUnknownKeys = true }
    private val os = DesktopOs.current()
    private val calendarIdMap = mutableMapOf<Long, String>()

    override fun capabilities(): PlatformCapabilities {
        val osLabel =
            when (os) {
                DesktopOs.MACOS -> "macOS"
                DesktopOs.WINDOWS -> "Windows"
                DesktopOs.LINUX -> "Linux"
            }
        return PlatformCapabilities(
            platformName = osLabel,
            supportsNativeAppleCalendar = os == DesktopOs.MACOS,
            supportsSystemTray = true,
            supportsFilePicker = true,
            supportsNativeAlarmWindow = true,
        )
    }

    override suspend fun hasPermission(): Boolean {
        if (os != DesktopOs.MACOS) return false
        val out = runJxa(JXA_CHECK_AUTH) ?: return false
        return out.trim() == "authorized"
    }

    override suspend fun requestPermission(): Boolean {
        if (os != DesktopOs.MACOS) return false
        val out = runJxa(JXA_REQUEST_AUTH) ?: return false
        return out.trim() == "authorized"
    }

    override suspend fun fetchNativeCalendars(): List<DeviceCalendar> {
        if (os != DesktopOs.MACOS) return emptyList()
        val raw = runJxa(JXA_LIST_CALENDARS) ?: return emptyList()
        val parsed =
            try {
                json.decodeFromString<List<AppleCalendarDto>>(raw)
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
        return parsed.map { dto ->
            val numericId = stableId(dto.id)
            calendarIdMap[numericId] = dto.id
            DeviceCalendar(
                id = numericId,
                displayName = dto.title,
                accountName = dto.accountName.ifBlank { "Apple Calendar" },
                color = parseHexColor(dto.colorHex),
                isWritable = dto.writable,
            )
        }
    }

    override suspend fun fetchNativeEvents(
        startMillis: Long,
        endMillis: Long,
        allowedCalendarIds: Set<Long>,
    ): List<Event> {
        if (os != DesktopOs.MACOS) return emptyList()
        val script =
            JXA_LIST_EVENTS
                .replace("__START_SEC__", (startMillis / 1000.0).toString())
                .replace("__END_SEC__", (endMillis / 1000.0).toString())
        val raw = runJxa(script) ?: return emptyList()
        val parsed =
            try {
                json.decodeFromString<List<AppleEventDto>>(raw)
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
        return parsed.mapNotNull { dto ->
            val calId = stableId(dto.calendarId)
            if (allowedCalendarIds.isNotEmpty() && calId !in allowedCalendarIds) {
                return@mapNotNull null
            }
            val meetingUrl = KmpIcsParser.extractMeetingUrl(dto.url, dto.location, dto.notes)
            Event(
                id = stableId(dto.id + "_" + dto.startMillis),
                title = dto.title.ifBlank { "Event" },
                startTime = dto.startMillis,
                endTime = dto.endMillis,
                isAllDay = dto.allDay,
                isRecurring = dto.recurring,
                calendarColor = parseHexColor(dto.colorHex),
                meetingUrl = meetingUrl,
                location = dto.location?.takeIf { it.isNotBlank() },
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
        if (os != DesktopOs.MACOS) return false
        val identifier = calendarIdMap[calendarId] ?: return false
        val script =
            JXA_CREATE_EVENT
                .replace("__CAL_ID__", escapeJs(identifier))
                .replace("__TITLE__", escapeJs(title))
                .replace("__START_SEC__", (startTimeMillis / 1000.0).toString())
                .replace("__END_SEC__", (endTimeMillis / 1000.0).toString())
                .replace("__ALL_DAY__", isAllDay.toString())
                .replace("__LOCATION__", escapeJs(location.orEmpty()))
                .replace("__NOTES__", escapeJs(description.orEmpty()))
        val out = runJxa(script) ?: return false
        return out.trim() == "ok"
    }

    private suspend fun runJxa(script: String): String? =
        withContext(Dispatchers.IO) {
            try {
                val process =
                    ProcessBuilder("osascript", "-l", "JavaScript", "-e", script)
                        .redirectErrorStream(false)
                        .start()
                val completed = process.waitFor(JXA_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (!completed) {
                    process.destroyForcibly()
                    return@withContext null
                }
                if (process.exitValue() != 0) return@withContext null
                process.inputStream.bufferedReader(Charsets.UTF_8).readText()
            } catch (_: IOException) {
                null
            } catch (_: InterruptedException) {
                null
            }
        }

    private fun stableId(seed: String): Long = abs(seed.hashCode().toLong()).coerceAtLeast(100_000L)

    private fun parseHexColor(hex: String?): Int {
        val cleaned = hex?.removePrefix("#")?.trim().orEmpty()
        if (cleaned.length != 6) return DEFAULT_APPLE_COLOR
        val rgb = cleaned.toIntOrNull(16) ?: return DEFAULT_APPLE_COLOR
        return (0xFF shl 24) or rgb
    }

    private fun escapeJs(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "")

    @Serializable
    private data class AppleCalendarDto(
        val id: String,
        val title: String,
        val accountName: String = "",
        val colorHex: String = "#4F46E5",
        val writable: Boolean = true,
    )

    @Serializable
    private data class AppleEventDto(
        val id: String,
        val calendarId: String,
        val title: String,
        val startMillis: Long,
        val endMillis: Long,
        val allDay: Boolean = false,
        val recurring: Boolean = false,
        val colorHex: String = "#4F46E5",
        val location: String? = null,
        val notes: String? = null,
        val url: String? = null,
    )

    companion object {
        private const val JXA_TIMEOUT_SECONDS = 12L
        private const val DEFAULT_APPLE_COLOR = 0xFF4F46E5.toInt()

        private val JXA_CHECK_AUTH =
            """
            ObjC.import('EventKit');
            var st = $.EKEventStore.authorizationStatusForEntityType($.EKEntityTypeEvent);
            (st === 3 || st === 4) ? 'authorized' : 'denied';
            """.trimIndent()

        private val JXA_REQUEST_AUTH =
            """
            ObjC.import('EventKit');
            ObjC.import('Foundation');
            var store = $.EKEventStore.alloc.init;
            var done = false;
            var grantedResult = false;
            if (typeof store.requestFullAccessToEventsWithCompletion === 'function') {
              store.requestFullAccessToEventsWithCompletion(function(granted, err) {
                grantedResult = granted;
                done = true;
              });
            } else {
              store.requestAccessToEntityTypeCompletion($.EKEntityTypeEvent, function(granted, err) {
                grantedResult = granted;
                done = true;
              });
            }
            var limit = $.NSDate.dateWithTimeIntervalSinceNow(10);
            while (!done && $.NSDate.date.compare(limit) < 0) {
              $.NSRunLoop.currentRunLoop.runUntilDate($.NSDate.dateWithTimeIntervalSinceNow(0.05));
            }
            grantedResult ? 'authorized' : 'denied';
            """.trimIndent()

        private val JXA_LIST_CALENDARS =
            """
            ObjC.import('EventKit');
            var store = $.EKEventStore.alloc.init;
            var cals = store.calendarsForEntityType($.EKEntityTypeEvent);
            var out = [];
            for (var i = 0; i < cals.count; i++) {
              var c = cals.objectAtIndex(i);
              out.push({
                id: ObjC.unwrap(c.calendarIdentifier),
                title: ObjC.unwrap(c.title),
                accountName: c.source ? ObjC.unwrap(c.source.title) : 'Apple',
                colorHex: '#4F46E5',
                writable: !!c.allowsContentModifications
              });
            }
            JSON.stringify(out);
            """.trimIndent()

        private val JXA_LIST_EVENTS =
            """
            ObjC.import('EventKit');
            ObjC.import('Foundation');
            var store = $.EKEventStore.alloc.init;
            var startDate = $.NSDate.dateWithTimeIntervalSince1970(__START_SEC__);
            var endDate = $.NSDate.dateWithTimeIntervalSince1970(__END_SEC__);
            var pred = store.predicateForEventsWithStartDateEndDateCalendars(startDate, endDate, null);
            var evs = store.eventsMatchingPredicate(pred);
            var out = [];
            if (evs) {
              for (var i = 0; i < evs.count; i++) {
                var e = evs.objectAtIndex(i);
                out.push({
                  id: ObjC.unwrap(e.eventIdentifier),
                  calendarId: ObjC.unwrap(e.calendar.calendarIdentifier),
                  title: e.title ? ObjC.unwrap(e.title) : 'Event',
                  startMillis: Math.round(e.startDate.timeIntervalSince1970 * 1000),
                  endMillis: Math.round(e.endDate.timeIntervalSince1970 * 1000),
                  allDay: !!e.allDay,
                  recurring: !!e.hasRecurrenceRules,
                  colorHex: '#4F46E5',
                  location: e.location ? ObjC.unwrap(e.location) : null,
                  notes: e.notes ? ObjC.unwrap(e.notes) : null,
                  url: e.URL ? ObjC.unwrap(e.URL.absoluteString) : null
                });
              }
            }
            JSON.stringify(out);
            """.trimIndent()

        private val JXA_CREATE_EVENT =
            """
            ObjC.import('EventKit');
            ObjC.import('Foundation');
            var store = $.EKEventStore.alloc.init;
            var cal = store.calendarWithIdentifier("__CAL_ID__");
            if (!cal) { 'missing_calendar'; } else {
              var ev = $.EKEvent.eventWithEventStore(store);
              ev.calendar = cal;
              ev.title = "__TITLE__";
              ev.startDate = $.NSDate.dateWithTimeIntervalSince1970(__START_SEC__);
              ev.endDate = $.NSDate.dateWithTimeIntervalSince1970(__END_SEC__);
              ev.allDay = __ALL_DAY__;
              var loc = "__LOCATION__";
              if (loc.length > 0) ev.location = loc;
              var notes = "__NOTES__";
              if (notes.length > 0) ev.notes = notes;
              var err = Ref();
              var ok = store.saveEventSpanCommitError(ev, $.EKSpanThisEvent, true, err);
              ok ? 'ok' : 'failed';
            }
            """.trimIndent()
    }
}
