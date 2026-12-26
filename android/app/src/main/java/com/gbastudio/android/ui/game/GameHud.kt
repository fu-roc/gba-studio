package com.gbastudio.android.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbastudio.android.R
import com.gbastudio.android.ui.theme.DeckPalette
import com.gbastudio.android.ui.theme.MintPaper
import com.gbastudio.android.ui.theme.PlatformBadge
import com.gbastudio.android.ui.theme.StageBezel
import com.gbastudio.android.ui.theme.StageBezelBorder
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioTheme
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Top-level in-game HUD dispatcher:
 * - Portrait: slim 44dp top status bezel integrated cleanly above the recessed LCD housing.
 * - Landscape: collision-free dock positioned strictly inside [StageGeometry.hudDock]
 *   (compact 2x2 cluster in the left side rail when `sideRailMode == true`, or slim top-center
 *   capsule between L and R on narrower 16:9 screens).
 */
@Composable
fun GameHud(
    geometry: StageGeometry,
    deckPalette: DeckPalette,
    landscape: Boolean,
    title: String,
    platform: String,
    speed: Int,
    muted: Boolean,
    busy: Boolean,
    onOpenMenu: () -> Unit,
    onQuickSave: () -> Unit,
    onCycleSpeed: () -> Unit,
    onTurboHoldChanged: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!landscape) {
        PortraitTopStatusBar(
            heightDp = geometry.topBarHeightDp,
            deckPalette = deckPalette,
            title = title,
            platform = platform,
            speed = speed,
            muted = muted,
            busy = busy,
            onOpenMenu = onOpenMenu,
            onQuickSave = onQuickSave,
            onCycleSpeed = onCycleSpeed,
            onTurboHoldChanged = onTurboHoldChanged,
            onToggleMute = onToggleMute,
            modifier = modifier,
        )
    } else {
        LandscapeHudDock(
            hudDock = geometry.hudDock,
            gridLayout = geometry.sideRailMode && geometry.hudDock.height >= 64f,
            speed = speed,
            muted = muted,
            busy = busy,
            onOpenMenu = onOpenMenu,
            onQuickSave = onQuickSave,
            onCycleSpeed = onCycleSpeed,
            onTurboHoldChanged = onTurboHoldChanged,
            onToggleMute = onToggleMute,
            modifier = modifier,
        )
    }
}

@Composable
private fun PortraitTopStatusBar(
    heightDp: Float,
    deckPalette: DeckPalette,
    title: String,
    platform: String,
    speed: Int,
    muted: Boolean,
    busy: Boolean,
    onOpenMenu: () -> Unit,
    onQuickSave: () -> Unit,
    onCycleSpeed: () -> Unit,
    onTurboHoldChanged: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .background(deckPalette.statusStripBg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            HudIconAction(
                icon = StudioIcons.Pause,
                contentDescription = stringResource(R.string.menu_open),
                active = false,
                onClick = onOpenMenu,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MintPaper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            PlatformBadge(platform = platform)
            Spacer(Modifier.width(2.dp))
            HudIconAction(
                icon = StudioIcons.QuickSave,
                contentDescription = stringResource(R.string.hud_quick_save),
                active = false,
                enabled = !busy,
                onClick = onQuickSave,
            )
            HudSpeedTurboChip(
                speed = speed,
                onCycleSpeed = onCycleSpeed,
                onTurboHoldChanged = onTurboHoldChanged,
            )
            HudIconAction(
                icon = if (muted) StudioIcons.VolumeOff else StudioIcons.VolumeOn,
                contentDescription = stringResource(R.string.hud_mute_toggle),
                active = muted,
                onClick = onToggleMute,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(deckPalette.bezelBorder.copy(alpha = 0.65f)),
        )
    }
}

@Composable
private fun LandscapeHudDock(
    hudDock: LayoutBounds,
    gridLayout: Boolean,
    speed: Int,
    muted: Boolean,
    busy: Boolean,
    onOpenMenu: () -> Unit,
    onQuickSave: () -> Unit,
    onCycleSpeed: () -> Unit,
    onTurboHoldChanged: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockModifier = modifier
        .offset(x = hudDock.left.dp, y = hudDock.top.dp)
        .size(width = hudDock.width.dp, height = hudDock.height.dp)

    if (gridLayout) {
        Surface(
            modifier = dockModifier,
            shape = RoundedCornerShape(12.dp),
            color = StageBezel.copy(alpha = 0.84f),
            border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.85f)),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LandscapeGridCell(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        active = false,
                        contentDescription = stringResource(R.string.menu_open),
                        onClick = onOpenMenu,
                    ) {
                        Icon(StudioIcons.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    LandscapeGridCell(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        active = false,
                        enabled = !busy,
                        contentDescription = stringResource(R.string.hud_quick_save),
                        onClick = onQuickSave,
                    ) {
                        Icon(StudioIcons.QuickSave, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HudSpeedTurboCell(
                        speed = speed,
                        onCycleSpeed = onCycleSpeed,
                        onTurboHoldChanged = onTurboHoldChanged,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    LandscapeGridCell(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        active = muted,
                        contentDescription = stringResource(R.string.hud_mute_toggle),
                        onClick = onToggleMute,
                    ) {
                        Icon(
                            if (muted) StudioIcons.VolumeOff else StudioIcons.VolumeOn,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    } else {
        Surface(
            modifier = dockModifier,
            shape = CircleShape,
            color = StageBezel.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, StageBezelBorder.copy(alpha = 0.85f)),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                HudIconAction(
                    icon = StudioIcons.Pause,
                    contentDescription = stringResource(R.string.menu_open),
                    active = false,
                    onClick = onOpenMenu,
                )
                HudIconAction(
                    icon = StudioIcons.QuickSave,
                    contentDescription = stringResource(R.string.hud_quick_save),
                    active = false,
                    enabled = !busy,
                    onClick = onQuickSave,
                )
                HudSpeedTurboChip(
                    speed = speed,
                    onCycleSpeed = onCycleSpeed,
                    onTurboHoldChanged = onTurboHoldChanged,
                )
                HudIconAction(
                    icon = if (muted) StudioIcons.VolumeOff else StudioIcons.VolumeOn,
                    contentDescription = stringResource(R.string.hud_mute_toggle),
                    active = muted,
                    onClick = onToggleMute,
                )
            }
        }
    }
}

@Composable
private fun HudIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val activeTint = MaterialTheme.colorScheme.secondary
    val bgColor = if (active) activeTint.copy(alpha = 0.22f) else Color.Transparent
    val fgColor = when {
        !enabled -> MintPaper.copy(alpha = 0.35f)
        active -> activeTint
        else -> MintPaper.copy(alpha = 0.86f)
    }

    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun LandscapeGridCell(
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val activeTint = MaterialTheme.colorScheme.secondary
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
        shape = RoundedCornerShape(8.dp),
        color = if (active) activeTint.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
        contentColor = if (active) activeTint else MintPaper.copy(alpha = 0.88f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

/**
 * Tap to cycle speed (`1× -> 2× -> 4× -> 1×`); press and hold (>220ms) for momentary turbo boost
 * that restores the previous speed upon release.
 */
@Composable
private fun HudSpeedTurboChip(
    speed: Int,
    onCycleSpeed: () -> Unit,
    onTurboHoldChanged: (Boolean) -> Unit,
) {
    var turboHeld by remember { mutableStateOf(false) }
    val fast = speed > 1 || turboHeld
    val activeColor = MaterialTheme.colorScheme.secondary
    val desc = "${stringResource(R.string.hud_speed_toggle)} · ${stringResource(R.string.hud_turbo_hold)}"

    Surface(
        modifier = Modifier
            .height(30.dp)
            .speedTurboGesture(
                onTap = onCycleSpeed,
                onTurboChanged = { active ->
                    turboHeld = active
                    onTurboHoldChanged(active)
                },
            )
            .semantics {
                contentDescription = desc
                role = Role.Button
            },
        shape = RoundedCornerShape(8.dp),
        color = if (fast) activeColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f),
        border = BorderStroke(
            1.dp,
            if (fast) activeColor.copy(alpha = 0.72f) else StageBezelBorder.copy(alpha = 0.6f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = StudioIcons.FastForward,
                contentDescription = null,
                tint = if (fast) activeColor else MintPaper.copy(alpha = 0.78f),
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "${speed}×",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (fast) activeColor else MintPaper.copy(alpha = 0.88f),
            )
        }
    }
}

@Composable
private fun HudSpeedTurboCell(
    speed: Int,
    onCycleSpeed: () -> Unit,
    onTurboHoldChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var turboHeld by remember { mutableStateOf(false) }
    val fast = speed > 1 || turboHeld
    val activeColor = MaterialTheme.colorScheme.secondary
    val desc = "${stringResource(R.string.hud_speed_toggle)} · ${stringResource(R.string.hud_turbo_hold)}"

    Surface(
        modifier = modifier
            .speedTurboGesture(
                onTap = onCycleSpeed,
                onTurboChanged = { active ->
                    turboHeld = active
                    onTurboHoldChanged(active)
                },
            )
            .semantics {
                contentDescription = desc
                role = Role.Button
            },
        shape = RoundedCornerShape(8.dp),
        color = if (fast) activeColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
        border = if (fast) BorderStroke(1.dp, activeColor.copy(alpha = 0.65f)) else null,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "${speed}×",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                fontWeight = FontWeight.Bold,
                color = if (fast) activeColor else MintPaper.copy(alpha = 0.88f),
            )
        }
    }
}

@Composable
private fun Modifier.speedTurboGesture(
    onTap: () -> Unit,
    onTurboChanged: (Boolean) -> Unit,
): Modifier {
    val latestTap by rememberUpdatedState(onTap)
    val latestTurbo by rememberUpdatedState(onTurboChanged)
    return this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            var turboActivated = false
            try {
                // Wait up to 220ms for an early release (quick tap); otherwise activate momentary turbo.
                val releasedQuickly = withTimeoutOrNull(220L) {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) return@withTimeoutOrNull true
                    }
                }
                if (releasedQuickly == true) {
                    latestTap()
                } else {
                    turboActivated = true
                    latestTurbo(true)
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            } finally {
                if (turboActivated) {
                    latestTurbo(false)
                }
            }
        }
    }
}

/** Subtle dismissible/tappable pill shown when physical gamepad auto-hides virtual controls. */
@Composable
fun GamepadConnectedPill(
    compact: Boolean,
    onShowTouchControls: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onShowTouchControls,
        modifier = modifier,
        shape = CircleShape,
        color = StageBezel.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, StageBezelBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = StudioIcons.Gamepad,
                contentDescription = null,
                tint = StudioTheme.colors.statusRunning,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(
                    if (compact) R.string.gamepad_show_touch else R.string.gamepad_connected_banner,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MintPaper.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Crisp floating studio status toast with semantic status indicator dot. */
@Composable
fun GameNoticeToast(
    notice: GameNotice,
    text: String,
    modifier: Modifier = Modifier,
) {
    val studioColors = StudioTheme.colors
    val dotColor = when (notice.kind) {
        NoticeKind.SUCCESS -> studioColors.statusRunning
        NoticeKind.ERROR -> studioColors.statusDanger
        NoticeKind.INFO -> MaterialTheme.colorScheme.primary
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = StageBezel.copy(alpha = 0.94f),
        border = BorderStroke(
            1.dp,
            if (notice.kind == NoticeKind.ERROR) studioColors.statusDanger.copy(alpha = 0.55f)
            else StageBezelBorder,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MintPaper,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
