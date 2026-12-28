package digital.tonima.kairos.shared.ics

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KmpIcsParserTest {
    @Test
    fun `parses unfolded lines, escaped characters, duration and meeting URL`() {
        val ics =
            """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:abc-123
            SUMMARY:Team\, Sync & Review
            DTSTART:20261228T140000Z
            DURATION:PT45M
            LOCATION:https://meet.google.com/abc-defg-hij
            DESCRIPTION:Line 1\nLine 2\; Details
            BEGIN:VALARM
            TRIGGER:-PT10M
            END:VALARM
            END:VEVENT
            END:VCALENDAR
            """.trimIndent()

        val parsed = KmpIcsParser.parseIcsWithMetadata(ics)
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("Team, Sync & Review", item.event.title)
        assertEquals(45 * 60_000L, item.event.endTime - item.event.startTime)
        assertEquals("https://meet.google.com/abc-defg-hij", item.event.meetingUrl)
        assertEquals("Line 1\nLine 2; Details", item.description)
    }

    @Test
    fun `parses all-day event and expands weekly RRULE with BYDAY`() {
        val ics =
            """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:standup-1
            SUMMARY:Daily Standup
            DTSTART:20261201T090000Z
            DTEND:20261201T093000Z
            RRULE:FREQ=WEEKLY;BYDAY=TU,TH;COUNT=4
            END:VEVENT
            BEGIN:VEVENT
            UID:holiday-1
            SUMMARY:Holiday
            DTSTART:20261225
            END:VEVENT
            END:VCALENDAR
            """.trimIndent()

        val parsed = KmpIcsParser.parseIcsWithMetadata(ics)
        assertEquals(2, parsed.size)

        val standup = parsed[0]
        val startWin = KmpIcsParser.parseTime("20261201T000000Z", null).first
        val endWin = KmpIcsParser.parseTime("20261231T235959Z", null).first
        val expanded = KmpIcsParser.expandOccurrences(standup, startWin, endWin, TimeZone.UTC)
        assertEquals(4, expanded.size)
        assertTrue(expanded.all { it.event.isRecurring })

        val holiday = parsed[1]
        assertTrue(holiday.event.isAllDay)
        assertNotNull(holiday.uid)
    }
}
