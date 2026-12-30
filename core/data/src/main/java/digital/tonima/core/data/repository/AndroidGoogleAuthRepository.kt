package digital.tonima.core.data.repository

import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

class GoogleAuthUnauthorizedException(message: String) : IOException(message)

data class AndroidGoogleAccount(
    val email: String? = null,
    val displayName: String? = null,
    val isSignedIn: Boolean = false,
)

interface AndroidGoogleAuthRepository {
    val account: StateFlow<AndroidGoogleAccount>

    fun getCurrentAccessToken(): String?

    suspend fun completeSignIn(
        accessToken: String,
        expiresInSeconds: Long = 3600L,
    ): Result<AndroidGoogleAccount>

    suspend fun fetchGoogleCalendars(): List<DeviceCalendar>

    suspend fun fetchGoogleEventsForMonth(
        yearMonthStartMillis: Long,
        yearMonthEndMillis: Long,
        allowedCalendarIds: List<Long> = emptyList(),
    ): List<Event>

    suspend fun insertGoogleEvent(
        calendarId: Long,
        title: String,
        description: String?,
        location: String?,
        startTime: Long,
        endTime: Long,
        isAllDay: Boolean,
    ): Long?

    suspend fun signOut()
}
