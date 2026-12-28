package digital.tonima.kairos.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import digital.tonima.kairos.core.ui.components.parseMarkdownToAnnotatedString
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.shared.state.KairosAppUiState
import digital.tonima.kairos.shared.state.KairosIntent

@Composable
fun AiAssistantScreen(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val activeSession =
        state.chatSessions.firstOrNull { it.id == state.activeChatSessionId } ?: state.chatSessions.firstOrNull()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Dimensions.SpacingDefault),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = state.strings.aiAssistantTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            OutlinedButton(onClick = { onIntent(KairosIntent.CreateChatSession(state.strings.newChat)) }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(state.strings.newChat)
            }
        }

        if (state.preferences.geminiApiKey.isBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(Dimensions.RadiusMedium),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = state.strings.aiKeyMissingBanner,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(Dimensions.PaddingDefault),
                )
            }
        }

        if (state.chatSessions.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.chatSessions, key = { it.id }) { session ->
                    FilterChip(
                        selected = session.id == activeSession?.id,
                        onClick = { onIntent(KairosIntent.SelectChatSession(session.id)) },
                        label = { Text(session.title) },
                    )
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val suggestions =
                listOf(
                    "What is my next event?",
                    "How is my agenda today?",
                    "Are global alarms enabled?",
                )
            items(suggestions) { suggestion ->
                AssistChip(
                    onClick = { onIntent(KairosIntent.SendChatMessage(suggestion)) },
                    label = { Text(suggestion) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val messages = activeSession?.messages.orEmpty()
            items(messages, key = { it.id }) { msg ->
                val container =
                    if (msg.isUser) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                Card(
                    colors = CardDefaults.cardColors(containerColor = container),
                    shape = RoundedCornerShape(Dimensions.RadiusMedium),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(Dimensions.PaddingDefault),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = parseMarkdownToAnnotatedString(msg.text),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val action = msg.pendingAction
                        if (action != null && activeSession != null) {
                            Card(
                                colors =
                                    CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                    ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(Dimensions.PaddingDefault),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = action.summary,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                onIntent(
                                                    KairosIntent.ConfirmPendingAction(
                                                        sessionId = activeSession.id,
                                                        messageId = msg.id,
                                                        action = action,
                                                    ),
                                                )
                                            },
                                        ) {
                                            Text(state.strings.confirmAction)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onIntent(
                                                    KairosIntent.DismissPendingAction(
                                                        sessionId = activeSession.id,
                                                        messageId = msg.id,
                                                    ),
                                                )
                                            },
                                        ) {
                                            Text(state.strings.dismissAction)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (state.isSendingChat) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text(state.strings.askAnythingHint) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                enabled = input.isNotBlank() && !state.isSendingChat,
                onClick = {
                    onIntent(KairosIntent.SendChatMessage(input))
                    input = ""
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = state.strings.sendLabel)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
