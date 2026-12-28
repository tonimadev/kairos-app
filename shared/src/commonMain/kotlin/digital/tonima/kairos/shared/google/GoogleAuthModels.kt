package digital.tonima.kairos.shared.google

import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import kotlinx.serialization.Serializable

@Serializable
data class GoogleAccountProfile(
    val id: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
)

@Serializable
data class GoogleOAuthTokens(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtEpochMillis: Long,
    val scope: String = "",
)

@Serializable
data class GoogleAuthState(
    val profile: GoogleAccountProfile? = null,
    val tokens: GoogleOAuthTokens? = null,
) {
    val isSignedIn: Boolean
        get() = profile != null && tokens != null
}

data class GoogleOAuthConfig(
    val clientId: String = "",
    val clientSecret: String = "",
    val redirectUri: String = "",
)

sealed class GoogleAuthResult {
    data class Success(
        val code: String,
        val redirectUri: String,
    ) : GoogleAuthResult()

    data object Cancelled : GoogleAuthResult()

    data class Error(
        val message: String,
    ) : GoogleAuthResult()
}

data class GoogleCalendarRecord(
    val googleCalendarId: String,
    val deviceCalendar: DeviceCalendar,
)

data class GoogleEventRecord(
    val googleEventId: String,
    val googleCalendarId: String,
    val calendarNumericId: Long,
    val event: Event,
)
