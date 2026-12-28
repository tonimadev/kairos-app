package digital.tonima.kairos.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import digital.tonima.core.data.repository.AndroidGoogleAccount
import digital.tonima.core.data.usecases.CompleteGoogleSignInUseCase
import digital.tonima.core.data.usecases.ObserveGoogleAccountUseCase
import digital.tonima.core.data.usecases.SignOutGoogleAccountUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GoogleAccountUiState(
    val account: AndroidGoogleAccount = AndroidGoogleAccount(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface GoogleAccountIntent {
    data object StartSignIn : GoogleAccountIntent

    data object CancelSignIn : GoogleAccountIntent

    data class CompleteSignIn(
        val accessToken: String,
        val expiresInSeconds: Long = 3600L,
    ) : GoogleAccountIntent

    data class ReportError(val message: String) : GoogleAccountIntent

    data object SignOut : GoogleAccountIntent

    data object ClearError : GoogleAccountIntent
}

@HiltViewModel
class GoogleAccountViewModel
    @Inject
    constructor(
        observeGoogleAccountUseCase: ObserveGoogleAccountUseCase,
        private val completeGoogleSignInUseCase: CompleteGoogleSignInUseCase,
        private val signOutGoogleAccountUseCase: SignOutGoogleAccountUseCase,
    ) : ViewModel() {
        private val isLoading = MutableStateFlow(false)
        private val errorMessage = MutableStateFlow<String?>(null)

        val uiState: StateFlow<GoogleAccountUiState> =
            combine(
                observeGoogleAccountUseCase(),
                isLoading,
                errorMessage,
            ) { account, loading, error ->
                GoogleAccountUiState(
                    account = account,
                    isLoading = loading,
                    errorMessage = error,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = GoogleAccountUiState(),
            )

        fun handleIntent(intent: GoogleAccountIntent) {
            when (intent) {
                GoogleAccountIntent.StartSignIn -> {
                    isLoading.value = true
                    errorMessage.value = null
                }

                GoogleAccountIntent.CancelSignIn -> {
                    isLoading.value = false
                }

                is GoogleAccountIntent.CompleteSignIn -> {
                    viewModelScope.launch {
                        isLoading.value = true
                        errorMessage.value = null
                        val result = completeGoogleSignInUseCase(intent.accessToken, intent.expiresInSeconds)
                        isLoading.value = false
                        result.onFailure { err ->
                            errorMessage.value = err.message
                        }
                    }
                }

                is GoogleAccountIntent.ReportError -> {
                    isLoading.value = false
                    errorMessage.value = intent.message
                }

                GoogleAccountIntent.SignOut -> {
                    viewModelScope.launch {
                        isLoading.value = true
                        signOutGoogleAccountUseCase()
                        isLoading.value = false
                        errorMessage.value = null
                    }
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
