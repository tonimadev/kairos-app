package digital.tonima.kairos.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.IntentSender
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import digital.tonima.kairos.core.R
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.ui.viewmodel.GoogleAccountUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import logcat.logcat
import java.io.IOException

private val GOOGLE_CALENDAR_SCOPES =
    listOf(
        Scope("https://www.googleapis.com/auth/calendar"),
        Scope("https://www.googleapis.com/auth/userinfo.email"),
        Scope("https://www.googleapis.com/auth/userinfo.profile"),
    )

@Composable
fun rememberGoogleSignInLauncher(
    onTokenReceived: (String, Boolean) -> Unit,
    onFailure: (String) -> Unit,
    onStart: () -> Unit = {},
    onCancelled: () -> Unit = {},
): (Boolean) -> Unit {
    val context = LocalContext.current
    val activity = context.findActivity()
    val authClient =
        activity?.let { Identity.getAuthorizationClient(it) } ?: Identity.getAuthorizationClient(context)
    val failedLabel = stringResource(R.string.google_sign_in_failed)
    var currentIsRetry by remember { mutableStateOf(false) }

    val launcher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            val data = result.data
            if (data != null) {
                try {
                    val authResult = authClient.getAuthorizationResultFromIntent(data)
                    val token = authResult.accessToken
                    if (result.resultCode == Activity.RESULT_OK && !token.isNullOrBlank()) {
                        onTokenReceived(token, currentIsRetry)
                    } else if (result.resultCode == Activity.RESULT_CANCELED) {
                        logcat("GoogleSignIn", LogPriority.INFO) { "Google sign-in cancelled by user." }
                        onCancelled()
                    } else {
                        logcat("GoogleSignIn", LogPriority.WARN) {
                            "Google sign-in returned code=${result.resultCode} without token."
                        }
                        onFailure(failedLabel)
                    }
                } catch (e: ApiException) {
                    logcat("GoogleSignIn", LogPriority.WARN) {
                        "Google authorization result failed: ${e.statusCode} ${e.message}"
                    }
                    if (e.statusCode == CommonStatusCodes.CANCELED) {
                        onCancelled()
                    } else {
                        onFailure("${e.statusCode}: ${e.localizedMessage ?: failedLabel}")
                    }
                }
            } else {
                logcat("GoogleSignIn", LogPriority.WARN) {
                    "Google sign-in activity finished with resultCode=${result.resultCode} and null data."
                }
                if (result.resultCode == Activity.RESULT_CANCELED) {
                    onCancelled()
                } else {
                    onFailure(failedLabel)
                }
            }
        }

    return { isRetry ->
        currentIsRetry = isRetry
        onStart()
        val request =
            AuthorizationRequest.Builder()
                .setRequestedScopes(GOOGLE_CALENDAR_SCOPES)
                .build()

        authClient
            .authorize(request)
            .addOnSuccessListener { authResult ->
                val pendingIntent = authResult.pendingIntent
                val token = authResult.accessToken
                when {
                    authResult.hasResolution() && pendingIntent != null -> {
                        try {
                            launcher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                        } catch (e: IntentSender.SendIntentException) {
                            logcat("GoogleSignIn", LogPriority.WARN) {
                                "Failed to launch Google auth resolution: ${e.message}"
                            }
                            onFailure(e.localizedMessage ?: failedLabel)
                        }
                    }

                    !token.isNullOrBlank() -> onTokenReceived(token, currentIsRetry)
                    else -> {
                        logcat("GoogleSignIn", LogPriority.WARN) {
                            "Google authorize returned neither pendingIntent nor accessToken."
                        }
                        onFailure(failedLabel)
                    }
                }
            }
            .addOnCanceledListener {
                logcat("GoogleSignIn", LogPriority.INFO) { "Google authorize task cancelled." }
                onCancelled()
            }
            .addOnFailureListener { e ->
                val code = (e as? ApiException)?.statusCode
                logcat("GoogleSignIn", LogPriority.WARN) {
                    "Google authorize failed (code=$code): ${e.message}"
                }
                val message =
                    if (code != null) {
                        "$code: ${e.localizedMessage ?: failedLabel}"
                    } else {
                        e.localizedMessage ?: failedLabel
                    }
                onFailure(message)
            }
    }
}

suspend fun clearPlayServicesToken(
    context: Context,
    accessToken: String,
) {
    withContext(Dispatchers.IO) {
        try {
            GoogleAuthUtil.clearToken(context, accessToken)
        } catch (e: GoogleAuthException) {
            logcat("GoogleSignIn", LogPriority.WARN) {
                "Failed to clear Play Services Google token: ${e.message}"
            }
        } catch (e: IOException) {
            logcat("GoogleSignIn", LogPriority.WARN) {
                "IO error clearing Play Services Google token: ${e.message}"
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

@Composable
fun GoogleAccountCard(
    uiState: GoogleAccountUiState,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(Dimensions.PaddingNormal),
            verticalArrangement = Arrangement.spacedBy(Dimensions.SpacingSmall),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimensions.SpacingSmall),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = stringResource(R.string.google_account_title),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(Dimensions.IconSizeSmall),
                )
                Text(
                    text = stringResource(R.string.google_account_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (uiState.account.isSignedIn) {
                val accountLabel =
                    uiState.account.email
                        ?: uiState.account.displayName
                        ?: stringResource(R.string.google_account_connected)
                Text(
                    text = stringResource(R.string.google_account_connected) + ": " + accountLabel,
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(
                    onClick = onSignOutClick,
                    enabled = !uiState.isLoading,
                ) {
                    Text(stringResource(R.string.google_sign_out))
                }
            } else {
                Text(
                    text = stringResource(R.string.google_sign_in_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onSignInClick,
                    enabled = !uiState.isLoading,
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.google_sign_in))
                    }
                }
            }

            if (!uiState.errorMessage.isNullOrBlank()) {
                Text(
                    text = uiState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
