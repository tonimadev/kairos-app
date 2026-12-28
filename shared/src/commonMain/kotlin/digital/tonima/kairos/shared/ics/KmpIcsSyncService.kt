package digital.tonima.kairos.shared.ics

import digital.tonima.kairos.core.model.IcsSubscription
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

data class IcsSyncOutcome(
    val updatedSubscription: IcsSubscription,
    val parsedEvents: List<KmpIcsParsedEvent>,
    val wasNotModified: Boolean = false,
)

@OptIn(ExperimentalTime::class)
class KmpIcsSyncService(
    private val httpClient: HttpClient,
) {
    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("webcal://", ignoreCase = true)) {
            "https://" + trimmed.substring("webcal://".length)
        } else {
            trimmed
        }
    }

    suspend fun fetchSubscription(subscription: IcsSubscription): Result<IcsSyncOutcome> {
        return try {
            val normalizedUrl = normalizeUrl(subscription.url)
            require(
                normalizedUrl.startsWith("http://", ignoreCase = true) ||
                    normalizedUrl.startsWith("https://", ignoreCase = true),
            ) {
                "Unsupported URL scheme: $normalizedUrl"
            }

            val response =
                httpClient.get(normalizedUrl) {
                    subscription.lastEtag?.let { header(HttpHeaders.IfNoneMatch, it) }
                }
            val now = Clock.System.now().toEpochMilliseconds()

            if (response.status == HttpStatusCode.NotModified) {
                return Result.success(
                    IcsSyncOutcome(
                        updatedSubscription =
                            subscription.copy(
                                url = normalizedUrl,
                                lastSyncedAt = now,
                                lastError = null,
                            ),
                        parsedEvents = emptyList(),
                        wasNotModified = true,
                    ),
                )
            }

            if (!response.status.isSuccess()) {
                return Result.failure(IllegalStateException("HTTP ${response.status.value}"))
            }

            val bytes = response.bodyAsBytes()
            require(bytes.size <= MAX_ICS_BYTES) { "ICS feed exceeds 5 MB limit" }
            val content = bytes.decodeToString()
            val parsedEvents = KmpIcsParser.parseIcsWithMetadata(content)
            check(parsedEvents.isNotEmpty()) { "No events found in ICS feed" }

            val newEtag = response.headers[HttpHeaders.ETag] ?: subscription.lastEtag
            Result.success(
                IcsSyncOutcome(
                    updatedSubscription =
                        subscription.copy(
                            url = normalizedUrl,
                            lastSyncedAt = now,
                            lastEtag = newEtag,
                            lastError = null,
                        ),
                    parsedEvents = parsedEvents,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val MAX_ICS_BYTES = 5 * 1024 * 1024
    }
}
