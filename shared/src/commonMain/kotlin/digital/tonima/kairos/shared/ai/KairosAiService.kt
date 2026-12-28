package digital.tonima.kairos.shared.ai

import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.model.OfflineBriefingGenerator
import digital.tonima.kairos.core.model.OfflineBriefingStrings
import digital.tonima.kairos.shared.model.ChatMessage
import digital.tonima.kairos.shared.model.PendingAiAction
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

sealed class AiReplyResult {
    data class Success(
        val text: String,
        val pendingAction: PendingAiAction? = null,
    ) : AiReplyResult()

    data class Failure(
        val message: String,
    ) : AiReplyResult()
}

@OptIn(ExperimentalTime::class)
class KairosAiService(
    private val httpClient: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val requestTimestamps = mutableListOf<Long>()

    fun generateOfflineBriefing(
        eventsToday: List<Event>,
        strings: OfflineBriefingStrings,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String =
        OfflineBriefingGenerator.build(eventsToday, strings) { epochMs ->
            formatClockTime(epochMs, timeZone)
        }

    suspend fun generateAiBriefing(
        apiKey: String,
        model: String,
        eventsToday: List<Event>,
        languageCode: String,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): AiReplyResult {
        if (apiKey.isBlank()) {
            return AiReplyResult.Failure("Gemini API key is not configured.")
        }
        val agendaSummary = buildAgendaContext(eventsToday, timeZone)
        val langInstruction = if (languageCode == "pt") "Respond in Portuguese." else "Respond in English."
        val prompt =
            "Generate a concise, helpful morning briefing for today's schedule. $langInstruction\n$agendaSummary"
        return callGemini(apiKey = apiKey, model = model, systemPrompt = SYSTEM_BRIEFING_PROMPT, userPrompt = prompt)
    }

    suspend fun sendChatMessage(
        apiKey: String,
        model: String,
        history: List<ChatMessage>,
        userPrompt: String,
        upcomingEvents: List<Event>,
        isGlobalAlarmEnabled: Boolean,
        languageCode: String,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): AiReplyResult {
        if (apiKey.isBlank()) {
            return buildOfflineAssistantReply(userPrompt, upcomingEvents, isGlobalAlarmEnabled, languageCode, timeZone)
        }
        val agendaContext = buildAgendaContext(upcomingEvents.take(25), timeZone)
        val langInstruction = if (languageCode == "pt") "Respond in Portuguese." else "Respond in English."
        val nowIso =
            Instant.fromEpochMilliseconds(Clock.System.now().toEpochMilliseconds())
                .toLocalDateTime(timeZone)
                .toString()
        val systemPrompt =
            """
            You are Kairós AI, an intelligent calendar and alarm assistant. $langInstruction
            Current local date/time: $nowIso
            Global alarms enabled: $isGlobalAlarmEnabled
            Upcoming agenda:
            $agendaContext

            If the user explicitly asks to schedule/create a new calendar event, include a single JSON block at the end:
            ```kairos_action
            {"toolName":"create_event","summary":"...","title":"...","startIso":"YYYY-MM-DDTHH:MM:00","durationMinutes":30,"location":null}
            ```
            If the user explicitly asks to enable or disable all alarms, include:
            ```kairos_action
            {"toolName":"toggle_global_alarms","summary":"...","enabled":true}
            ```
            """.trimIndent()

        val historyText =
            history.takeLast(8).joinToString("\n") { msg ->
                val role = if (msg.isUser) "User" else "Assistant"
                "$role: ${msg.text}"
            }
        val combinedPrompt =
            if (historyText.isBlank()) userPrompt else "$historyText\nUser: $userPrompt"

        val result =
            callGemini(apiKey = apiKey, model = model, systemPrompt = systemPrompt, userPrompt = combinedPrompt)
        return when (result) {
            is AiReplyResult.Success -> parseActionFromResponse(result.text, timeZone)
            is AiReplyResult.Failure -> result
        }
    }

    internal fun parseActionFromResponse(
        rawText: String,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): AiReplyResult.Success {
        val match = ACTION_BLOCK_REGEX.find(rawText)
        if (match == null) {
            return AiReplyResult.Success(text = rawText.trim())
        }
        val cleanText = rawText.replace(match.value, "").trim()
        val actionJson = match.groupValues[1].trim()
        val parsedAction =
            try {
                val payload = json.decodeFromString<GeminiActionPayload>(actionJson)
                when (payload.toolName) {
                    "create_event" -> {
                        val resolvedStart = parseIsoToEpochMillis(payload.startIso, timeZone)
                        val durationMs = (payload.durationMinutes ?: 30).coerceAtLeast(5) * 60_000L
                        val resolvedEnd = resolvedStart?.plus(durationMs)
                        PendingAiAction(
                            toolName = "create_event",
                            summary = payload.summary ?: "Create event: ${payload.title.orEmpty()}",
                            title = payload.title,
                            startTimeMillis = resolvedStart,
                            endTimeMillis = resolvedEnd,
                            location = payload.location,
                        )
                    }
                    "toggle_global_alarms" ->
                        PendingAiAction(
                            toolName = "toggle_global_alarms",
                            summary = payload.summary ?: "Toggle global alarms",
                        )
                    else -> null
                }
            } catch (_: IllegalArgumentException) {
                null
            }
        return AiReplyResult.Success(text = cleanText, pendingAction = parsedAction)
    }

    private fun parseIsoToEpochMillis(
        iso: String?,
        timeZone: TimeZone,
    ): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            LocalDateTime.parse(iso).toInstant(timeZone).toEpochMilliseconds()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun buildOfflineAssistantReply(
        userPrompt: String,
        upcomingEvents: List<Event>,
        isGlobalAlarmEnabled: Boolean,
        languageCode: String,
        timeZone: TimeZone,
    ): AiReplyResult {
        val lower = userPrompt.lowercase()
        val isPt = languageCode == "pt"
        val next = upcomingEvents.firstOrNull()
        val reply =
            when {
                lower.contains("next") || lower.contains("próxim") || lower.contains("proxim") -> {
                    if (next == null) {
                        if (isPt) "Nenhum evento próximo encontrado." else "No upcoming events found."
                    } else {
                        val timeStr = formatClockTime(next.startTime, timeZone)
                        if (isPt) {
                            "Seu próximo evento é **${next.title}** às **$timeStr**."
                        } else {
                            "Your next event is **${next.title}** at **$timeStr**."
                        }
                    }
                }
                lower.contains("alarm") || lower.contains("alarme") -> {
                    val status =
                        if (isGlobalAlarmEnabled) {
                            if (isPt) "ativados" else "enabled"
                        } else {
                            if (isPt) "desativados" else "disabled"
                        }
                    if (isPt) "Os alarmes globais estão **$status**." else "Global alarms are **$status**."
                }
                else -> {
                    val count = upcomingEvents.size
                    if (isPt) {
                        "Você tem **$count** evento(s) próximos. " +
                            "Configure sua **Gemini API Key** em Configurações para habilitar o chat completo com IA."
                    } else {
                        "You have **$count** upcoming event(s). " +
                            "Add your **Gemini API Key** in Settings to unlock full AI chat and scheduling."
                    }
                }
            }
        return AiReplyResult.Success(text = reply)
    }

    private suspend fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
    ): AiReplyResult {
        if (!allowRequest()) {
            return AiReplyResult.Failure("Rate limit reached. Please wait a moment before trying again.")
        }
        return try {
            val sanitizedModel = model.ifBlank { "gemini-2.5-flash" }
            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/$sanitizedModel:generateContent?key=$apiKey"
            val body =
                GeminiGenerateRequest(
                    systemInstruction = GeminiContent(parts = listOf(GeminiPart(text = systemPrompt))),
                    contents = listOf(GeminiContent(role = "user", parts = listOf(GeminiPart(text = userPrompt)))),
                )
            val response =
                httpClient.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            val raw = response.bodyAsText()
            if (!response.isSuccessCompat()) {
                return AiReplyResult.Failure("Gemini API error (${response.status.value})")
            }
            val parsed = json.decodeFromString<GeminiGenerateResponse>(raw)
            val text =
                parsed.candidates
                    .firstOrNull()
                    ?.content
                    ?.parts
                    ?.mapNotNull { it.text }
                    ?.joinToString("")
                    .orEmpty()
            if (text.isBlank()) {
                AiReplyResult.Failure("Empty response from Gemini.")
            } else {
                AiReplyResult.Success(text = text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AiReplyResult.Failure(e.message ?: "Failed to contact Gemini API.")
        }
    }

    private fun io.ktor.client.statement.HttpResponse.isSuccessCompat(): Boolean = status.isSuccess()

    private fun allowRequest(): Boolean {
        val now = Clock.System.now().toEpochMilliseconds()
        requestTimestamps.removeAll { now - it > RATE_WINDOW_MS }
        if (requestTimestamps.size >= MAX_REQUESTS_PER_MINUTE) return false
        requestTimestamps.add(now)
        return true
    }

    private fun buildAgendaContext(
        events: List<Event>,
        timeZone: TimeZone,
    ): String {
        if (events.isEmpty()) return "(No events)"
        return events.joinToString("\n") { ev ->
            val dt = Instant.fromEpochMilliseconds(ev.startTime).toLocalDateTime(timeZone)
            val loc = ev.location?.let { " @ $it" }.orEmpty()
            "- ${dt.date} ${formatClockTime(ev.startTime, timeZone)}: ${ev.title}$loc"
        }
    }

    private fun formatClockTime(
        epochMs: Long,
        timeZone: TimeZone,
    ): String {
        val dt = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(timeZone)
        val hh = dt.hour.toString().padStart(2, '0')
        val mm = dt.minute.toString().padStart(2, '0')
        return "$hh:$mm"
    }

    companion object {
        private const val RATE_WINDOW_MS = 60_000L
        private const val MAX_REQUESTS_PER_MINUTE = 12
        private const val SYSTEM_BRIEFING_PROMPT =
            "You are Kairós AI. Summarize the user's daily calendar in 2-4 crisp sentences."
        private val ACTION_BLOCK_REGEX = Regex("```kairos_action\\s*(\\{[\\s\\S]*?\\})\\s*```")
    }
}

@Serializable
private data class GeminiGenerateRequest(
    val systemInstruction: GeminiContent? = null,
    val contents: List<GeminiContent>,
)

@Serializable
private data class GeminiContent(
    val role: String? = null,
    val parts: List<GeminiPart>,
)

@Serializable
private data class GeminiPart(
    val text: String? = null,
)

@Serializable
private data class GeminiGenerateResponse(
    val candidates: List<GeminiCandidate> = emptyList(),
)

@Serializable
private data class GeminiCandidate(
    val content: GeminiContent? = null,
)

@Serializable
private data class GeminiActionPayload(
    val toolName: String,
    val summary: String? = null,
    val title: String? = null,
    val startIso: String? = null,
    val durationMinutes: Int? = null,
    val location: String? = null,
    val enabled: Boolean? = null,
)
