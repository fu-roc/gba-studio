package com.gbastudio.android.ui.game

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import com.gbastudio.android.R
import com.gbastudio.android.data.AppSettings
import com.gbastudio.android.data.DeckFinish
import com.gbastudio.android.data.VideoFilter
import com.gbastudio.android.session.SessionUiState
import com.gbastudio.android.ui.theme.MintPaper
import com.gbastudio.android.ui.theme.PlatformBadge
import com.gbastudio.android.ui.theme.StageBezel
import com.gbastudio.android.ui.theme.StageBezelBorder
import com.gbastudio.android.ui.theme.StageButtonFace
import com.gbastudio.android.ui.theme.StageDeck
import com.gbastudio.android.ui.theme.StudioHairlineDivider
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioTheme
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SlotConfirmAction { OVERWRITE, LOAD }

/**
 * Pocket Studio Command Sheet:
 * - Portrait: anchored bottom dashboard sheet with sticky Resume / Back to Library footer.
 * - Landscape: two-column command studio (left: quick actions + quick settings + footer;
 *   right: unified scrollable 2x4 grid of all 8 manual save slots — no hidden pagination).
 * - Preserves 100% of save overwrite, load, quick-load, and restart safety guards via
 *   desktop-style inline card confirmation bars (no stacked modal AlertDialogs).
 */
@Composable
fun PauseDashboardSheet(
    title: String,
    session: SessionUiState,
    settings: AppSettings,
    slots: Map<Int, SlotInfo>,
    busy: Boolean,
    notice: GameNotice?,
    noticeLabel: String?,
    landscape: Boolean,
    onResume: () -> Unit,
    onQuickSave: () -> Unit,
    onQuickLoad: () -> Unit,
    onSpeed: (Int) -> Unit,
    onMuted: (Boolean) -> Unit,
    onRestart: () -> Unit,
    onEditLayout: () -> Unit,
    onSaveSlot: (Int) -> Unit,
    onLoadSlot: (Int) -> Unit,
    onSyncSlot: (Int) -> Unit,
    onVideoFilter: (VideoFilter) -> Unit,
    onDeckFinish: (DeckFinish) -> Unit,
    onVibrationEnabled: (Boolean) -> Unit,
    onExit: () -> Unit,
) {
    var slotConfirm by remember { mutableStateOf<Pair<Int, SlotConfirmAction>?>(null) }
    var confirmQuickLoad by remember { mutableStateOf(false) }
    var confirmRestart by remember { mutableStateOf(false) }

    val hasInlineConfirm = slotConfirm != null || confirmQuickLoad || confirmRestart
    BackHandler(enabled = hasInlineConfirm) {
        slotConfirm = null
        confirmQuickLoad = false
        confirmRestart = false
    }

    val configuration = LocalConfiguration.current
    val locale = remember(configuration) {
        ConfigurationCompat.getLocales(configuration)[0] ?: Locale.getDefault()
    }
    val shortFormatter = remember(locale) { SimpleDateFormat("M/d HH:mm", locale) }
    val timeFormatter = remember(locale) { DateFormat.getTimeInstance(DateFormat.SHORT, locale) }

    fun clearConfirmations() {
        slotConfirm = null
        confirmQuickLoad = false
        confirmRestart = false
    }

    val batteryText = session.batterySavedAt?.let { savedAt ->
        stringResource(R.string.menu_battery_saved_at, timeFormatter.format(Date(savedAt)))
    } ?: stringResource(R.string.menu_battery_unsaved)

    val quickSlotText = session.quickSlotSavedAt?.let { savedAt ->
        stringResource(R.string.menu_quick_saved_at, shortFormatter.format(Date(savedAt)))
    } ?: stringResource(R.string.menu_quick_empty)

    val headerBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.menu_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MintPaper,
                    )
                    PlatformBadge(platform = session.platform)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = StageDeck,
                border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.8f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (session.batterySavedAt != null) StudioTheme.colors.statusRunning
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            ),
                    )
                    Text(
                        text = batteryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    val quickActionBlock: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Quick Save + Quick Load studio pair with inline confirmation guard.
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = StageDeck,
                border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.8f)),
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    if (confirmQuickLoad) {
                        InlineConfirmStrip(
                            prompt = stringResource(R.string.menu_quick_load_confirm),
                            confirmLabel = stringResource(R.string.menu_quick_load_action),
                            destructive = false,
                            busy = busy,
                            onConfirm = {
                                confirmQuickLoad = false
                                onQuickLoad()
                            },
                            onCancel = { confirmQuickLoad = false },
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.menu_quick_save),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MintPaper,
                                    maxLines = 1,
                                )
                                Text(
                                    text = quickSlotText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            CompactActionPill(
                                icon = StudioIcons.QuickSave,
                                label = stringResource(R.string.menu_slot_save),
                                enabled = !busy,
                                accent = true,
                                onClick = {
                                    clearConfirmations()
                                    onQuickSave()
                                },
                            )
                            CompactActionPill(
                                icon = StudioIcons.QuickLoad,
                                label = stringResource(R.string.menu_slot_load),
                                enabled = !busy && session.quickSlotSavedAt != null,
                                accent = false,
                                onClick = {
                                    clearConfirmations()
                                    confirmQuickLoad = true
                                },
                            )
                        }
                    }
                }
            }

            // Speed 1x / 2x / 4x + Mute row.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StageDeck,
                    border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.7f)),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(Modifier.fillMaxWidth().padding(3.dp)) {
                        for (speed in listOf(1, 2, 4)) {
                            StudioSegment(
                                label = "${speed}×",
                                selected = session.speed == speed,
                                onClick = { onSpeed(speed) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Surface(
                    onClick = { onMuted(!session.muted) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (session.muted) MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f) else StageDeck,
                    border = BorderStroke(
                        1.dp,
                        if (session.muted) MaterialTheme.colorScheme.secondary else StageBezelBorder.copy(alpha = 0.7f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (session.muted) StudioIcons.VolumeOff else StudioIcons.VolumeOn,
                            contentDescription = null,
                            tint = if (session.muted) MaterialTheme.colorScheme.secondary else MintPaper.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(if (session.muted) R.string.menu_unmute else R.string.menu_mute),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (session.muted) MaterialTheme.colorScheme.secondary else MintPaper.copy(alpha = 0.85f),
                            maxLines = 1,
                        )
                    }
                }
            }

            // Layout Edit + Restart Game row (with inline restart confirmation guard).
            if (confirmRestart) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StageDeck,
                    border = BorderStroke(1.dp, StudioTheme.colors.statusDanger.copy(alpha = 0.55f)),
                ) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        InlineConfirmStrip(
                            prompt = stringResource(R.string.menu_restart_confirm),
                            confirmLabel = stringResource(R.string.menu_restart_action),
                            destructive = true,
                            busy = busy,
                            onConfirm = {
                                confirmRestart = false
                                onRestart()
                            },
                            onCancel = { confirmRestart = false },
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UtilityButton(
                        icon = StudioIcons.LayoutEdit,
                        label = stringResource(R.string.layout_edit),
                        enabled = !busy,
                        onClick = {
                            clearConfirmations()
                            onEditLayout()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    UtilityButton(
                        icon = StudioIcons.Restart,
                        label = stringResource(R.string.menu_restart),
                        enabled = !busy,
                        onClick = {
                            clearConfirmations()
                            confirmRestart = true
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val quickSettingsBlock: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = StageDeck,
            border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.menu_quick_settings),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Video filter 3-way selector.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        StudioIcons.DisplayFilter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = StageBezel,
                        border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(Modifier.fillMaxWidth().padding(2.dp)) {
                            StudioSegment(
                                label = stringResource(R.string.filter_pixelated),
                                selected = settings.videoFilter == VideoFilter.PIXELATED,
                                onClick = { onVideoFilter(VideoFilter.PIXELATED) },
                                modifier = Modifier.weight(1f),
                            )
                            StudioSegment(
                                label = stringResource(R.string.filter_lcd_grid),
                                selected = settings.videoFilter == VideoFilter.LCD_GRID,
                                onClick = { onVideoFilter(VideoFilter.LCD_GRID) },
                                modifier = Modifier.weight(1f),
                            )
                            StudioSegment(
                                label = stringResource(R.string.filter_smooth),
                                selected = settings.videoFilter == VideoFilter.SMOOTH,
                                onClick = { onVideoFilter(VideoFilter.SMOOTH) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Portrait handheld shell finish toggle (portrait only).
                if (!landscape) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_deck_finish),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 72.dp),
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = StageBezel,
                            border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.6f)),
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(2.dp)) {
                                StudioSegment(
                                    label = stringResource(R.string.deck_dark_pine),
                                    selected = settings.deckFinish == DeckFinish.DARK_PINE,
                                    onClick = { onDeckFinish(DeckFinish.DARK_PINE) },
                                    modifier = Modifier.weight(1f),
                                )
                                StudioSegment(
                                    label = stringResource(R.string.deck_warm_cream),
                                    selected = settings.deckFinish == DeckFinish.WARM_CREAM,
                                    onClick = { onDeckFinish(DeckFinish.WARM_CREAM) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Vibration quick toggle.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.settings_button_vibration),
                        style = MaterialTheme.typography.bodySmall,
                        color = MintPaper,
                    )
                    Switch(
                        checked = settings.vibrationEnabled,
                        onCheckedChange = onVibrationEnabled,
                    )
                }
            }
        }
    }

    val slotsGridBlock: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        StudioIcons.SaveSlots,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.menu_slots),
                        style = MaterialTheme.typography.labelLarge,
                        color = MintPaper,
                    )
                }
                Text(
                    text = "${slots.size} / 8",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val isGba = session.platform.equals("GBA", ignoreCase = true)
            for (pair in (1..8).chunked(2)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (slot in pair) {
                        val info = slots[slot]
                        val activeConfirm = slotConfirm?.takeIf { it.first == slot }?.second
                        SlotGridCard(
                            slot = slot,
                            info = info,
                            timestamp = info?.let { shortFormatter.format(Date(it.savedAt)) },
                            busy = busy,
                            confirmAction = activeConfirm,
                            onRequestSave = {
                                clearConfirmations()
                                if (info == null) onSaveSlot(slot)
                                else slotConfirm = slot to SlotConfirmAction.OVERWRITE
                            },
                            onRequestLoad = {
                                clearConfirmations()
                                slotConfirm = slot to SlotConfirmAction.LOAD
                            },
                            onConfirmAction = {
                                val action = activeConfirm
                                slotConfirm = null
                                when (action) {
                                    SlotConfirmAction.OVERWRITE -> onSaveSlot(slot)
                                    SlotConfirmAction.LOAD -> onLoadSlot(slot)
                                    null -> Unit
                                }
                            },
                            onCancelConfirm = { slotConfirm = null },
                            onSync = if (isGba) {
                                {
                                    clearConfirmations()
                                    onSyncSlot(slot)
                                }
                            } else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    val noticeBannerBlock: @Composable () -> Unit = {
        if (notice != null && noticeLabel != null) {
            val studioColors = StudioTheme.colors
            val tint = when (notice.kind) {
                NoticeKind.ERROR -> studioColors.statusDanger
                NoticeKind.SUCCESS -> studioColors.statusRunning
                NoticeKind.INFO -> MaterialTheme.colorScheme.primary
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = tint.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = noticeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = tint,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }
    }

    val footerBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onResume,
                enabled = !busy,
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(StudioIcons.Play, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.menu_resume), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            OutlinedButton(
                onClick = onExit,
                enabled = !busy,
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, StageBezelBorder),
            ) {
                Text(
                    stringResource(R.string.menu_library),
                    color = MintPaper,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD9070A08)),
        contentAlignment = if (landscape) Alignment.Center else Alignment.BottomCenter,
    ) {
        if (landscape) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .widthIn(max = 780.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f),
                shape = RoundedCornerShape(20.dp),
                color = StageBezel,
                border = BorderStroke(1.dp, StageBezelBorder),
                tonalElevation = 8.dp,
            ) {
                Row(Modifier.fillMaxSize().padding(14.dp)) {
                    // Left column: Header + Quick Actions + Quick Settings + Sticky Footer.
                    Column(
                        modifier = Modifier.weight(0.46f).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        headerBlock()
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            quickActionBlock()
                            quickSettingsBlock()
                        }
                        if (notice != null && noticeLabel != null) {
                            Spacer(Modifier.height(6.dp))
                            noticeBannerBlock()
                        }
                        Spacer(Modifier.height(10.dp))
                        footerBlock()
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(StageBezelBorder.copy(alpha = 0.75f)),
                    )
                    Spacer(Modifier.width(12.dp))
                    // Right column: All 8 save slots immediately accessible in a 2x4 grid.
                    Column(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        slotsGridBlock()
                    }
                }
            }
        } else {
            // Portrait: anchored bottom Pocket Studio Command Sheet.
            Surface(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .heightIn(max = 680.dp),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = StageBezel,
                border = BorderStroke(1.dp, StageBezelBorder),
                tonalElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    // Subtle handle indicator.
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(StageBezelBorder),
                    )
                    Spacer(Modifier.height(10.dp))
                    headerBlock()
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        quickActionBlock()
                        quickSettingsBlock()
                        StudioHairlineDivider()
                        slotsGridBlock()
                    }
                    if (notice != null && noticeLabel != null) {
                        Spacer(Modifier.height(8.dp))
                        noticeBannerBlock()
                    }
                    Spacer(Modifier.height(12.dp))
                    footerBlock()
                }
            }
        }
    }
}

@Composable
private fun SlotGridCard(
    slot: Int,
    info: SlotInfo?,
    timestamp: String?,
    busy: Boolean,
    confirmAction: SlotConfirmAction?,
    onRequestSave: () -> Unit,
    onRequestLoad: () -> Unit,
    onConfirmAction: () -> Unit,
    onCancelConfirm: () -> Unit,
    onSync: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val studioColors = StudioTheme.colors
    val borderColor = when (confirmAction) {
        SlotConfirmAction.OVERWRITE -> studioColors.statusPaused.copy(alpha = 0.78f)
        SlotConfirmAction.LOAD -> MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
        null -> StageBezelBorder.copy(alpha = 0.70f)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = StageDeck,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (confirmAction != null) {
                val prompt = when (confirmAction) {
                    SlotConfirmAction.OVERWRITE -> stringResource(R.string.menu_inline_overwrite, slot)
                    SlotConfirmAction.LOAD -> stringResource(R.string.menu_inline_load, slot)
                }
                val confirmLabel = when (confirmAction) {
                    SlotConfirmAction.OVERWRITE -> stringResource(R.string.menu_overwrite_action)
                    SlotConfirmAction.LOAD -> stringResource(R.string.menu_slot_load)
                }
                InlineConfirmStrip(
                    prompt = prompt,
                    confirmLabel = confirmLabel,
                    destructive = confirmAction == SlotConfirmAction.OVERWRITE,
                    busy = busy,
                    onConfirm = onConfirmAction,
                    onCancel = onCancelConfirm,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (info != null) studioColors.statusRunning
                                    else StageBezelBorder,
                                ),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.menu_slot, slot),
                                style = MaterialTheme.typography.labelLarge,
                                color = MintPaper,
                                maxLines = 1,
                            )
                            Text(
                                text = timestamp ?: stringResource(R.string.menu_slot_empty),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (onSync != null) {
                        IconButton(
                            onClick = onSync,
                            enabled = !busy,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = StudioIcons.SyncQr,
                                contentDescription = stringResource(R.string.state_sync_action),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        onClick = onRequestSave,
                        enabled = !busy,
                        modifier = Modifier.weight(1f).height(30.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = StageButtonFace,
                        border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.7f)),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.menu_slot_save),
                                style = MaterialTheme.typography.labelMedium,
                                color = MintPaper,
                                maxLines = 1,
                            )
                        }
                    }
                    Surface(
                        onClick = onRequestLoad,
                        enabled = info != null && !busy,
                        modifier = Modifier.weight(1f).height(30.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = if (info != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else StageBezel,
                        border = BorderStroke(
                            1.dp,
                            if (info != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
                            else StageBezelBorder.copy(alpha = 0.35f),
                        ),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.menu_slot_load),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (info != null) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineConfirmStrip(
    prompt: String,
    confirmLabel: String,
    destructive: Boolean,
    busy: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val studioColors = StudioTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = prompt,
            style = MaterialTheme.typography.labelMedium,
            color = if (destructive) studioColors.statusPaused else MintPaper,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                onClick = onConfirm,
                enabled = !busy,
                shape = RoundedCornerShape(8.dp),
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = studioColors.terracotta,
                        contentColor = Color.White,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f).height(32.dp),
            ) {
                Text(confirmLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            TextButton(
                onClick = onCancel,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CompactActionPill(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    accent: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = when {
            !enabled -> StageBezel
            accent -> MaterialTheme.colorScheme.primary
            else -> StageButtonFace
        },
        border = if (!accent) BorderStroke(1.dp, StageBezelBorder.copy(alpha = if (enabled) 0.75f else 0.35f)) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    accent -> MaterialTheme.colorScheme.onPrimary
                    else -> MintPaper
                },
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    accent -> MaterialTheme.colorScheme.onPrimary
                    else -> MintPaper
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun UtilityButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(10.dp),
        color = StageButtonFace,
        border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.8f)),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MintPaper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StudioSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(7.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
