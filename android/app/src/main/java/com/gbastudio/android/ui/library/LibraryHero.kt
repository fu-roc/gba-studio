package com.gbastudio.android.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbastudio.android.R
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.GameSaveSummary
import com.gbastudio.android.ui.theme.Forest
import com.gbastudio.android.ui.theme.PaperSurface
import com.gbastudio.android.ui.theme.PlatformBadge
import com.gbastudio.android.ui.theme.StudioHandheldArtwork
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioTheme

/**
 * Signature editorial hero card echoing desktop `.library-hero`:
 * celadon-sage gradient surface, bespoke cream-and-forest handheld artwork,
 * and one primary Forest CTA for the active/featured game.
 */
@Composable
fun LibraryHero(
    game: Game,
    saveSummary: GameSaveSummary?,
    lastPlayedLabel: String,
    onOpenGame: (Game) -> Unit,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f,
) {
    val studio = StudioTheme.colors
    val hasPlayed = game.lastPlayedAt != null
    val title = cleanGameTitle(game.displayName)
    val heroGradient = Brush.linearGradient(listOf(studio.heroStart, studio.heroEnd))

    Surface(
        onClick = { onOpenGame(game) },
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, studio.heroBorder),
        tonalElevation = 0.dp,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroGradient)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            val wide = maxWidth >= 480.dp
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Column(Modifier.weight(1.15f)) {
                        HeroMetaHeader(
                            hasPlayed = hasPlayed,
                            platform = game.platform,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = studio.heroTitle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = heroMetaLine(lastPlayedLabel, saveSummary),
                            style = MaterialTheme.typography.bodySmall,
                            color = studio.heroBody,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(14.dp))
                        HeroPrimaryCta(
                            label = stringResource(
                                if (hasPlayed) R.string.library_continue else R.string.library_play_now,
                            ),
                            onClick = { onOpenGame(game) },
                            darkTheme = darkTheme,
                        )
                    }
                    StudioHandheldArtwork(
                        modifier = Modifier
                            .weight(0.85f)
                            .height(132.dp),
                        darkTheme = darkTheme,
                    )
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            HeroMetaHeader(
                                hasPlayed = hasPlayed,
                                platform = game.platform,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = studio.heroTitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = heroMetaLine(lastPlayedLabel, saveSummary),
                                style = MaterialTheme.typography.bodySmall,
                                color = studio.heroBody,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StudioHandheldArtwork(
                            modifier = Modifier.size(width = 128.dp, height = 82.dp),
                            darkTheme = darkTheme,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    HeroPrimaryCta(
                        label = stringResource(
                            if (hasPlayed) R.string.library_continue else R.string.library_play_now,
                        ),
                        onClick = { onOpenGame(game) },
                        darkTheme = darkTheme,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * Welcoming empty-shelf hero shown when no ROMs have been imported yet.
 */
@Composable
fun EmptyLibraryHero(
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f,
) {
    val studio = StudioTheme.colors
    val heroGradient = Brush.linearGradient(listOf(studio.heroStart, studio.heroEnd))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, studio.heroBorder),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(heroGradient)
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StudioHandheldArtwork(
                    modifier = Modifier.size(width = 214.dp, height = 126.dp),
                    darkTheme = darkTheme,
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.library_empty_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = studio.heroTitle,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.library_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = studio.heroBody,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onImport,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (darkTheme) MaterialTheme.colorScheme.primary else Forest,
                        contentColor = if (darkTheme) MaterialTheme.colorScheme.onPrimary else PaperSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = StudioIcons.ImportRom,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.library_import),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.library_formats),
                    style = MaterialTheme.typography.labelSmall,
                    color = studio.heroBody.copy(alpha = 0.78f),
                )
            }
        }
    }
}

@Composable
private fun HeroMetaHeader(
    hasPlayed: Boolean,
    platform: String,
) {
    val studio = StudioTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(
                if (hasPlayed) R.string.library_hero_continue_label else R.string.library_hero_ready,
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = studio.heroBody,
        )
        PlatformBadge(platform = platform)
    }
}

@Composable
private fun HeroPrimaryCta(
    label: String,
    onClick: () -> Unit,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (darkTheme) MaterialTheme.colorScheme.primary else Forest,
            contentColor = if (darkTheme) MaterialTheme.colorScheme.onPrimary else PaperSurface,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = StudioIcons.Play,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun heroMetaLine(
    lastPlayedLabel: String,
    summary: GameSaveSummary?,
): String {
    if (summary == null) return lastPlayedLabel
    val parts = mutableListOf(lastPlayedLabel)
    if (summary.hasBatterySave) parts += stringResource(R.string.library_badge_battery)
    if (summary.stateCount > 0) parts += stringResource(R.string.library_badge_states, summary.stateCount)
    if (summary.hasQuickState) parts += stringResource(R.string.library_badge_quick)
    return parts.joinToString(" · ")
}
