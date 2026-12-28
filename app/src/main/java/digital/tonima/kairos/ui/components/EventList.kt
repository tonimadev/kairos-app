package digital.tonima.kairos.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.common.collect.ImmutableList
import com.google.common.collect.ImmutableMap
import digital.tonima.core.viewmodel.AiUiState
import digital.tonima.core.viewmodel.EventScreenUiState
import digital.tonima.core.viewmodel.SettingsUiState
import digital.tonima.core.viewmodel.uimodel.EventUiModel
import digital.tonima.kairos.BuildConfig
import digital.tonima.kairos.core.R
import digital.tonima.kairos.core.ads.components.NativeAdCard
import digital.tonima.kairos.core.ads.components.rememberNativeAds
import digital.tonima.kairos.core.ads.components.rememberRewardedAd
import digital.tonima.kairos.core.model.isAlarmPausedAt
import digital.tonima.kairos.core.ui.theme.Dimensions
import digital.tonima.kairos.ui.viewmodel.OfflineBriefingUiState
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventList(
    modifier: Modifier = Modifier,
    uiState: EventScreenUiState,
    aiUiState: AiUiState,
    settingsUiState: SettingsUiState,
    eventsByDate: ImmutableMap<Long, ImmutableList<EventUiModel>>,
    eventActions: EventActions,
    aiActions: AiActions,
    isProUser: Boolean = true,
    compactHeader: Boolean = false,
    settingsActions: SettingsActions? = null,
    offlineBriefingState: OfflineBriefingUiState? = null,
    onGenerateOfflineBriefing: () -> Unit = {},
    onSpeakOfflineBriefing: () -> Unit = {},
    adCountOverride: Int? = null,
    nativeAdSlot: (@Composable (Int) -> Unit)? = null,
) {
    val today = LocalDate.now().toEpochDay()

    val allEvents =
        remember(eventsByDate, uiState.selectedDate, uiState.searchQuery) {
            val base = eventsByDate[uiState.selectedDate] ?: emptyList()
            if (uiState.searchQuery.isBlank()) {
                base
            } else {
                base.filter { it.title.contains(uiState.searchQuery, ignoreCase = true) }
            }
        }

    val pendingToggle = remember { mutableStateOf<Pair<EventUiModel, Boolean>?>(null) }

    val showBriefingCard = uiState.selectedDate == today && uiState.searchQuery.isBlank()
    // Free users (no AI plan) can unlock today's briefing by watching a rewarded video; Pro users
    // paid to remove ads, so they are never offered one.
    val offersRewardedBriefing = !uiState.isAiUser && !isProUser && showBriefingCard
    val rewardedBriefingAd =
        rememberRewardedAd(
            adUnitId = BuildConfig.ADMOB_REWARDED_AD_UNIT_BRIEFING,
            enabled = offersRewardedBriefing && aiUiState.dailyBriefing == null,
        )
    // Ads are hoisted out of the lazy grid: an item that loaded its own would re-request one
    // every time it scrolled back into view.
    val nativeAds =
        rememberNativeAds(
            adUnitId = BuildConfig.ADMOB_NATIVE_AD_UNIT_EVENT_LIST,
            count = MAX_NATIVE_ADS,
            enabled = !isProUser && adCountOverride == null,
        )
    val effectiveAdCount = adCountOverride ?: nativeAds.size
    val feed = remember(allEvents, effectiveAdCount) { buildEventFeed(allEvents, effectiveAdCount) }
    val adLabel = stringResource(R.string.ad_label)

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = eventActions.onRefresh,
        modifier = modifier,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 180.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = if (compactHeader) 4.dp else 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EventListHeader(
                    uiState = uiState,
                    settingsUiState = settingsUiState,
                    settingsActions = settingsActions,
                    eventActions = eventActions,
                    aiActions = aiActions,
                    compact = compactHeader,
                )
            }

            if (isAlarmPausedAt(settingsUiState.pauseUntilEpochMillis, System.currentTimeMillis())) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val pauseUntil = settingsUiState.pauseUntilEpochMillis ?: 0L
                    val formatted =
                        java.time.Instant.ofEpochMilli(pauseUntil)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                    androidx.compose.material3.Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Dimensions.PaddingNormal),
                        colors =
                            androidx.compose.material3.CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                    ) {
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.vacation_pause_active_until, formatted),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            androidx.compose.material3.TextButton(
                                onClick = { settingsActions?.onPauseUntilChanged?.invoke(null) },
                            ) {
                                Text(stringResource(R.string.vacation_pause_resume))
                            }
                        }
                    }
                }
            }

            if (allEvents.isEmpty() && !uiState.isRefreshing) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = Dimensions.PaddingLarge),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TipsAndUpdates,
                            contentDescription = stringResource(R.string.no_events),
                            modifier = Modifier.size(48.dp).padding(bottom = 8.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        )
                        Text(
                            text = stringResource(R.string.no_alarms_found),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    feed,
                    key = { index, item ->
                        when (item) {
                            is EventFeedItem.Event -> "event_${index}_${item.event.id}_${item.event.startTime}"
                            is EventFeedItem.NativeAd -> "native_ad_${item.index}"
                        }
                    },
                    contentType = { _, item ->
                        when (item) {
                            is EventFeedItem.Event -> "event"
                            is EventFeedItem.NativeAd -> "native_ad"
                        }
                    },
                    span = { _, item ->
                        when (item) {
                            is EventFeedItem.Event -> GridItemSpan(1)
                            is EventFeedItem.NativeAd -> GridItemSpan(maxLineSpan)
                        }
                    },
                ) { _, item ->
                    when (item) {
                        is EventFeedItem.Event -> {
                            val event = item.event
                            EventCard(
                                event = event,
                                isGloballyEnabled = settingsUiState.isGlobalAlarmEnabled,
                                onToggle = { isEnabled ->
                                    if (event.isRecurring) {
                                        pendingToggle.value = event to isEnabled
                                    } else {
                                        eventActions.onEventToggle(event, isEnabled, false)
                                    }
                                },
                                onEventClick = { eventActions.onEventClick(event) },
                                onJoinMeeting = eventActions.onJoinMeeting,
                                onCopyMeetingUrl = eventActions.onCopyMeetingUrl,
                                onChecklistClick =
                                    eventActions.onChecklistClick?.let { callback ->
                                        { callback(event) }
                                    },
                            )
                        }
                        is EventFeedItem.NativeAd -> {
                            EventFeedNativeAdItem(
                                index = item.index,
                                nativeAds = nativeAds,
                                adLabel = adLabel,
                                nativeAdSlot = nativeAdSlot,
                            )
                        }
                    }
                }
            }

            // The day's events come first; everything collapsible or promotional sits below them.
            item(span = { GridItemSpan(maxLineSpan) }) {
                EventListBriefingFooter(
                    showBriefingCard = showBriefingCard,
                    offersRewardedBriefing = offersRewardedBriefing,
                    isAiUser = uiState.isAiUser,
                    aiUiState = aiUiState,
                    adStatus = rewardedBriefingAd.status,
                    onWatchAdClick = { rewardedBriefingAd.show(onReward = aiActions.onGenerateBriefing) },
                    aiActions = aiActions,
                    offlineBriefingState = offlineBriefingState,
                    onGenerateOfflineBriefing = onGenerateOfflineBriefing,
                    onSpeakOfflineBriefing = onSpeakOfflineBriefing,
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(modifier = Modifier.height(Dimensions.ListBottomSpacer))
            }
        }

        pendingToggle.value?.let { (pendingEvent, pendingEnabled) ->
            AlertDialog(
                onDismissRequest = { pendingToggle.value = null },
                title = { Text(stringResource(R.string.update_alarm_title)) },
                text = { Text(stringResource(R.string.update_alarm_message)) },
                confirmButton = {
                    TextButton(onClick = {
                        eventActions.onEventToggle(pendingEvent, pendingEnabled, true)
                        pendingToggle.value = null
                    }) { Text(stringResource(R.string.recurring_option)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        eventActions.onEventToggle(pendingEvent, pendingEnabled, false)
                        pendingToggle.value = null
                    }) { Text(stringResource(R.string.only_this_option)) }
                },
            )
        }
    }
}

@Composable
private fun EventListBriefingFooter(
    showBriefingCard: Boolean,
    offersRewardedBriefing: Boolean,
    isAiUser: Boolean,
    aiUiState: AiUiState,
    adStatus: digital.tonima.kairos.core.ads.components.RewardedAdStatus,
    onWatchAdClick: () -> Unit,
    aiActions: AiActions,
    offlineBriefingState: OfflineBriefingUiState?,
    onGenerateOfflineBriefing: () -> Unit,
    onSpeakOfflineBriefing: () -> Unit,
) {
    Column {
        if (!isAiUser && offersRewardedBriefing) {
            RewardedBriefingCard(
                briefing = aiUiState.dailyBriefing,
                isGenerating = aiUiState.isGeneratingBriefing,
                adStatus = adStatus,
                onWatchAdClick = onWatchAdClick,
                modifier = Modifier.padding(bottom = Dimensions.PaddingSmall),
            )
        } else if (isAiUser && showBriefingCard) {
            // Always shown (not just after a briefing is generated) so the AI
            // entry point is discoverable without depending on the bottom bar.
            DailyBriefingCard(
                briefing = aiUiState.dailyBriefing,
                isGenerating = aiUiState.isGeneratingBriefing,
                onGenerateClick = aiActions.onGenerateBriefing,
                onInteractClick = aiActions.onOpenChat,
                modifier = Modifier.padding(bottom = Dimensions.PaddingSmall),
            )
        }
        if (showBriefingCard && offlineBriefingState != null) {
            OfflineBriefingCard(
                state = offlineBriefingState,
                onGenerateClick = onGenerateOfflineBriefing,
                onSpeakToggle = onSpeakOfflineBriefing,
                modifier = Modifier.padding(bottom = Dimensions.PaddingSmall),
            )
        }
    }
}

@Composable
private fun EventFeedNativeAdItem(
    index: Int,
    nativeAds: List<com.google.android.gms.ads.nativead.NativeAd>,
    adLabel: String,
    nativeAdSlot: (@Composable (Int) -> Unit)?,
) {
    if (nativeAdSlot != null) {
        nativeAdSlot(index)
    } else {
        nativeAds.getOrNull(index)?.let { ad ->
            NativeAdCard(ad, adLabel)
        }
    }
}
