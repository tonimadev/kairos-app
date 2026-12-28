package digital.tonima.kairos.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import digital.tonima.kairos.core.ui.theme.KairosTheme
import digital.tonima.kairos.shared.platform.DesktopNotificationBridge
import digital.tonima.kairos.shared.platform.DesktopOs
import digital.tonima.kairos.shared.platform.createPlatformServices
import digital.tonima.kairos.shared.state.KairosAppController
import digital.tonima.kairos.shared.state.KairosDestination
import digital.tonima.kairos.shared.state.KairosIntent
import digital.tonima.kairos.shared.ui.KairosMultiplatformApp
import digital.tonima.kairos.shared.ui.screens.ActiveAlarmScreen
import java.awt.SystemTray
import java.io.IOException
import javax.imageio.ImageIO

fun main() {
    System.setProperty("apple.awt.application.name", "Kairós")
    System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua")
    System.setProperty("apple.laf.useScreenMenuBar", "true")

    application {
        val scope = rememberCoroutineScope()
        val controller =
            remember {
                val services = createPlatformServices()
                KairosAppController(services = services, scope = scope)
            }
        val state by controller.uiState.collectAsState()
        var isMainWindowVisible by remember { mutableStateOf(true) }
        var createEventTrigger by remember { mutableIntStateOf(0) }
        val traySupported = remember { SystemTray.isSupported() }
        val trayState = rememberTrayState()
        val isMac = remember { DesktopOs.current() == DesktopOs.MACOS }

        LaunchedEffect(traySupported) {
            DesktopNotificationBridge.onNotificationCallback = { title, body ->
                if (traySupported) {
                    trayState.sendNotification(
                        androidx.compose.ui.window.Notification(title, body),
                    )
                }
            }
        }

        val iconPainter = remember { loadDesktopIconPainter() }
        if (traySupported && iconPainter != null) {
            val nextTitle = state.scheduledAlarms.firstOrNull()?.event?.title
            val tooltip =
                if (nextTitle != null) "Kairós — $nextTitle" else "Kairós"

            Tray(
                icon = iconPainter,
                state = trayState,
                tooltip = tooltip,
                onAction = { isMainWindowVisible = true },
                menu = {
                    Item(
                        text = if (isMainWindowVisible) "Hide Kairós" else "Open Kairós",
                        onClick = { isMainWindowVisible = !isMainWindowVisible },
                    )
                    Separator()
                    Item(
                        text =
                            if (state.preferences.isGlobalAlarmEnabled) {
                                "Pause Global Alarms"
                            } else {
                                "Enable Global Alarms"
                            },
                        onClick = {
                            controller.handleIntent(
                                KairosIntent.ToggleGlobalAlarms(!state.preferences.isGlobalAlarmEnabled),
                            )
                        },
                    )
                    Item(
                        text = state.strings.syncNow,
                        onClick = { controller.handleIntent(KairosIntent.SyncAll) },
                    )
                    Item(
                        text = state.strings.testAlarmNow,
                        onClick = { controller.handleIntent(KairosIntent.TriggerTestAlarm) },
                    )
                    Separator()
                    Item(
                        text = "Quit Kairós",
                        onClick = { exitApplication() },
                    )
                },
            )
        }

        if (isMainWindowVisible) {
            val mainWindowState =
                rememberWindowState(
                    width = 1180.dp,
                    height = 780.dp,
                    position = WindowPosition(Alignment.Center),
                )

            Window(
                onCloseRequest = {
                    if (traySupported) {
                        isMainWindowVisible = false
                    } else {
                        exitApplication()
                    }
                },
                state = mainWindowState,
                title = "Kairós",
                icon = iconPainter,
            ) {
                MenuBar {
                    Menu("File") {
                        Item(
                            text = state.strings.newEvent,
                            shortcut = KeyShortcut(Key.N, meta = isMac, ctrl = !isMac),
                            onClick = { createEventTrigger++ },
                        )
                        Item(
                            text = state.strings.syncNow,
                            shortcut = KeyShortcut(Key.R, meta = isMac, ctrl = !isMac),
                            onClick = { controller.handleIntent(KairosIntent.SyncAll) },
                        )
                        Item(
                            text = state.strings.testAlarmNow,
                            shortcut = KeyShortcut(Key.T, meta = isMac, ctrl = !isMac),
                            onClick = { controller.handleIntent(KairosIntent.TriggerTestAlarm) },
                        )
                        Separator()
                        Item(
                            text = state.strings.settingsTitle,
                            shortcut = KeyShortcut(Key.Comma, meta = isMac, ctrl = !isMac),
                            onClick = { controller.handleIntent(KairosIntent.Navigate(KairosDestination.SETTINGS)) },
                        )
                    }
                    Menu("Navigate") {
                        Item(
                            text = state.strings.navAgenda,
                            onClick = { controller.handleIntent(KairosIntent.Navigate(KairosDestination.AGENDA)) },
                        )
                        Item(
                            text = state.strings.navCalendars,
                            onClick = { controller.handleIntent(KairosIntent.Navigate(KairosDestination.CALENDARS)) },
                        )
                        Item(
                            text = state.strings.navInsights,
                            onClick = { controller.handleIntent(KairosIntent.Navigate(KairosDestination.INSIGHTS)) },
                        )
                        Item(
                            text = state.strings.navAi,
                            onClick = { controller.handleIntent(KairosIntent.Navigate(KairosDestination.AI)) },
                        )
                    }
                }

                KairosMultiplatformApp(
                    controller = controller,
                    renderInAppAlarmOverlay = false,
                    externalCreateEventTrigger = createEventTrigger,
                )
            }
        }

        val activeAlarm = state.activeAlarm
        if (activeAlarm != null) {
            val alarmWindowState =
                rememberWindowState(
                    width = 520.dp,
                    height = 640.dp,
                    position = WindowPosition(Alignment.Center),
                )
            Window(
                onCloseRequest = { controller.handleIntent(KairosIntent.SnoozeActiveAlarm) },
                state = alarmWindowState,
                title = "Kairós — ${activeAlarm.event.title}",
                alwaysOnTop = true,
                resizable = false,
            ) {
                KairosTheme {
                    Surface(color = MaterialTheme.colorScheme.background) {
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
                }
            }
        }
    }
}

private fun loadDesktopIconPainter(): Painter? =
    try {
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("kairos-icon.png")
        val buffered = stream?.use { ImageIO.read(it) }
        buffered?.let { BitmapPainter(it.toComposeImageBitmap()) }
    } catch (_: IOException) {
        null
    }
