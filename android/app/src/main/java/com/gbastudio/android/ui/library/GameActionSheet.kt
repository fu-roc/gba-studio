package com.gbastudio.android.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbastudio.android.R
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.GameSaveSummary
import com.gbastudio.android.ui.theme.PlatformBadge
import com.gbastudio.android.ui.theme.StudioHairlineDivider
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioTheme

/**
 * Studio bottom sheet replacing the cramped dropdown menu on game cards:
 * touch-safe 52dp action rows for Play, Favorite, Rename, GBA Battery Save /
 * Wi-Fi Sync, and Delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameActionSheet(
    game: Game,
    subtitle: String,
    saveSummary: GameSaveSummary?,
    actionsEnabled: Boolean,
    onDismiss: () -> Unit,
    onPlay: (Game) -> Unit,
    onToggleFavorite: (Game) -> Unit,
    onRename: (Game) -> Unit,
    onSyncBattery: (Game) -> Unit,
    onImportBattery: (Game) -> Unit,
    onExportBattery: (Game) -> Unit,
    onDelete: (Game) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val studio = StudioTheme.colors
    val title = cleanGameTitle(game.displayName)
    val isGba = game.platform.equals("GBA", ignoreCase = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            // Game summary header.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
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
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        Spacer(Modifier.height(6.dp))
                        SaveSummaryBadges(saveSummary = saveSummary)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            StudioHairlineDivider(Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.library_actions_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )

            ActionRow(
                icon = StudioIcons.Play,
                label = stringResource(R.string.library_play_now),
                enabled = actionsEnabled,
                onClick = { onDismiss(); onPlay(game) },
            )
            ActionRow(
                icon = if (game.isFavorite) StudioIcons.StarFilled else StudioIcons.StarOutline,
                iconTint = if (game.isFavorite) studio.starGold else MaterialTheme.colorScheme.onSurfaceVariant,
                label = stringResource(
                    if (game.isFavorite) R.string.library_favorite_remove else R.string.library_favorite_add,
                ),
                enabled = actionsEnabled,
                onClick = { onDismiss(); onToggleFavorite(game) },
            )
            ActionRow(
                icon = StudioIcons.Edit,
                label = stringResource(R.string.library_rename),
                enabled = actionsEnabled,
                onClick = { onDismiss(); onRename(game) },
            )

            StudioHairlineDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

            if (isGba) {
                ActionRow(
                    icon = StudioIcons.SyncQr,
                    label = stringResource(R.string.sync_title),
                    enabled = actionsEnabled,
                    onClick = { onDismiss(); onSyncBattery(game) },
                )
                ActionRow(
                    icon = StudioIcons.Download,
                    label = stringResource(R.string.battery_import),
                    enabled = actionsEnabled,
                    onClick = { onDismiss(); onImportBattery(game) },
                )
                ActionRow(
                    icon = StudioIcons.Upload,
                    label = stringResource(R.string.battery_export),
                    enabled = actionsEnabled,
                    onClick = { onDismiss(); onExportBattery(game) },
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = StudioIcons.SyncQr,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = stringResource(R.string.library_sync_gba_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            StudioHairlineDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

            ActionRow(
                icon = StudioIcons.Delete,
                iconTint = studio.statusDanger,
                label = stringResource(R.string.action_delete),
                labelColor = studio.statusDanger,
                enabled = actionsEnabled,
                onClick = { onDismiss(); onDelete(game) },
            )
        }
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (enabled) labelColor else labelColor.copy(alpha = 0.45f),
        )
    }
}
