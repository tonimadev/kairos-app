package digital.tonima.core.data.usecases

import digital.tonima.core.data.repository.AndroidGoogleAccount
import digital.tonima.core.data.repository.AndroidGoogleAuthRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ObserveGoogleAccountUseCase
    @Inject
    constructor(
        private val repository: AndroidGoogleAuthRepository,
    ) {
        operator fun invoke(): StateFlow<AndroidGoogleAccount> = repository.account
    }

@Singleton
class CompleteGoogleSignInUseCase
    @Inject
    constructor(
        private val repository: AndroidGoogleAuthRepository,
    ) {
        suspend operator fun invoke(
            accessToken: String,
            expiresInSeconds: Long = 3600L,
        ): Result<AndroidGoogleAccount> = repository.completeSignIn(accessToken, expiresInSeconds)
    }

@Singleton
class SignOutGoogleAccountUseCase
    @Inject
    constructor(
        private val repository: AndroidGoogleAuthRepository,
    ) {
        suspend operator fun invoke() {
            repository.signOut()
        }
    }

@Singleton
class GetGoogleAccessTokenUseCase
    @Inject
    constructor(
        private val repository: AndroidGoogleAuthRepository,
    ) {
        operator fun invoke(): String? = repository.getCurrentAccessToken()
    }
