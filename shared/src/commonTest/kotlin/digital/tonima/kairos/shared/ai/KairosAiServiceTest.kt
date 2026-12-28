package digital.tonima.kairos.shared.ai

import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.shared.platform.createPlatformHttpClient
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KairosAiServiceTest {
    @Test
    fun `returns offline Q&A reply when Gemini API key is missing`() =
        runTest {
            val service = KairosAiService(createPlatformHttpClient())
            val event =
                Event(
                    id = 1L,
                    title = "Product Sync",
                    startTime = 1_798_452_000_000L,
                    endTime = 1_798_455_600_000L,
                )

            val result =
                service.sendChatMessage(
                    apiKey = "",
                    model = "gemini-2.5-flash",
                    history = emptyList(),
                    userPrompt = "What is my next event?",
                    upcomingEvents = listOf(event),
                    isGlobalAlarmEnabled = true,
                    languageCode = "en",
                    timeZone = TimeZone.UTC,
                )

            assertTrue(result is AiReplyResult.Success)
            assertTrue(result.text.contains("Product Sync"))
        }

    @Test
    fun `parses kairos_action block from Gemini response`() {
        val service = KairosAiService(createPlatformHttpClient())
        val raw =
            """
            Sure! I can schedule that for you.
            ```kairos_action
            {"toolName":"create_event","summary":"Create Dentist on Dec 28","title":"Dentist","startIso":"2026-12-28T10:00:00","durationMinutes":45,"location":"Downtown"}
            ```
            """.trimIndent()

        val parsed = service.parseActionFromResponse(raw, TimeZone.UTC)
        assertEquals("Sure! I can schedule that for you.", parsed.text)
        val action = assertNotNull(parsed.pendingAction)
        assertEquals("create_event", action.toolName)
        assertEquals("Dentist", action.title)
        assertEquals("Downtown", action.location)
    }
}
