package digital.tonima.kairos.shared.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import digital.tonima.kairos.core.model.InsightsPeriod
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.shared.model.DailyMeetingBar
import digital.tonima.kairos.shared.state.KairosAppUiState
import digital.tonima.kairos.shared.state.KairosIntent

@Composable
fun InsightsScreen(
    state: KairosAppUiState,
    onIntent: (KairosIntent) -> Unit,
) {
    val summary = state.insightsSummary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Dimensions.SpacingNormal),
    ) {
        item {
            Text(
                text = state.strings.insightsTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val periods =
                    listOf(
                        InsightsPeriod.DAY to state.strings.periodDay,
                        InsightsPeriod.WEEK to state.strings.periodWeek,
                        InsightsPeriod.MONTH to state.strings.periodMonth,
                    )
                periods.forEach { (period, label) ->
                    FilterChip(
                        selected = state.insightsPeriod == period,
                        onClick = { onIntent(KairosIntent.SelectInsightsPeriod(period)) },
                        label = { Text(label) },
                    )
                }
            }
        }

        if (summary != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.SpacingDefault),
                ) {
                    InsightKpiCard(
                        title = state.strings.totalMeetings,
                        value = summary.totalEvents.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    val hours = summary.totalMinutes / 60
                    val mins = summary.totalMinutes % 60
                    InsightKpiCard(
                        title = state.strings.totalHours,
                        value = "${hours}h ${mins}m",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.SpacingDefault),
                ) {
                    InsightKpiCard(
                        title = state.strings.conflictsLabel,
                        value = summary.conflictCount.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    InsightKpiCard(
                        title = state.strings.backToBackLabel,
                        value = summary.backToBackCount.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            summary.busiestDayLabel?.let { busiest ->
                item {
                    InsightKpiCard(
                        title = state.strings.busiestDayLabel,
                        value = busiest,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (summary.dailyBars.isNotEmpty()) {
                item {
                    MeetingBarsCard(bars = summary.dailyBars)
                }
            }
        }

        item { Spacer(Modifier.height(Dimensions.PaddingLarge)) }
    }
}

@Composable
private fun InsightKpiCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(Dimensions.RadiusLarge),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(Dimensions.PaddingNormal)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun MeetingBarsCard(bars: List<DailyMeetingBar>) {
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surface
    val visibleBars = bars.takeLast(14)
    val maxMinutes = (visibleBars.maxOfOrNull { it.totalMinutes } ?: 60).coerceAtLeast(30)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(Dimensions.RadiusLarge),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Dimensions.PaddingNormal),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(
                modifier = Modifier.fillMaxWidth().height(160.dp),
            ) {
                val count = visibleBars.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.55f).coerceAtLeast(6f)
                visibleBars.forEachIndexed { idx, bar ->
                    val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                    val ratio = (bar.totalMinutes.toFloat() / maxMinutes.toFloat()).coerceIn(0f, 1f)
                    val barHeight = size.height * ratio
                    if (barHeight > 0f) {
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(left, size.height - barHeight),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(6f, 6f),
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                visibleBars.forEach { bar ->
                    Text(
                        text = bar.dayLabel.substringBefore('/'),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
