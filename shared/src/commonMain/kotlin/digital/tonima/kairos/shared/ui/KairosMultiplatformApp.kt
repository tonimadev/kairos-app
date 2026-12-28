package digital.tonima.kairos.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.core.ui.theme.KairosTheme
import digital.tonima.kairos.shared.model.StoredEvent
import digital.tonima.kairos.shared.state.KairosAppController
import digital.tonima.kairos.shared.state.KairosAppUiState
import digital.tonima.kairos.shared.state.KairosDestination
import digital.tonima.kairos.shared.state.KairosIntent
import digital.tonima.kairos.shared.ui.screens.ActiveAlarmScreen
import digital.tonima.kairos.shared.ui.screens.AgendaScreen
import digital.tonima.kairos.shared.ui.screens.AiAssistantScreen
import digital.tonima.kairos.shared.ui.screens.CalendarsScreen
import digital.tonima.kairos.shared.ui.screens.CreateEditEventDialog
import digital.tonima.kairos.shared.ui.screens.InsightsScreen
import digital.tonima.kairos.shared.ui.screens.SettingsScreen
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalMaterial3Api::class, ExperimentalTime::class)
@Composable
fun KairosMultiplatformApp(
    controller: KairosAppController,
    renderInAppAlarmOverlay: Boolean = true,
    externalCreateEventTrigger: Int = 0,
) {
    val state by controller.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateEventDialog by remember { mutableStateOf(false) }

    LaunchedEffect(externalCreateEventTrigger) {
        if (externalCreateEventTrigger > 0) {
            showCreateEventDialog = true
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            controller.handleIntent(KairosIntent.ClearStatusMessage)
        }
    }

    KairosTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 840.dp
                    if (isWide) {
                        DesktopShell(
                            state = state,
                            snackbarHostState = snackbarHostState,
                            onIntent = controller::handleIntent,
                            onNewEvent = { showCreateEventDialog = true },
                        )
                    } else {
                        MobileShell(
                            state = state,
                            snackbarHostState = snackbarHostState,
                            onIntent = controller::handleIntent,
                            onNewEvent = { showCreateEventDialog = true },
                        )
                    }
                }

                val activeAlarm = state.activeAlarm
                if (renderInAppAlarmOverlay && activeAlarm != null) {
                    ActiveAlarmScreen(
                        alarm = activeAlarm,
                        strings = state.strings,
                        onSnooze = { controller.handleIntent(KairosIntent.SnoozeActiveAlarm) },
                        onDismiss = { controller.handleIntent(KairosIntent.DismissActiveAlarm) },
                        onJoinMeeting = { url -> controller.handleIntent(KairosIntent.OpenUrl(url)) },
                        onToggleChecklistItem = { itemId, checked ->
                            controller.handleIntent(KairosIntent.ToggleChecklistItem(itemId, checked))
                        },
                    )
                }

                if (showCreateEventDialog) {
                    CreateEditEventDialog(
                        strings = state.strings,
                        selectedDate = state.selectedDate,
                        calendars = state.calendars.filter { it.isWritable },
                        initialEvent = null,
                        onDismiss = { showCreateEventDialog = false },
                        onSave = { stored: StoredEvent ->
                            controller.handleIntent(KairosIntent.SaveEvent(stored))
                            showCreateEventDialog = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopShell(
    state: KairosAppUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (KairosIntent) -> Unit,
    onNewEvent: () -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Row(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            Column(
                modifier =
                    Modifier
                        .width(248.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(Dimensions.PaddingNormal),
                verticalArrangement = Arrangement.spacedBy(Dimensions.SpacingSmall),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = state.strings.appName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = state.capabilities.platformName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onIntent(KairosIntent.SyncAll) }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = state.strings.syncNow,
                        )
                    }
                }

                GlobalAlarmsSidebarCard(state = state, onIntent = onIntent)

                Button(
                    onClick = onNewEvent,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(Dimensions.RadiusMedium),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(state.strings.newEvent)
                }

                Spacer(Modifier.height(4.dp))

                val navItems = navigationItems(state)
                navItems.forEach { item ->
                    NavigationDrawerItem(
                        label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        selected = state.destination == item.destination,
                        onClick = { onIntent(KairosIntent.Navigate(item.destination)) },
                    )
                }

                Spacer(Modifier.weight(1f))

                state.googleAccount?.let { account ->
                    Text(
                        text = account.email,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                NextAlarmMiniCard(state = state)
            }

            Box(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(Dimensions.PaddingNormal),
            ) {
                DestinationContent(state = state, onIntent = onIntent, onNewEvent = onNewEvent)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobileShell(
    state: KairosAppUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (KairosIntent) -> Unit,
    onNewEvent: () -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.strings.appName,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
                actions = {
                    IconButton(onClick = { onIntent(KairosIntent.SyncAll) }) {
                        Icon(Icons.Default.Refresh, contentDescription = state.strings.syncNow)
                    }
                    Switch(
                        checked = state.preferences.isGlobalAlarmEnabled,
                        onCheckedChange = { onIntent(KairosIntent.ToggleGlobalAlarms(it)) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
            )
        },
        floatingActionButton = {
            if (state.destination == KairosDestination.AGENDA) {
                FloatingActionButton(onClick = onNewEvent) {
                    Icon(Icons.Default.Add, contentDescription = state.strings.newEvent)
                }
            }
        },
        bottomBar = {
            NavigationBar {
                navigationItems(state).forEach { item ->
                    NavigationBarItem(
                        selected = state.destination == item.destination,
                        onClick = { onIntent(KairosIntent.Navigate(item.destination)) },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = Dimensions.PaddingDefault),
        ) {
            DestinationContent(state = state, onIntent = onIntent, onNewEvent = onNewEvent)
        }
    }
}

@Composable
private fun DestinationContent(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
    onNewEvent: () -> Unit,
) {
    when (state.destination) {
        KairosDestination.AGENDA -> AgendaScreen(state = state, onIntent = onIntent, onNewEvent = onNewEvent)
        KairosDestination.CALENDARS -> CalendarsScreen(state = state, onIntent = onIntent)
        KairosDestination.INSIGHTS -> InsightsScreen(state = state, onIntent = onIntent)
        KairosDestination.AI -> AiAssistantScreen(state = state, onIntent = onIntent)
        KairosDestination.SETTINGS -> SettingsScreen(state = state, onIntent = onIntent)
    }
}

@Composable
private fun GlobalAlarmsSidebarCard(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
) {
    val enabled = state.preferences.isGlobalAlarmEnabled
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        shape = RoundedCornerShape(Dimensions.RadiusMedium),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Dimensions.PaddingDefault),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector =
                        if (enabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                    contentDescription = null,
                    tint =
                        if (enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
                Text(
                    text = if (enabled) state.strings.globalAlarmsOn else state.strings.globalAlarmsOff,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { onIntent(KairosIntent.ToggleGlobalAlarms(it)) },
            )
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun NextAlarmMiniCard(state: KairosAppUiState) {
    var nowMs by remember { mutableStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = Clock.System.now().toEpochMilliseconds()
            delay(15_000L)
        }
    }
    val next = state.scheduledAlarms.firstOrNull { it.triggerEpochMillis >= nowMs - 60_000L }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(Dimensions.RadiusMedium),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Dimensions.PaddingDefault)) {
            Text(
                text = state.strings.nextAlarmLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            if (next == null) {
                Text(
                    text = state.strings.noUpcomingAlarms,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val zone = TimeZone.currentSystemDefault()
                val dt = Instant.fromEpochMilliseconds(next.triggerEpochMillis).toLocalDateTime(zone)
                val timeStr =
                    "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
                Text(
                    text = next.event.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${dt.date} • $timeStr",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class NavItem(
    val destination: KairosDestination,
    val label: String,
    val icon: ImageVector,
)

private fun navigationItems(state: KairosAppUiState): List<NavItem> =
    listOf(
        NavItem(KairosDestination.AGENDA, state.strings.navAgenda, Icons.Default.CalendarMonth),
        NavItem(KairosDestination.CALENDARS, state.strings.navCalendars, Icons.Default.DateRange),
        NavItem(KairosDestination.INSIGHTS, state.strings.navInsights, Icons.Default.BarChart),
        NavItem(KairosDestination.AI, state.strings.navAi, Icons.Default.AutoAwesome),
        NavItem(KairosDestination.SETTINGS, state.strings.navSettings, Icons.Default.Settings),
    )
