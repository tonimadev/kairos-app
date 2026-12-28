package digital.tonima.kairos.shared.google

import com.sun.net.httpserver.HttpServer
import digital.tonima.kairos.shared.platform.PlatformGoogleAuthBridge
import digital.tonima.kairos.shared.platform.PlatformUrlOpener
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.Properties
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class JvmGoogleAuthBridge(
    private val urlOpener: PlatformUrlOpener,
) : PlatformGoogleAuthBridge {
    override fun defaultOAuthConfig(): GoogleOAuthConfig {
        val envId = System.getenv("KAIROS_GOOGLE_CLIENT_ID").orEmpty().trim()
        val envSecret = System.getenv("KAIROS_GOOGLE_CLIENT_SECRET").orEmpty().trim()
        if (envId.isNotBlank()) {
            return GoogleOAuthConfig(clientId = envId, clientSecret = envSecret)
        }
        val props = Properties()
        try {
            val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("kairos-oauth.properties")
            stream?.use { props.load(it) }
        } catch (_: IOException) {
            // Resource is optional; user can also provide Client ID in Settings.
        }
        return GoogleOAuthConfig(
            clientId = props.getProperty("google.desktop.client.id").orEmpty().trim(),
            clientSecret = props.getProperty("google.desktop.client.secret").orEmpty().trim(),
        )
    }

    override suspend fun requestAuthorizationCode(
        clientId: String,
        scopes: List<String>,
        codeChallenge: String,
        state: String,
    ): GoogleAuthResult =
        withContext(Dispatchers.IO) {
            var server: HttpServer? = null
            try {
                server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
                val port = server.address.port
                val redirectUri = "http://127.0.0.1:$port/callback"
                val codeFuture = CompletableFuture<GoogleAuthResult>()

                server.createContext("/callback") { exchange ->
                    val params = parseQueryParams(exchange.requestURI.rawQuery.orEmpty())
                    val returnedState = params["state"]
                    val error = params["error"]
                    val code = params["code"]

                    val (statusCode, html, result) =
                        when {
                            error != null ->
                                Triple(
                                    400,
                                    renderHtmlPage("Sign-in canceled", "You can close this tab and return to Kairós."),
                                    if (error == "access_denied") {
                                        GoogleAuthResult.Cancelled
                                    } else {
                                        GoogleAuthResult.Error("Google sign-in failed: $error")
                                    },
                                )
                            returnedState != state ->
                                Triple(
                                    400,
                                    renderHtmlPage("Invalid state", "Security state mismatch. Please try again."),
                                    GoogleAuthResult.Error("OAuth state mismatch."),
                                )
                            code.isNullOrBlank() ->
                                Triple(
                                    400,
                                    renderHtmlPage("Missing code", "Authorization code was not received."),
                                    GoogleAuthResult.Error("Missing authorization code."),
                                )
                            else ->
                                Triple(
                                    200,
                                    renderHtmlPage(
                                        "Connected to Kairós",
                                        "You may close this tab and return to Kairós.",
                                    ),
                                    GoogleAuthResult.Success(code = code, redirectUri = redirectUri),
                                )
                        }

                    val bytes = html.toByteArray(Charsets.UTF_8)
                    exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                    exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                    codeFuture.complete(result)
                }
                server.start()

                val tempOAuth = GoogleOAuthService(HttpClient(CIO))
                val authUrl =
                    tempOAuth.buildAuthorizationUrl(
                        clientId = clientId,
                        redirectUri = redirectUri,
                        scopes = scopes,
                        codeChallenge = codeChallenge,
                        state = state,
                    )
                tempOAuth.let { } // Keep resource lightweight
                val opened = urlOpener.openUrl(authUrl)
                if (!opened) {
                    return@withContext GoogleAuthResult.Error("Could not open system browser.")
                }

                try {
                    codeFuture.get(AUTH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                } catch (_: TimeoutException) {
                    GoogleAuthResult.Error("Google sign-in timed out.")
                }
            } catch (e: IOException) {
                GoogleAuthResult.Error(e.message ?: "Failed to start local OAuth server.")
            } finally {
                server?.stop(0)
            }
        }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        return rawQuery
            .split("&")
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) {
                    null
                } else {
                    val key = URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8)
                    val value = URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8)
                    key to value
                }
            }.toMap()
    }

    private fun renderHtmlPage(
        heading: String,
        message: String,
    ): String =
        """
        <!DOCTYPE html>
        <html>
        <head><meta charset="utf-8"><title>Kairós</title></head>
        <body style="background:#25252D;color:#FFFFFF;font-family:system-ui,sans-serif;
                     display:flex;align-items:center;justify-content:center;height:100vh;margin:0;">
          <div style="background:#323242;padding:32px;border-radius:16px;text-align:center;max-width:420px;">
            <h2 style="color:#DEFA5F;margin-top:0;">$heading</h2>
            <p style="color:#B0B0C0;">$message</p>
          </div>
        </body>
        </html>
        """.trimIndent()

    companion object {
        private const val AUTH_TIMEOUT_SECONDS = 180L
    }
}
