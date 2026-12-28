package digital.tonima.kairos.shared.google

import digital.tonima.kairos.shared.platform.PlatformGoogleAuthBridge

class AndroidStubGoogleAuthBridge : PlatformGoogleAuthBridge {
    override fun defaultOAuthConfig(): GoogleOAuthConfig = GoogleOAuthConfig()

    override suspend fun requestAuthorizationCode(
        clientId: String,
        scopes: List<String>,
        codeChallenge: String,
        state: String,
    ): GoogleAuthResult = GoogleAuthResult.Error("Android uses native Google Sign-In.")
}
