package digital.tonima.kairos.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.shared.model.StoredCalendar
import digital.tonima.kairos.shared.state.KairosAppUiState
import digital.tonima.kairos.shared.state.KairosIntent

@Composable
fun CalendarsScreen(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
) {
    var showAddSubDialog by remember { mutableStateOf(false) }
    var showAddCalendarDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Dimensions.SpacingNormal),
    ) {
        item {
            GoogleCalendarAccountCard(state = state, onIntent = onIntent)
        }

        if (state.capabilities.supportsNativeAppleCalendar) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(Dimensions.RadiusLarge),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(Dimensions.PaddingNormal),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = state.strings.appleCalendarTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text =
                                if (state.hasNativeCalendarPermission) {
                                    state.strings.appleCalendarConnected
                                } else {
                                    state.strings.appleCalendarNeedsPermission
                                },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!state.hasNativeCalendarPermission) {
                                Button(onClick = { onIntent(KairosIntent.RequestAppleCalendarPermission) }) {
                                    Text(state.strings.connectAppleCalendar)
                                }
                            } else {
                                OutlinedButton(onClick = { onIntent(KairosIntent.SyncAll) }) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(state.strings.refreshAppleCalendar)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = state.strings.icsSubscriptionsTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.capabilities.supportsFilePicker) {
                        OutlinedButton(onClick = { onIntent(KairosIntent.ImportIcsFromFile) }) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(state.strings.importIcsFile)
                        }
                    }
                    Button(onClick = { showAddSubDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(state.strings.addSubscription)
                    }
                }
            }
        }

        items(state.preferences.icsSubscriptions, key = { it.id }) { sub ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(Dimensions.RadiusMedium),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(Dimensions.PaddingDefault),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            sub.calendarName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = sub.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!sub.lastError.isNullOrBlank()) {
                            Text(
                                text = sub.lastError.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    IconButton(onClick = { onIntent(KairosIntent.SyncSubscription(sub.id)) }) {
                        Icon(Icons.Default.Refresh, contentDescription = state.strings.syncNow)
                    }
                    IconButton(onClick = { onIntent(KairosIntent.RemoveSubscription(sub.id)) }) {
                        Icon(Icons.Default.Delete, contentDescription = state.strings.deleteEvent)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = state.strings.localCalendarsTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedButton(onClick = { showAddCalendarDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(state.strings.newCalendar)
                }
            }
        }

        items(state.calendars, key = { it.id }) { calendar ->
            val enabled =
                state.preferences.enabledCalendarIds.isEmpty() || calendar.id in state.preferences.enabledCalendarIds
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(Dimensions.RadiusMedium),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(Dimensions.PaddingDefault),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(
                                    Color(if (calendar.color != 0) calendar.color else StoredCalendar.DEFAULT_COLOR),
                                ),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(calendar.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = calendar.accountName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { onIntent(KairosIntent.ToggleCalendarEnabled(calendar.id, it)) },
                    )
                    if (calendar.accountName == "Local" && calendar.id != 1L) {
                        IconButton(onClick = { onIntent(KairosIntent.DeleteLocalCalendar(calendar.id)) }) {
                            Icon(Icons.Default.Delete, contentDescription = state.strings.deleteEvent)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(Dimensions.PaddingLarge)) }
    }

    if (showAddSubDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var alarmsEnabled by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddSubDialog = false },
            title = { Text(state.strings.addSubscription) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(state.strings.titleLabel) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("https:// or webcal://") },
                        singleLine = true,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(state.strings.globalAlarmsOn)
                        Switch(checked = alarmsEnabled, onCheckedChange = { alarmsEnabled = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank() && url.isNotBlank(),
                    onClick = {
                        onIntent(KairosIntent.AddIcsSubscription(name, url, alarmsEnabled))
                        showAddSubDialog = false
                    },
                ) {
                    Text(state.strings.saveLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSubDialog = false }) { Text(state.strings.cancelLabel) }
            },
        )
    }

    if (showAddCalendarDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCalendarDialog = false },
            title = { Text(state.strings.newCalendar) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(state.strings.titleLabel) },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onIntent(KairosIntent.CreateLocalCalendar(name.trim(), StoredCalendar.DEFAULT_COLOR))
                        showAddCalendarDialog = false
                    },
                ) {
                    Text(state.strings.saveLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCalendarDialog = false }) { Text(state.strings.cancelLabel) }
            },
        )
    }
}

@Composable
private fun GoogleCalendarAccountCard(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
) {
    val account = state.googleAccount
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(Dimensions.RadiusLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Dimensions.PaddingNormal),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = state.strings.googleAccountTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            if (account == null) {
                Text(
                    text = state.strings.googleCalendarSignInPrompt,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    enabled = !state.isSigningInGoogle,
                    onClick = { onIntent(KairosIntent.SignInWithGoogle) },
                ) {
                    Text(
                        if (state.isSigningInGoogle) {
                            state.strings.signingInGoogle
                        } else {
                            state.strings.signInWithGoogle
                        },
                    )
                }
            } else {
                Text(
                    text = "${account.displayName} (${account.email})",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = state.strings.googleCalendarConnected,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onIntent(KairosIntent.SyncAll) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(state.strings.syncNow)
                    }
                    OutlinedButton(onClick = { onIntent(KairosIntent.SignOutGoogle) }) {
                        Text(state.strings.signOut)
                    }
                }
            }
        }
    }
}
