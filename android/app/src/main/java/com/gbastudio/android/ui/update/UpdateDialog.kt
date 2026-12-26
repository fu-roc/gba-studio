package com.gbastudio.android.ui.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gbastudio.android.R
import com.gbastudio.android.data.AppUpdateChecker
import com.gbastudio.android.data.UpdateReleaseInfo
import com.gbastudio.android.ui.theme.StudioHairlineDivider
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioMonoStyle
import com.gbastudio.android.ui.theme.StudioSurfaceCard
import com.gbastudio.android.ui.theme.StudioTheme

/**
 * Pocket Studio Deck modal dialog showing an available GitHub Release for Android,
 * with version delta, scrollable release notes, safe APK download CTA, release page
 * link, and optional skip-version action. Adapts cleanly to both portrait and compact
 * landscape heights so action buttons are always reachable.
 */
@Composable
fun UpdateReleaseDialog(
    currentVersion: String,
    release: UpdateReleaseInfo,
    onDownloadApk: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onSkipVersion: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val studio = StudioTheme.colors
    val context = LocalContext.current
    val formattedSize = release.apkSizeBytes
        ?.takeIf { it > 0L }
        ?.let { Formatter.formatShortFileSize(context, it) }
    val hasApk = !release.apkUrl.isNullOrBlank()
    val notesText = release.notes.trim().ifEmpty { stringResource(R.string.update_notes_empty) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val compactHeight = maxHeight < 480.dp
            val maxCardWidth = if (compactHeight) 520.dp else 420.dp

            StudioSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxCardWidth)
                    .heightIn(max = maxHeight),
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.surface,
                borderColor = studio.borderStrong,
            ) {
                val outerModifier = if (compactHeight) {
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                }

                Column(modifier = outerModifier) {
                    UpdateDialogHeader(
                        release = release,
                        onDismiss = onDismiss,
                    )

                    Spacer(Modifier.height(if (compactHeight) 10.dp else 12.dp))

                    if (compactHeight) {
                        UpdateDialogBody(
                            currentVersion = currentVersion,
                            release = release,
                            formattedSize = formattedSize,
                            notesText = notesText,
                            compact = true,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            UpdateDialogBody(
                                currentVersion = currentVersion,
                                release = release,
                                formattedSize = formattedSize,
                                notesText = notesText,
                                compact = false,
                            )
                        }
                    }

                    Spacer(Modifier.height(if (compactHeight) 12.dp else 16.dp))

                    UpdateDialogActions(
                        hasApk = hasApk,
                        formattedSize = formattedSize,
                        compact = compactHeight,
                        onDownloadApk = onDownloadApk,
                        onOpenReleasePage = onOpenReleasePage,
                        onSkipVersion = onSkipVersion,
                        onDismiss = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateDialogHeader(
    release: UpdateReleaseInfo,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = StudioIcons.Update,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.update_available_title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (release.title.isNotBlank() && release.title != release.tagName) {
                Text(
                    text = release.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = StudioIcons.Close,
                contentDescription = stringResource(R.string.action_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun UpdateDialogBody(
    currentVersion: String,
    release: UpdateReleaseInfo,
    formattedSize: String?,
    notesText: String,
    compact: Boolean,
) {
    val studio = StudioTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
        ) {
            Text(
                text = stringResource(
                    R.string.update_available_summary,
                    currentVersion.removePrefix("v").removePrefix("V"),
                    release.versionName.removePrefix("v").removePrefix("V"),
                ),
                style = StudioMonoStyle,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        if (formattedSize != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = studio.mutedSurface,
                border = BorderStroke(1.dp, studio.borderSubtle),
            ) {
                Text(
                    text = formattedSize,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }

    Spacer(Modifier.height(if (compact) 10.dp else 14.dp))
    StudioHairlineDivider()
    Spacer(Modifier.height(if (compact) 10.dp else 12.dp))

    Text(
        text = stringResource(R.string.update_notes_title),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    StudioSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        containerColor = studio.mutedSurface,
        borderColor = studio.borderSubtle,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = notesText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun UpdateDialogActions(
    hasApk: Boolean,
    formattedSize: String?,
    compact: Boolean,
    onDownloadApk: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onSkipVersion: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val studio = StudioTheme.colors
    val primaryLabel = when {
        hasApk && formattedSize != null -> stringResource(R.string.update_download_apk_size, formattedSize)
        hasApk -> stringResource(R.string.update_download_apk)
        else -> stringResource(R.string.update_open_release)
    }

    if (compact && hasApk) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onDownloadApk,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = StudioIcons.Download,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = onOpenReleasePage,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, studio.borderStrong),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = StudioIcons.OpenExternal,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.update_open_release),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        Button(
            onClick = if (hasApk) onDownloadApk else onOpenReleasePage,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = if (hasApk) StudioIcons.Download else StudioIcons.OpenExternal,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = primaryLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (hasApk) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenReleasePage,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, studio.borderStrong),
            ) {
                Icon(
                    imageVector = StudioIcons.OpenExternal,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.update_open_release),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }

    Spacer(Modifier.height(4.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (onSkipVersion != null) {
            Arrangement.SpaceBetween
        } else {
            Arrangement.End
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onSkipVersion != null) {
            TextButton(onClick = onSkipVersion) {
                Text(
                    text = stringResource(R.string.update_skip_version),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onDismiss) {
            Text(
                text = stringResource(R.string.action_close),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/**
 * Opens an allow-listed HTTPS GitHub release or APK download URL in the system browser.
 * Returns `false` if the URL fails validation or no browser activity can handle it.
 */
fun openExternalUpdateUrl(context: Context, url: String): Boolean {
    val cleanUrl = url.trim()
    if (!AppUpdateChecker.isAllowedUpdateUrl(cleanUrl)) return false
    return try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(cleanUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}
