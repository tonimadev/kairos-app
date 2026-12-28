package digital.tonima.kairos.shared.google

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class GoogleOAuthService(
    private val httpClient: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun buildAuthorizationUrl(
        clientId: String,
        redirectUri: String,
        scopes: List<String> = SCOPES,
        codeChallenge: String,
        state: String,
    ): String {
        val builder = URLBuilder(AUTH_ENDPOINT)
        builder.parameters.append("client_id", clientId)
        builder.parameters.append("redirect_uri", redirectUri)
        builder.parameters.append("response_type", "code")
        builder.parameters.append("scope", scopes.joinToString(" "))
        builder.parameters.append("code_challenge", codeChallenge)
        builder.parameters.append("code_challenge_method", "S256")
        builder.parameters.append("state", state)
        builder.parameters.append("access_type", "offline")
        builder.parameters.append("prompt", "consent")
        return builder.buildString()
    }

    suspend fun exchangeCodeForTokens(
        clientId: String,
        clientSecret: String,
        code: String,
        codeVerifier: String,
        redirectUri: String,
    ): Result<GoogleOAuthTokens> =
        try {
            val response =
                httpClient.submitForm(
                    url = TOKEN_ENDPOINT,
                    formParameters =
                        Parameters.build {
                            append("client_id", clientId)
                            if (clientSecret.isNotBlank()) {
                                append("client_secret", clientSecret)
                            }
                            append("code", code)
                            append("code_verifier", codeVerifier)
                            append("redirect_uri", redirectUri)
                            append("grant_type", "authorization_code")
                        },
                )
            parseTokenResponse(response.status.isSuccess(), response.status.value, response.bodyAsText(), null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun refreshAccessToken(
        clientId: String,
        clientSecret: String,
        refreshToken: String,
    ): Result<GoogleOAuthTokens> =
        try {
            val response =
                httpClient.submitForm(
                    url = TOKEN_ENDPOINT,
                    formParameters =
                        Parameters.build {
                            append("client_id", clientId)
                            if (clientSecret.isNotBlank()) {
                                append("client_secret", clientSecret)
                            }
                            append("refresh_token", refreshToken)
                            append("grant_type", "refresh_token")
                        },
                )
            parseTokenResponse(response.status.isSuccess(), response.status.value, response.bodyAsText(), refreshToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun fetchUserProfile(accessToken: String): Result<GoogleAccountProfile> =
        try {
            val response =
                httpClient.get(USERINFO_ENDPOINT) {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                Result.failure(IllegalStateException("UserInfo HTTP ${response.status.value}"))
            } else {
                val dto = json.decodeFromString<GoogleUserInfoDto>(raw)
                Result.success(
                    GoogleAccountProfile(
                        id = dto.sub,
                        email = dto.email,
                        displayName = dto.name ?: dto.email,
                        photoUrl = dto.picture,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun revokeToken(token: String) {
        if (token.isBlank()) return
        try {
            httpClient.submitForm(
                url = REVOKE_ENDPOINT,
                formParameters = Parameters.build { append("token", token) },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best-effort revocation; local session is still cleared.
        }
    }

    private fun parseTokenResponse(
        isSuccess: Boolean,
        statusCode: Int,
        body: String,
        fallbackRefreshToken: String?,
    ): Result<GoogleOAuthTokens> {
        if (!isSuccess) {
            val err =
                try {
                    json.decodeFromString<GoogleOAuthErrorDto>(body).errorDescription
                        ?: json.decodeFromString<GoogleOAuthErrorDto>(body).error
                } catch (_: IllegalArgumentException) {
                    null
                }
            return Result.failure(IllegalStateException(err ?: "OAuth token error ($statusCode)"))
        }
        val dto = json.decodeFromString<GoogleTokenResponseDto>(body)
        val expiresAt = Clock.System.now().toEpochMilliseconds() + dto.expiresIn * 1_000L
        return Result.success(
            GoogleOAuthTokens(
                accessToken = dto.accessToken,
                refreshToken = dto.refreshToken ?: fallbackRefreshToken,
                expiresAtEpochMillis = expiresAt,
                scope = dto.scope.orEmpty(),
            ),
        )
    }

    @Serializable
    private data class GoogleTokenResponseDto(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long = 3600L,
        val scope: String? = null,
    )

    @Serializable
    private data class GoogleOAuthErrorDto(
        val error: String? = null,
        @SerialName("error_description") val errorDescription: String? = null,
    )

    @Serializable
    private data class GoogleUserInfoDto(
        val sub: String = "",
        val email: String = "",
        val name: String? = null,
        val picture: String? = null,
    )

    companion object {
        private const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v3/userinfo"
        private const val REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke"

        val SCOPES =
            listOf(
                "openid",
                "email",
                "profile",
                "https://www.googleapis.com/auth/calendar",
            )
    }
}
