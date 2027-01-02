package digital.tonima.kairos.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import digital.tonima.core.analytics.Analytics
import digital.tonima.core.data.repository.AndroidGoogleAccount
import digital.tonima.core.data.repository.GoogleAuthUnauthorizedException
import digital.tonima.core.data.usecases.CompleteGoogleSignInUseCase
import digital.tonima.core.data.usecases.GetGoogleAccessTokenUseCase
import digital.tonima.core.data.usecases.ObserveGoogleAccountUseCase
import digital.tonima.core.data.usecases.SignOutGoogleAccountUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PendingPlayServicesTokenClear(
    val token: String,
    val retrySignIn: Boolean,
)

data class GoogleAccountUiState(
    val account: AndroidGoogleAccount = AndroidGoogleAccount(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val pendingTokenClear: PendingPlayServicesTokenClear? = null,
)

sealed interface GoogleAccountIntent {
    data object StartSignIn : GoogleAccountIntent

    data object CancelSignIn : GoogleAccountIntent

    data class CompleteSignIn(
        val accessToken: String,
        val expiresInSeconds: Long = 3600L,
        val isRetry: Boolean = false,
    ) : GoogleAccountIntent

    data class ReportError(val message: String) : GoogleAccountIntent

    data object SignOut : GoogleAccountIntent

    data object TokenClearHandled : GoogleAccountIntent

    data object ClearError : GoogleAccountIntent
}

@HiltViewModel
class GoogleAccountViewModel
    @Inject
    constructor(
        observeGoogleAccountUseCase: ObserveGoogleAccountUseCase,
        private val completeGoogleSignInUseCase: CompleteGoogleSignInUseCase,
        private val signOutGoogleAccountUseCase: SignOutGoogleAccountUseCase,
        private val getGoogleAccessTokenUseCase: GetGoogleAccessTokenUseCase,
        private val analytics: Analytics,
    ) : ViewModel() {
        private val isLoading = MutableStateFlow(false)
        private val errorMessage = MutableStateFlow<String?>(null)
        private val pendingTokenClear = MutableStateFlow<PendingPlayServicesTokenClear?>(null)

        val uiState: StateFlow<GoogleAccountUiState> =
            combine(
                observeGoogleAccountUseCase(),
                isLoading,
                errorMessage,
                pendingTokenClear,
            ) { account, loading, error, tokenClear ->
                analytics.setUserProperty(
                    Analytics.USER_PROP_GOOGLE_CONNECTED,
                    account.isSignedIn.toString(),
                )
                GoogleAccountUiState(
                    account = account,
                    isLoading = loading,
                    errorMessage = error,
                    pendingTokenClear = tokenClear,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = GoogleAccountUiState(),
            )

        fun handleIntent(intent: GoogleAccountIntent) {
            when (intent) {
                GoogleAccountIntent.StartSignIn -> {
                    analytics.logEvent(Analytics.EVENT_GOOGLE_SIGN_IN_STARTED)
                    isLoading.value = true
                    errorMessage.value = null
                }

                GoogleAccountIntent.CancelSignIn -> {
                    analytics.logEvent(Analytics.EVENT_GOOGLE_SIGN_IN_CANCELLED)
                    isLoading.value = false
                }

                is GoogleAccountIntent.CompleteSignIn -> {
                    viewModelScope.launch {
                        isLoading.value = true
                        errorMessage.value = null
                        val result = completeGoogleSignInUseCase(intent.accessToken, intent.expiresInSeconds)
                        result.onSuccess {
                            analytics.logEvent(Analytics.EVENT_GOOGLE_SIGN_IN_SUCCESS)
                            isLoading.value = false
                        }.onFailure { err ->
                            if (err is GoogleAuthUnauthorizedException && !intent.isRetry) {
                                pendingTokenClear.value =
                                    PendingPlayServicesTokenClear(
                                        token = intent.accessToken,
                                        retrySignIn = true,
                                    )
                            } else {
                                val errorType =
                                    if (err is GoogleAuthUnauthorizedException) {
                                        "unauthorized"
                                    } else {
                                        "api_error"
                                    }
                                analytics.logEvent(
                                    Analytics.EVENT_GOOGLE_SIGN_IN_ERROR,
                                    mapOf(Analytics.PARAM_ERROR_TYPE to errorType),
                                )
                                isLoading.value = false
                                errorMessage.value = err.message
                            }
                        }
                    }
                }

                is GoogleAccountIntent.ReportError -> {
                    analytics.logEvent(
                        Analytics.EVENT_GOOGLE_SIGN_IN_ERROR,
                        mapOf(Analytics.PARAM_ERROR_TYPE to "client_error"),
                    )
                    isLoading.value = false
                    errorMessage.value = intent.message
                }

                GoogleAccountIntent.SignOut -> {
                    analytics.logEvent(Analytics.EVENT_GOOGLE_SIGN_OUT)
                    viewModelScope.launch {
                        isLoading.value = true
                        val previousToken = getGoogleAccessTokenUseCase()
                        signOutGoogleAccountUseCase()
                        isLoading.value = false
                        errorMessage.value = null
                        if (!previousToken.isNullOrBlank()) {
                            pendingTokenClear.value =
                                PendingPlayServicesTokenClear(
                                    token = previousToken,
                                    retrySignIn = false,
                                )
                        }
                    }
                }

                GoogleAccountIntent.TokenClearHandled -> {
                    pendingTokenClear.value = null
                }

                GoogleAccountIntent.ClearError -> {
                    errorMessage.value = null
                }
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
