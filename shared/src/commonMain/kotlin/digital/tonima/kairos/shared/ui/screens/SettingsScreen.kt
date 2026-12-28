package digital.tonima.kairos.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import digital.tonima.kairos.core.model.AlarmChallengeType
import digital.tonima.kairos.core.model.AlarmOffset
import digital.tonima.kairos.core.model.AlarmRule
import digital.tonima.kairos.core.model.AlarmRuleAction
import digital.tonima.kairos.core.model.ChallengeDifficulty
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.shared.state.KairosAppUiState
import digital.tonima.kairos.shared.state.KairosIntent
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalLayoutApi::class, ExperimentalTime::class)
@Composable
fun SettingsScreen(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
) {
    val prefs = state.preferences
    var showAddRuleDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Dimensions.SpacingNormal),
    ) {
        item {
            Text(
                text = state.strings.settingsTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        item {
            SettingsCard(title = state.strings.alarmTimingSection) {
                Text(state.strings.leadTimeMinutes, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlarmOffset.entries.forEach { offset ->
                        FilterChip(
                            selected = prefs.alarmOffsetMinutes == offset.minutes,
                            onClick = {
                                onIntent(
                                    KairosIntent.UpdatePreferences { it.copy(alarmOffsetMinutes = offset.minutes) },
                                )
                            },
                            label = { Text("${offset.minutes}m") },
                        )
                    }
                }

                Text(state.strings.cascadeOffsets, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0L, 5L, 15L, 30L, 60L).forEach { minute ->
                        val selected = minute in prefs.cascadeOffsetsMinutes
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next =
                                    if (selected) {
                                        prefs.cascadeOffsetsMinutes - minute
                                    } else {
                                        (prefs.cascadeOffsetsMinutes + minute).sorted()
                                    }
                                onIntent(KairosIntent.UpdatePreferences { it.copy(cascadeOffsetsMinutes = next) })
                            },
                            label = { Text("${minute}m") },
                        )
                    }
                }

                SettingsSwitchRow(
                    label = state.strings.allDayAlarms,
                    checked = prefs.allDayAlarmsEnabled,
                    onCheckedChange = { v ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(allDayAlarmsEnabled = v) })
                    },
                )
                SettingsSwitchRow(
                    label = state.strings.skipWeekends,
                    checked = prefs.skipWeekendsEnabled,
                    onCheckedChange = { v ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(skipWeekendsEnabled = v) })
                    },
                )
                SettingsSwitchRow(
                    label = state.strings.escalatingVolume,
                    checked = prefs.isEscalatingVolumeEnabled,
                    onCheckedChange = { v ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(isEscalatingVolumeEnabled = v) })
                    },
                )
                SettingsSwitchRow(
                    label = state.strings.liveCountdown,
                    checked = prefs.isLiveCountdownEnabled,
                    onCheckedChange = { v ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(isLiveCountdownEnabled = v) })
                    },
                )
            }
        }

        item {
            SettingsCard(title = state.strings.vacationPauseSection) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onIntent(KairosIntent.PauseAlarmsUntil(86_400_000L)) }) {
                        Text(state.strings.pauseOneDay)
                    }
                    OutlinedButton(onClick = { onIntent(KairosIntent.PauseAlarmsUntil(3 * 86_400_000L)) }) {
                        Text(state.strings.pauseThreeDays)
                    }
                    OutlinedButton(onClick = { onIntent(KairosIntent.PauseAlarmsUntil(7 * 86_400_000L)) }) {
                        Text(state.strings.pauseOneWeek)
                    }
                    if (prefs.pauseUntilEpochMillis != null) {
                        Button(onClick = { onIntent(KairosIntent.PauseAlarmsUntil(null)) }) {
                            Text(state.strings.clearPause)
                        }
                    }
                }
            }
        }

        item {
            SettingsCard(title = state.strings.alarmRulesSection) {
                prefs.alarmRules.forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${rule.action.name} (${rule.titleContains ?: rule.locationContains.orEmpty()})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onIntent(KairosIntent.ToggleAlarmRule(rule.id, it)) },
                        )
                        IconButton(onClick = { onIntent(KairosIntent.DeleteAlarmRule(rule.id)) }) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                        }
                    }
                }
                OutlinedButton(onClick = { showAddRuleDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(state.strings.addRule)
                }
            }
        }

        item {
            SettingsCard(title = state.strings.antiSnoozeSection) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AlarmChallengeType.NONE, AlarmChallengeType.MATH).forEach { type ->
                        FilterChip(
                            selected = prefs.alarmChallengeType == type,
                            onClick = { onIntent(KairosIntent.SetChallenge(type, prefs.challengeDifficulty)) },
                            label = { Text(type.name) },
                        )
                    }
                }
                if (prefs.alarmChallengeType == AlarmChallengeType.MATH) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChallengeDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = prefs.challengeDifficulty == diff,
                                onClick = { onIntent(KairosIntent.SetChallenge(prefs.alarmChallengeType, diff)) },
                                label = { Text(diff.name) },
                            )
                        }
                    }
                }
                Button(onClick = { onIntent(KairosIntent.TriggerTestAlarm) }) {
                    Text(state.strings.testAlarmNow)
                }
            }
        }

        item {
            SettingsCard(title = state.strings.googleAccountTitle) {
                val account = state.googleAccount
                if (account == null) {
                    Text(state.strings.googleCalendarSignInPrompt, style = MaterialTheme.typography.bodySmall)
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
                    OutlinedButton(onClick = { onIntent(KairosIntent.SignOutGoogle) }) {
                        Text(state.strings.signOut)
                    }
                }
                OutlinedTextField(
                    value = prefs.googleDesktopClientId,
                    onValueChange = { id ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(googleDesktopClientId = id) })
                    },
                    label = { Text(state.strings.googleClientIdLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = prefs.googleDesktopClientSecret,
                    onValueChange = { secret ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(googleDesktopClientSecret = secret) })
                    },
                    label = { Text(state.strings.googleClientSecretLabel) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            SettingsCard(title = state.strings.aiConfigSection) {
                OutlinedTextField(
                    value = prefs.geminiApiKey,
                    onValueChange = { key ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(geminiApiKey = key) })
                    },
                    label = { Text(state.strings.geminiApiKeyLabel) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = prefs.geminiModel,
                    onValueChange = { model ->
                        onIntent(KairosIntent.UpdatePreferences { it.copy(geminiModel = model) })
                    },
                    label = { Text(state.strings.geminiModelLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            SettingsCard(title = state.strings.languageSection) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "System", "en" to "English", "pt" to "Português").forEach { (code, label) ->
                        FilterChip(
                            selected = prefs.languageCode == code,
                            onClick = {
                                onIntent(KairosIntent.UpdatePreferences { it.copy(languageCode = code) })
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        item {
            SettingsCard(title = state.strings.backupSection) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onIntent(KairosIntent.ExportBackup) }) {
                        Text(state.strings.exportBackup)
                    }
                    OutlinedButton(onClick = { onIntent(KairosIntent.ImportBackup) }) {
                        Text(state.strings.importBackup)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(Dimensions.PaddingLarge)) }
    }

    if (showAddRuleDialog) {
        var name by remember { mutableStateOf("") }
        var keyword by remember { mutableStateOf("") }
        var selectedAction by remember { mutableStateOf(AlarmRuleAction.SKIP_ALARM) }
        AlertDialog(
            onDismissRequest = { showAddRuleDialog = false },
            title = { Text(state.strings.addRule) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(state.strings.titleLabel) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = { Text("Title keywords (comma separated)") },
                        singleLine = true,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AlarmRuleAction.entries.forEach { act ->
                            FilterChip(
                                selected = selectedAction == act,
                                onClick = { selectedAction = act },
                                label = { Text(act.name) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank() && keyword.isNotBlank(),
                    onClick = {
                        val now = Clock.System.now().toEpochMilliseconds()
                        onIntent(
                            KairosIntent.AddAlarmRule(
                                AlarmRule(
                                    id = "rule_$now",
                                    name = name.trim(),
                                    titleContains = keyword.trim(),
                                    action = selectedAction,
                                ),
                            ),
                        )
                        showAddRuleDialog = false
                    },
                ) {
                    Text(state.strings.saveLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRuleDialog = false }) { Text(state.strings.cancelLabel) }
            },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(Dimensions.RadiusLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Dimensions.PaddingNormal),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
