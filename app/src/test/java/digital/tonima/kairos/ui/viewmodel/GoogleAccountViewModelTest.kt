package digital.tonima.kairos.ui.viewmodel

import digital.tonima.core.analytics.Analytics
import digital.tonima.core.data.repository.AndroidGoogleAccount
import digital.tonima.core.data.repository.AndroidGoogleAuthRepository
import digital.tonima.core.data.repository.GoogleAuthUnauthorizedException
import digital.tonima.core.data.usecases.CompleteGoogleSignInUseCase
import digital.tonima.core.data.usecases.GetGoogleAccessTokenUseCase
import digital.tonima.core.data.usecases.ObserveGoogleAccountUseCase
import digital.tonima.core.data.usecases.SignOutGoogleAccountUseCase
import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GoogleAccountViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `first HTTP 401 requests Play Services token clear with retrySignIn true`() =
        runTest(testDispatcher) {
            val repo =
                FakeGoogleAuthRepository(
                    completeResult = Result.failure(GoogleAuthUnauthorizedException("HTTP 401")),
                )
            val viewModel = createViewModel(repo)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

            viewModel.handleIntent(GoogleAccountIntent.CompleteSignIn("stale-token", isRetry = false))
            advanceUntilIdle()

            val latest = viewModel.uiState.value
            assertTrue(latest.isLoading)
            assertNull(latest.errorMessage)
            assertEquals(
                PendingPlayServicesTokenClear(token = "stale-token", retrySignIn = true),
                latest.pendingTokenClear,
            )
            job.cancel()
        }

    @Test
    fun `retry HTTP 401 stops loading and surfaces error without looping`() =
        runTest(testDispatcher) {
            val repo =
                FakeGoogleAuthRepository(
                    completeResult = Result.failure(GoogleAuthUnauthorizedException("HTTP 401")),
                )
            val viewModel = createViewModel(repo)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

            viewModel.handleIntent(GoogleAccountIntent.CompleteSignIn("still-bad", isRetry = true))
            advanceUntilIdle()

            val latest = viewModel.uiState.value
            assertFalse(latest.isLoading)
            assertEquals("HTTP 401", latest.errorMessage)
            assertNull(latest.pendingTokenClear)
            job.cancel()
        }

    @Test
    fun `signOut emits pendingTokenClear without retry when a token existed`() =
        runTest(testDispatcher) {
            val repo = FakeGoogleAuthRepository(currentToken = "active-token")
            val viewModel = createViewModel(repo)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

            viewModel.handleIntent(GoogleAccountIntent.SignOut)
            advanceUntilIdle()

            val latest = viewModel.uiState.value
            assertFalse(latest.isLoading)
            assertEquals(
                PendingPlayServicesTokenClear(token = "active-token", retrySignIn = false),
                latest.pendingTokenClear,
            )
            assertTrue(fakeAnalytics.events.any { it.first == Analytics.EVENT_GOOGLE_SIGN_OUT })
            job.cancel()
        }

    @Test
    fun `startSignIn and completeSignIn log analytics funnel and user property`() =
        runTest(testDispatcher) {
            val repo = FakeGoogleAuthRepository()
            val viewModel = createViewModel(repo)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }

            viewModel.handleIntent(GoogleAccountIntent.StartSignIn)
            viewModel.handleIntent(GoogleAccountIntent.CompleteSignIn("ok-token"))
            advanceUntilIdle()

            assertTrue(fakeAnalytics.events.any { it.first == Analytics.EVENT_GOOGLE_SIGN_IN_STARTED })
            assertTrue(fakeAnalytics.events.any { it.first == Analytics.EVENT_GOOGLE_SIGN_IN_SUCCESS })
            assertEquals("false", fakeAnalytics.userProperties[Analytics.USER_PROP_GOOGLE_CONNECTED])
            job.cancel()
        }

    private val fakeAnalytics = FakeAnalytics()

    private fun createViewModel(repo: AndroidGoogleAuthRepository): GoogleAccountViewModel =
        GoogleAccountViewModel(
            observeGoogleAccountUseCase = ObserveGoogleAccountUseCase(repo),
            completeGoogleSignInUseCase = CompleteGoogleSignInUseCase(repo),
            signOutGoogleAccountUseCase = SignOutGoogleAccountUseCase(repo),
            getGoogleAccessTokenUseCase = GetGoogleAccessTokenUseCase(repo),
            analytics = fakeAnalytics,
        )

    private class FakeAnalytics : Analytics {
        val events = mutableListOf<Pair<String, Map<String, Any?>>>()
        val userProperties = mutableMapOf<String, String?>()

        override fun logEvent(
            name: String,
            params: Map<String, Any?>,
        ) {
            events += name to params
        }

        override fun setUserProperty(
            name: String,
            value: String?,
        ) {
            userProperties[name] = value
        }
    }

    private class FakeGoogleAuthRepository(
        private val completeResult: Result<AndroidGoogleAccount> =
            Result.success(
                AndroidGoogleAccount(isSignedIn = true),
            ),
        private var currentToken: String? = null,
    ) : AndroidGoogleAuthRepository {
        private val _account = MutableStateFlow(AndroidGoogleAccount())
        override val account: StateFlow<AndroidGoogleAccount> = _account

        override fun getCurrentAccessToken(): String? = currentToken

        override suspend fun completeSignIn(
            accessToken: String,
            expiresInSeconds: Long,
        ): Result<AndroidGoogleAccount> = completeResult

        override suspend fun fetchGoogleCalendars(): List<DeviceCalendar> = emptyList()

        override suspend fun fetchGoogleEventsForMonth(
            yearMonthStartMillis: Long,
            yearMonthEndMillis: Long,
            allowedCalendarIds: List<Long>,
        ): List<Event> = emptyList()

        override suspend fun insertGoogleEvent(
            calendarId: Long,
            title: String,
            description: String?,
            location: String?,
            startTime: Long,
            endTime: Long,
            isAllDay: Boolean,
        ): Long? = null

        override suspend fun signOut() {
            currentToken = null
            _account.value = AndroidGoogleAccount()
        }
    }
}
