package digital.tonima.kairos.ui.components

import android.app.Activity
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import digital.tonima.kairos.core.R
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.ui.viewmodel.GoogleAccountUiState
import logcat.LogPriority
import logcat.logcat

private val GOOGLE_CALENDAR_SCOPES =
    listOf(
        Scope("https://www.googleapis.com/auth/calendar"),
        Scope("https://www.googleapis.com/auth/userinfo.email"),
        Scope("https://www.googleapis.com/auth/userinfo.profile"),
    )

@Composable
fun rememberGoogleSignInLauncher(
    onTokenReceived: (String) -> Unit,
    onFailure: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val failedLabel = stringResource(R.string.google_sign_in_failed)

    val launcher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                try {
                    val authResult =
                        Identity.getAuthorizationClient(
                            context,
                        ).getAuthorizationResultFromIntent(result.data)
                    val token = authResult.accessToken
                    if (!token.isNullOrBlank()) {
                        onTokenReceived(token)
                    } else {
                        onFailure(failedLabel)
                    }
                } catch (e: ApiException) {
                    logcat("GoogleSignIn", LogPriority.WARN) {
                        "Google authorization result failed: ${e.statusCode} ${e.message}"
                    }
                    onFailure(e.localizedMessage ?: failedLabel)
                }
            }
        }

    return {
        val request =
            AuthorizationRequest.Builder()
                .setRequestedScopes(GOOGLE_CALENDAR_SCOPES)
                .build()

        Identity.getAuthorizationClient(context)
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

                    !token.isNullOrBlank() -> onTokenReceived(token)
                    else -> onFailure(failedLabel)
                }
            }
            .addOnFailureListener { e ->
                logcat("GoogleSignIn", LogPriority.WARN) { "Google authorize failed: ${e.message}" }
                onFailure(e.localizedMessage ?: failedLabel)
            }
    }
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
