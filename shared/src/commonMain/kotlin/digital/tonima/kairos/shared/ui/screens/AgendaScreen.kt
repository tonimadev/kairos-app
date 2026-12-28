package digital.tonima.kairos.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import digital.tonima.kairos.core.model.ChecklistItem
import digital.tonima.kairos.core.model.DeviceCalendar
import digital.tonima.kairos.core.model.Event
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.shared.i18n.KairosStrings
import digital.tonima.kairos.shared.model.StoredEvent
import digital.tonima.kairos.shared.state.KairosAppUiState
import digital.tonima.kairos.shared.state.KairosIntent
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
@Composable
fun AgendaScreen(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
    onNewEvent: () -> Unit,
) {
    val timeZone = TimeZone.currentSystemDefault()
    val nowMs = Clock.System.now().toEpochMilliseconds()
    val isPaused = state.preferences.pauseUntilEpochMillis?.let { nowMs < it } == true

    var checklistEvent by remember { mutableStateOf<Event?>(null) }

    val dayEvents =
        remember(state.eventsWithCalendar, state.selectedDate) {
            state.allEvents.filter { ev ->
                val zone = if (ev.isAllDay) TimeZone.UTC else timeZone
                Instant.fromEpochMilliseconds(ev.startTime).toLocalDateTime(zone).date == state.selectedDate
            }.sortedBy { it.startTime }
        }

    val datesWithEvents =
        remember(state.eventsWithCalendar) {
            state.allEvents.map { ev ->
                val zone = if (ev.isAllDay) TimeZone.UTC else timeZone
                Instant.fromEpochMilliseconds(ev.startTime).toLocalDateTime(zone).date
            }.toSet()
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Dimensions.SpacingDefault),
    ) {
        if (isPaused) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(Dimensions.RadiusMedium),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(Dimensions.PaddingDefault),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.strings.pausedBannerTitle,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Button(onClick = { onIntent(KairosIntent.PauseAlarmsUntil(null)) }) {
                            Text(state.strings.resumeAlarms)
                        }
                    }
                }
            }
        }

        item {
            MonthCalendarCard(
                displayedMonth = state.displayedMonth,
                selectedDate = state.selectedDate,
                datesWithEvents = datesWithEvents,
                onChangeMonth = { delta -> onIntent(KairosIntent.ChangeMonth(delta)) },
                onSelectDate = { date -> onIntent(KairosIntent.SelectDate(date)) },
            )
        }

        item {
            DailyBriefingSummaryCard(state = state, onIntent = onIntent)
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = state.selectedDate.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = onNewEvent) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(state.strings.newEvent)
                }
            }
        }

        if (dayEvents.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(Dimensions.RadiusMedium),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.strings.noEventsForDay,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(Dimensions.PaddingLarge),
                    )
                }
            }
        } else {
            items(dayEvents, key = { "${it.id}_${it.startTime}" }) { event ->
                val eventChecklistCount = state.checklists.count { it.eventId == event.id }
                AgendaEventCard(
                    event = event,
                    strings = state.strings,
                    checklistCount = eventChecklistCount,
                    timeZone = timeZone,
                    onToggleAlarm = { enabled ->
                        onIntent(KairosIntent.ToggleEventAlarm(event.id, enabled))
                    },
                    onJoinMeeting = { url -> onIntent(KairosIntent.OpenUrl(url)) },
                    onOpenChecklist = { checklistEvent = event },
                    onDelete = { onIntent(KairosIntent.DeleteEvent(event.id)) },
                )
            }
        }

        item { Spacer(Modifier.height(Dimensions.PaddingLarge)) }
    }

    val targetChecklistEvent = checklistEvent
    if (targetChecklistEvent != null) {
        EventChecklistModal(
            event = targetChecklistEvent,
            items = state.checklists.filter { it.eventId == targetChecklistEvent.id },
            strings = state.strings,
            onAdd = { text -> onIntent(KairosIntent.AddChecklistItem(targetChecklistEvent.id, text)) },
            onToggle = { id, checked -> onIntent(KairosIntent.ToggleChecklistItem(id, checked)) },
            onDelete = { id -> onIntent(KairosIntent.DeleteChecklistItem(id)) },
            onDismiss = { checklistEvent = null },
        )
    }
}

@Composable
private fun MonthCalendarCard(
    displayedMonth: LocalDate,
    selectedDate: LocalDate,
    datesWithEvents: Set<LocalDate>,
    onChangeMonth: (Int) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
) {
    val firstOfMonth = LocalDate(displayedMonth.year, displayedMonth.month, 1)
    val nextMonth = firstOfMonth.plus(1, DateTimeUnit.MONTH)
    val lastOfMonth = nextMonth.minus(1, DateTimeUnit.DAY)
    val leadingBlanks = firstOfMonth.dayOfWeek.ordinal
    val daysInMonth = lastOfMonth.day

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(Dimensions.RadiusLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Dimensions.PaddingNormal)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = { onChangeMonth(-1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
                }
                Text(
                    text = "${displayedMonth.month.name.take(3)} ${displayedMonth.year}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = { onChangeMonth(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next")
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                val labels = listOf("M", "T", "W", "T", "F", "S", "S")
                labels.forEach { label ->
                    Text(
                        text = label,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            val totalCells = leadingBlanks + daysInMonth
            val rows = (totalCells + 6) / 7
            for (row in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 0 until 7) {
                        val cellIndex = row * 7 + col
                        val dayNum = cellIndex - leadingBlanks + 1
                        if (dayNum < 1 || dayNum > daysInMonth) {
                            Spacer(Modifier.weight(1f).height(38.dp))
                        } else {
                            val date = LocalDate(displayedMonth.year, displayedMonth.month, dayNum)
                            val isSelected = date == selectedDate
                            val hasEvent = date in datesWithEvents
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .clickable { onSelectDate(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = dayNum.toString(),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color =
                                            if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                    )
                                    if (hasEvent) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isSelected) {
                                                            MaterialTheme.colorScheme.onPrimary
                                                        } else {
                                                            MaterialTheme.colorScheme.primary
                                                        },
                                                    ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyBriefingSummaryCard(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(Dimensions.RadiusLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Dimensions.PaddingNormal),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = state.strings.dailyBriefingTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (state.preferences.geminiApiKey.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onIntent(KairosIntent.GenerateAiBriefing) },
                        enabled = !state.isGeneratingBriefing,
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(state.strings.enhanceWithAi)
                    }
                }
            }
            Text(
                text = state.aiBriefing ?: state.offlineBriefing,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun AgendaEventCard(
    event: Event,
    strings: KairosStrings,
    checklistCount: Int,
    timeZone: TimeZone,
    onToggleAlarm: (Boolean) -> Unit,
    onJoinMeeting: (String) -> Unit,
    onOpenChecklist: () -> Unit,
    onDelete: () -> Unit,
) {
    val timeText =
        if (event.isAllDay) {
            strings.allDayLabel
        } else {
            val start = Instant.fromEpochMilliseconds(event.startTime).toLocalDateTime(timeZone)
            val end = Instant.fromEpochMilliseconds(event.endTime).toLocalDateTime(timeZone)
            "${start.hour.toString().padStart(2, '0')}:${start.minute.toString().padStart(2, '0')} - " +
                "${end.hour.toString().padStart(2, '0')}:${end.minute.toString().padStart(2, '0')}"
        }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(Dimensions.RadiusLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Dimensions.PaddingNormal),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .width(4.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (event.calendarColor != 0) {
                                Color(event.calendarColor)
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        ),
            )
            Spacer(Modifier.width(Dimensions.PaddingDefault))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!event.location.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.LocationOn,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = event.location.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (event.hasConflict) {
                        AssistChip(onClick = {}, label = { Text(strings.conflictBadge) })
                    }
                    if (event.isBackToBack) {
                        AssistChip(onClick = {}, label = { Text(strings.backToBackBadge) })
                    }
                    val url = event.meetingUrl
                    if (!url.isNullOrBlank()) {
                        AssistChip(
                            onClick = { onJoinMeeting(url) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.VideoCall,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(strings.joinMeeting) },
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                IconButton(onClick = { onToggleAlarm(!event.isAlarmEnabled) }) {
                    Icon(
                        imageVector =
                            if (event.isAlarmEnabled) {
                                Icons.Default.Notifications
                            } else {
                                Icons.Default.NotificationsOff
                            },
                        contentDescription = null,
                        tint =
                            if (event.isAlarmEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
                Row {
                    IconButton(onClick = onOpenChecklist) {
                        Icon(
                            Icons.Default.Checklist,
                            contentDescription = strings.checklistTitle,
                            tint =
                                if (checklistCount > 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = strings.deleteEvent,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTime::class, ExperimentalLayoutApi::class)
@Composable
fun CreateEditEventDialog(
    strings: KairosStrings,
    selectedDate: LocalDate,
    calendars: List<DeviceCalendar>,
    initialEvent: StoredEvent?,
    onDismiss: () -> Unit,
    onSave: (StoredEvent) -> Unit,
) {
    var title by remember { mutableStateOf(initialEvent?.title.orEmpty()) }
    var location by remember { mutableStateOf(initialEvent?.location.orEmpty()) }
    var meetingUrl by remember { mutableStateOf(initialEvent?.meetingUrl.orEmpty()) }
    var description by remember { mutableStateOf(initialEvent?.description.orEmpty()) }
    var isAllDay by remember { mutableStateOf(initialEvent?.isAllDay ?: false) }
    var startTimeStr by remember { mutableStateOf("09:00") }
    var endTimeStr by remember { mutableStateOf("10:00") }
    var selectedCalendarId by remember {
        mutableStateOf(initialEvent?.calendarId ?: calendars.firstOrNull()?.id ?: 1L)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialEvent == null) strings.newEvent else strings.editEvent) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(strings.titleLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (calendars.size > 1) {
                    Text(strings.calendarLabel, style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        calendars.take(6).forEach { cal ->
                            FilterChip(
                                selected = selectedCalendarId == cal.id,
                                onClick = { selectedCalendarId = cal.id },
                                label = { Text(cal.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.allDayLabel)
                    Switch(checked = isAllDay, onCheckedChange = { isAllDay = it })
                }
                if (!isAllDay) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startTimeStr,
                            onValueChange = { startTimeStr = it },
                            label = { Text(strings.startTimeLabel) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = endTimeStr,
                            onValueChange = { endTimeStr = it },
                            label = { Text(strings.endTimeLabel) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text(strings.locationLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = meetingUrl,
                    onValueChange = { meetingUrl = it },
                    label = { Text(strings.meetingUrlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(strings.descriptionLabel) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val zone = if (isAllDay) TimeZone.UTC else TimeZone.currentSystemDefault()
                    val startTime = parseHhMm(startTimeStr, 9, 0)
                    val endTime = parseHhMm(endTimeStr, 10, 0)
                    val startMs = LocalDateTime(selectedDate, startTime).toInstant(zone).toEpochMilliseconds()
                    val endMs =
                        if (isAllDay) {
                            startMs + 86_400_000L
                        } else {
                            LocalDateTime(selectedDate, endTime)
                                .toInstant(zone)
                                .toEpochMilliseconds()
                                .coerceAtLeast(startMs + 900_000L)
                        }
                    onSave(
                        StoredEvent(
                            id = initialEvent?.id ?: 0L,
                            calendarId = selectedCalendarId,
                            title = title.trim(),
                            startTime = startMs,
                            endTime = endMs,
                            isAllDay = isAllDay,
                            location = location.trim().takeIf { it.isNotEmpty() },
                            description = description.trim().takeIf { it.isNotEmpty() },
                            meetingUrl = meetingUrl.trim().takeIf { it.isNotEmpty() },
                        ),
                    )
                },
            ) {
                Text(strings.saveLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancelLabel) }
        },
    )
}

@Composable
private fun EventChecklistModal(
    event: Event,
    items: List<ChecklistItem>,
    strings: KairosStrings,
    onAdd: (String) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.checklistTitle} — ${event.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(strings.addChecklistItem) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = draft.isNotBlank(),
                        onClick = {
                            onAdd(draft)
                            draft = ""
                        },
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                    }
                }
                items.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            checked = item.isChecked,
                            onCheckedChange = { onToggle(item.id, it) },
                        )
                        Text(item.text, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDelete(item.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.saveLabel) }
        },
    )
}

private fun parseHhMm(
    raw: String,
    defaultHour: Int,
    defaultMinute: Int,
): LocalTime {
    val parts = raw.trim().split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: defaultHour
    val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: defaultMinute
    return LocalTime(hour, minute, 0)
}
