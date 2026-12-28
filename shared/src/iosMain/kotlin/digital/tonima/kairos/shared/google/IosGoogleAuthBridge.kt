package digital.tonima.kairos.shared.google

import digital.tonima.kairos.shared.platform.PlatformGoogleAuthBridge
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

class IosGoogleAuthBridge : PlatformGoogleAuthBridge {
    private var activeSession: ASWebAuthenticationSession? = null
    private var presentationProvider: IosAuthPresentationContextProvider? = null

    override fun defaultOAuthConfig(): GoogleOAuthConfig {
        val clientId =
            (NSBundle.mainBundle.objectForInfoDictionaryKey("KairosGoogleIosClientId") as? String)
                .orEmpty()
                .trim()
        return GoogleOAuthConfig(clientId = clientId, clientSecret = "")
    }

    override suspend fun requestAuthorizationCode(
        clientId: String,
        scopes: List<String>,
        codeChallenge: String,
        state: String,
    ): GoogleAuthResult =
        suspendCancellableCoroutine { cont ->
            val prefix = clientId.substringBefore(".apps.googleusercontent.com")
            val scheme = "com.googleusercontent.apps.$prefix"
            val redirectUri = "$scheme:/oauth2redirect"
            val oauth = GoogleOAuthService(HttpClient(Darwin))
            val authUrlString =
                oauth.buildAuthorizationUrl(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scopes = scopes,
                    codeChallenge = codeChallenge,
                    state = state,
                )
            val authUrl = NSURL.URLWithString(authUrlString)
            if (authUrl == null) {
                cont.resume(GoogleAuthResult.Error("Invalid authorization URL."))
                return@suspendCancellableCoroutine
            }

            dispatch_async(dispatch_get_main_queue()) {
                val session =
                    ASWebAuthenticationSession(
                        uRL = authUrl,
                        callbackURLScheme = scheme,
                    ) { callbackUrl, error ->
                        activeSession = null
                        presentationProvider = null
                        if (!cont.isActive) return@ASWebAuthenticationSession
                        when {
                            error != null -> cont.resume(GoogleAuthResult.Cancelled)
                            callbackUrl == null -> cont.resume(GoogleAuthResult.Cancelled)
                            else -> cont.resume(parseCallbackUrl(callbackUrl, state, redirectUri))
                        }
                    }
                val provider = IosAuthPresentationContextProvider()
                presentationProvider = provider
                activeSession = session
                session.presentationContextProvider = provider
                session.prefersEphemeralWebBrowserSession = false
                session.start()
            }
        }

    private fun parseCallbackUrl(
        callbackUrl: NSURL,
        expectedState: String,
        redirectUri: String,
    ): GoogleAuthResult {
        val components = NSURLComponents.componentsWithURL(callbackUrl, resolvingAgainstBaseURL = false)
        val queryItems = components?.queryItems.orEmpty().filterIsInstance<NSURLQueryItem>()
        val params = queryItems.associate { it.name to it.value.orEmpty() }
        val error = params["error"]
        val returnedState = params["state"]
        val code = params["code"]

        return when {
            error != null ->
                if (error == "access_denied") {
                    GoogleAuthResult.Cancelled
                } else {
                    GoogleAuthResult.Error("Google sign-in failed: $error")
                }
            returnedState != expectedState -> GoogleAuthResult.Error("OAuth state mismatch.")
            code.isNullOrBlank() -> GoogleAuthResult.Error("Missing authorization code.")
            else -> GoogleAuthResult.Success(code = code, redirectUri = redirectUri)
        }
    }
}

private class IosAuthPresentationContextProvider :
    NSObject(),
    ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(
        session: ASWebAuthenticationSession,
    ): ASPresentationAnchor {
        val scenes = UIApplication.sharedApplication.connectedScenes
        for (scene in scenes) {
            val windowScene = scene as? UIWindowScene ?: continue
            for (win in windowScene.windows) {
                val uiWindow = win as? UIWindow ?: continue
                if (uiWindow.isKeyWindow()) return uiWindow
            }
        }
        return UIWindow()
    }
}
