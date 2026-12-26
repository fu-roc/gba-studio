package com.gbastudio.android.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbastudio.android.R
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.GameSaveSummary
import com.gbastudio.android.ui.theme.PlatformBadge
import com.gbastudio.android.ui.theme.StudioHairlineDivider
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioSurfaceCard
import com.gbastudio.android.ui.theme.StudioTheme

/**
 * Editorial cartridge grid card: unobstructed artwork plate above a crisp metadata
 * footer with save status micro-badges and touch-safe 48dp Star & More actions.
 */
@Composable
fun GameGridCard(
    game: Game,
    subtitle: String,
    saveSummary: GameSaveSummary?,
    actionsEnabled: Boolean,
    onOpen: (Game) -> Unit,
    onToggleFavorite: (Game) -> Unit,
    onOpenActions: (Game) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = cleanGameTitle(game.displayName)
    val studio = StudioTheme.colors

    StudioSurfaceCard(
        onClick = { onOpen(game) },
        enabled = actionsEnabled,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        borderColor = studio.borderSubtle,
    ) {
        Box(Modifier.fillMaxWidth()) {
            GameArtwork(
                sha256 = game.sha256,
                title = title,
                platform = game.platform,
                corner = 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.62f),
            )
            PlatformBadge(
                platform = game.platform,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
            )
        }
        StudioHairlineDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (saveSummary != null && saveSummary.hasAnySave()) {
                Spacer(Modifier.height(6.dp))
                SaveSummaryBadges(saveSummary = saveSummary)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onToggleFavorite(game) },
                enabled = actionsEnabled,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (game.isFavorite) StudioIcons.StarFilled else StudioIcons.StarOutline,
                    contentDescription = stringResource(
                        if (game.isFavorite) R.string.library_favorite_remove else R.string.library_favorite_add,
                    ),
                    tint = if (game.isFavorite) studio.starGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = { onOpenActions(game) },
                enabled = actionsEnabled,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = StudioIcons.MoreVert,
                    contentDescription = stringResource(R.string.action_more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Compact desktop-inspired list row for fast scanning of larger ROM shelves,
 * keeping 48dp Star and More controls cleanly outside the title tap target.
 */
@Composable
fun GameListRow(
    game: Game,
    subtitle: String,
    saveSummary: GameSaveSummary?,
    actionsEnabled: Boolean,
    onOpen: (Game) -> Unit,
    onToggleFavorite: (Game) -> Unit,
    onOpenActions: (Game) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = cleanGameTitle(game.displayName)
    val studio = StudioTheme.colors

    StudioSurfaceCard(
        onClick = { onOpen(game) },
        enabled = actionsEnabled,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        borderColor = studio.borderSubtle,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompactCartridgeIcon(
                sha256 = game.sha256,
                title = title,
                platform = game.platform,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PlatformBadge(platform = game.platform)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (saveSummary != null && saveSummary.hasAnySave()) {
                    Spacer(Modifier.height(5.dp))
                    SaveSummaryBadges(saveSummary = saveSummary)
                }
            }
            IconButton(
                onClick = { onToggleFavorite(game) },
                enabled = actionsEnabled,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (game.isFavorite) StudioIcons.StarFilled else StudioIcons.StarOutline,
                    contentDescription = stringResource(
                        if (game.isFavorite) R.string.library_favorite_remove else R.string.library_favorite_add,
                    ),
                    tint = if (game.isFavorite) studio.starGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = { onOpenActions(game) },
                enabled = actionsEnabled,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = StudioIcons.MoreVert,
                    contentDescription = stringResource(R.string.action_more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SaveSummaryBadges(
    saveSummary: GameSaveSummary,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (saveSummary.hasBatterySave) {
            SaveMicroBadge(
                label = stringResource(R.string.library_badge_battery),
                accent = true,
            )
        }
        if (saveSummary.stateCount > 0) {
            SaveMicroBadge(
                label = stringResource(R.string.library_badge_states, saveSummary.stateCount),
                accent = false,
            )
        }
        if (saveSummary.hasQuickState) {
            SaveMicroBadge(
                label = stringResource(R.string.library_badge_quick),
                accent = false,
            )
        }
    }
}

@Composable
private fun SaveMicroBadge(
    label: String,
    accent: Boolean,
) {
    val studio = StudioTheme.colors
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else studio.mutedSurface,
        border = BorderStroke(
            1.dp,
            if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else studio.borderSubtle,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

internal fun GameSaveSummary.hasAnySave(): Boolean =
    hasBatterySave || stateCount > 0 || hasQuickState
