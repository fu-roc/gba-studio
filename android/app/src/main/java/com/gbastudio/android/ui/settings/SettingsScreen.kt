package com.gbastudio.android.ui.settings

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbastudio.android.BuildConfig
import com.gbastudio.android.LocaleManager
import com.gbastudio.android.R
import com.gbastudio.android.data.AppSettings
import com.gbastudio.android.data.AppUpdateChecker
import com.gbastudio.android.data.DeckFinish
import com.gbastudio.android.data.SaveStore
import com.gbastudio.android.data.SaveSyncClient
import com.gbastudio.android.data.SettingsRepository
import com.gbastudio.android.data.StoragePaths
import com.gbastudio.android.data.StorageSummary
import com.gbastudio.android.data.UpdateCheckState
import com.gbastudio.android.data.VideoFilter
import com.gbastudio.android.ui.game.rememberConnectedGamepadName
import com.gbastudio.android.ui.theme.DarkPineDeckPalette
import com.gbastudio.android.ui.theme.Forest
import com.gbastudio.android.ui.theme.PineBg
import com.gbastudio.android.ui.theme.StageAccent
import com.gbastudio.android.ui.theme.StageBezel
import com.gbastudio.android.ui.theme.StudioBrandBadge
import com.gbastudio.android.ui.theme.StudioHairlineDivider
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioMonoStyle
import com.gbastudio.android.ui.theme.StudioSectionLabel
import com.gbastudio.android.ui.theme.StudioSurfaceCard
import com.gbastudio.android.ui.theme.StudioTheme
import com.gbastudio.android.ui.theme.Terracotta
import com.gbastudio.android.ui.theme.ThemeMode
import com.gbastudio.android.ui.theme.WarmCreamDeckPalette
import com.gbastudio.android.ui.theme.WarmCreamShell
import com.gbastudio.android.ui.update.UpdateReleaseDialog
import com.gbastudio.android.ui.update.openExternalUpdateUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    paths: StoragePaths,
    syncClient: SaveSyncClient,
    updateChecker: AppUpdateChecker,
    currentLanguage: String,
    onLanguage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appSettings by settingsRepository.settings.collectAsState()
    val updateState by updateChecker.state.collectAsState()
    val studioColors = StudioTheme.colors

    val connectedGamepad = rememberConnectedGamepadName()

    var storageSummary by remember(paths) { mutableStateOf<StorageSummary?>(null) }
    LaunchedEffect(paths) {
        storageSummary = withContext(Dispatchers.IO) {
            SaveStore.storageSummary(paths)
        }
    }

    var savedPcCode by remember(syncClient) { mutableStateOf(syncClient.savedCode()) }
    LaunchedEffect(syncClient) {
        savedPcCode = syncClient.savedCode()
    }

    var showLicensesDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by rememberSaveable { mutableStateOf(false) }
    var browserOpenError by remember { mutableStateOf(false) }

    val triggerManualUpdateCheck: () -> Unit = {
        browserOpenError = false
        scope.launch {
            val result = updateChecker.checkForUpdates(silent = false)
            if (result is UpdateCheckState.Available) {
                showUpdateDialog = true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = StudioIcons.Back,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            // 1. Appearance & Language
            SettingsGroupHeader(stringResource(R.string.settings_section_appearance))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = stringResource(R.string.settings_theme),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(10.dp))
                    StudioSegmentedSelector(
                        options = listOf(
                            SegmentOption(ThemeMode.SYSTEM, stringResource(R.string.theme_system)),
                            SegmentOption(ThemeMode.LIGHT, stringResource(R.string.theme_light)),
                            SegmentOption(ThemeMode.DARK, stringResource(R.string.theme_dark)),
                        ),
                        selectedValue = appSettings.themeMode,
                        onSelect = settingsRepository::setThemeMode,
                    )
                }
                StudioHairlineDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = stringResource(R.string.settings_language),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(10.dp))
                    StudioSegmentedSelector(
                        options = listOf(
                            SegmentOption(LocaleManager.SYSTEM, stringResource(R.string.language_system)),
                            SegmentOption(LocaleManager.CHINESE, stringResource(R.string.language_zh)),
                            SegmentOption(LocaleManager.ENGLISH, stringResource(R.string.language_en)),
                        ),
                        selectedValue = currentLanguage,
                        onSelect = { tag ->
                            if (tag != currentLanguage) onLanguage(tag)
                        },
                    )
                }
            }

            // 2. Display & Handheld
            SettingsGroupHeader(stringResource(R.string.settings_section_display))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = StudioIcons.DisplayFilter,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.settings_video_filter),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VideoFilterCard(
                            filter = VideoFilter.PIXELATED,
                            label = stringResource(R.string.filter_pixelated),
                            selected = appSettings.videoFilter == VideoFilter.PIXELATED,
                            onClick = { settingsRepository.setVideoFilter(VideoFilter.PIXELATED) },
                            modifier = Modifier.weight(1f),
                        )
                        VideoFilterCard(
                            filter = VideoFilter.LCD_GRID,
                            label = stringResource(R.string.filter_lcd_grid),
                            selected = appSettings.videoFilter == VideoFilter.LCD_GRID,
                            onClick = { settingsRepository.setVideoFilter(VideoFilter.LCD_GRID) },
                            modifier = Modifier.weight(1f),
                        )
                        VideoFilterCard(
                            filter = VideoFilter.SMOOTH,
                            label = stringResource(R.string.filter_smooth),
                            selected = appSettings.videoFilter == VideoFilter.SMOOTH,
                            onClick = { settingsRepository.setVideoFilter(VideoFilter.SMOOTH) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                StudioHairlineDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = stringResource(R.string.settings_deck_finish),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DeckFinishCard(
                            finish = DeckFinish.DARK_PINE,
                            label = stringResource(R.string.deck_dark_pine),
                            selected = appSettings.deckFinish == DeckFinish.DARK_PINE,
                            onClick = { settingsRepository.setDeckFinish(DeckFinish.DARK_PINE) },
                            modifier = Modifier.weight(1f),
                        )
                        DeckFinishCard(
                            finish = DeckFinish.WARM_CREAM,
                            label = stringResource(R.string.deck_warm_cream),
                            selected = appSettings.deckFinish == DeckFinish.WARM_CREAM,
                            onClick = { settingsRepository.setDeckFinish(DeckFinish.WARM_CREAM) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 3. Controls & Haptics
            SettingsGroupHeader(stringResource(R.string.settings_section_controls))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_button_vibration),
                    summary = stringResource(R.string.settings_button_vibration_summary),
                    checked = appSettings.vibrationEnabled,
                    onCheckedChange = settingsRepository::setVibrationEnabled,
                )
                StudioHairlineDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_ab_combo),
                    summary = stringResource(R.string.settings_ab_combo_summary),
                    checked = appSettings.abComboEnabled,
                    onCheckedChange = settingsRepository::setAbComboEnabled,
                )
                StudioHairlineDivider()
                SettingsSliderRow(
                    label = stringResource(R.string.settings_control_opacity),
                    value = appSettings.defaultControlOpacity,
                    valueRange = AppSettings.MIN_CONTROL_OPACITY..AppSettings.MAX_CONTROL_OPACITY,
                    valueText = "${(appSettings.defaultControlOpacity * 100).roundToInt()}%",
                    onValueChange = settingsRepository::setDefaultControlOpacity,
                )
            }

            // 4. Controller
            SettingsGroupHeader(stringResource(R.string.settings_section_gamepad))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                GamepadStatusRow(connectedName = connectedGamepad)
                StudioHairlineDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_hide_touch),
                    summary = stringResource(R.string.settings_auto_hide_touch_summary),
                    checked = appSettings.autoHideControlsOnGamepad,
                    onCheckedChange = settingsRepository::setAutoHideControlsOnGamepad,
                )
            }

            // 5. Audio & Speed
            SettingsGroupHeader(stringResource(R.string.settings_section_audio))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                SettingsSliderRow(
                    label = stringResource(R.string.settings_fast_forward_volume),
                    value = appSettings.fastForwardVolume,
                    valueRange = 0f..1f,
                    valueText = "${(appSettings.fastForwardVolume * 100).roundToInt()}%",
                    onValueChange = settingsRepository::setFastForwardVolume,
                )
                StudioHairlineDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_mute_high_speed),
                    summary = null,
                    checked = appSettings.muteAtHighSpeed,
                    onCheckedChange = settingsRepository::setMuteAtHighSpeed,
                )
            }

            // 6. Storage & Sync
            SettingsGroupHeader(stringResource(R.string.settings_section_storage))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                // Storage summary row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SettingsLeadingBadge(
                        icon = StudioIcons.Folder,
                        containerColor = studioColors.mutedSurface,
                        iconTint = MaterialTheme.colorScheme.primary,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        val summary = storageSummary
                        if (summary != null) {
                            Text(
                                text = stringResource(
                                    R.string.settings_storage_roms,
                                    summary.romCount,
                                    Formatter.formatShortFileSize(context, summary.romBytes),
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(
                                    R.string.settings_storage_saves,
                                    Formatter.formatShortFileSize(context, summary.saveBytes),
                                ),
                                style = StudioMonoStyle.copy(fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .width(132.dp)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(studioColors.mutedSurface),
                            )
                            Box(
                                modifier = Modifier
                                    .width(96.dp)
                                    .height(13.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(studioColors.mutedSurface),
                            )
                        }
                    }
                }
                StudioHairlineDivider()
                // Saved PC pairing row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val hasSavedPc = savedPcCode.isNotBlank()
                    SettingsLeadingBadge(
                        icon = StudioIcons.SyncQr,
                        containerColor = if (hasSavedPc) studioColors.gbaContainer else studioColors.mutedSurface,
                        iconTint = if (hasSavedPc) studioColors.gbaOnContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_saved_pc),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        if (hasSavedPc) {
                            Text(
                                text = savedPcCode,
                                style = StudioMonoStyle.copy(fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.settings_saved_pc_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (hasSavedPc) {
                        OutlinedButton(
                            onClick = {
                                syncClient.clearSavedCode()
                                savedPcCode = ""
                            },
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, studioColors.statusDanger.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = studioColors.statusDanger,
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 40.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_clear_pc),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            // 7. Updates
            SettingsGroupHeader(stringResource(R.string.settings_section_updates))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_check_updates_startup),
                    summary = stringResource(R.string.settings_check_updates_startup_summary),
                    checked = appSettings.checkUpdatesOnStartup,
                    onCheckedChange = settingsRepository::setCheckUpdatesOnStartup,
                )
                StudioHairlineDivider()
                UpdateCheckRow(
                    updateState = updateState,
                    browserOpenError = browserOpenError,
                    onCheckNow = triggerManualUpdateCheck,
                    onViewDetails = {
                        browserOpenError = false
                        showUpdateDialog = true
                    },
                )
            }

            // 8. About
            SettingsGroupHeader(stringResource(R.string.settings_section_about))
            StudioSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StudioBrandBadge(size = 44.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                                    style = StudioMonoStyle.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_about_core),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                StudioHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button) { showLicensesDialog = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.settings_licenses),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        imageVector = StudioIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }

    if (showLicensesDialog) {
        LicensesDialog(onDismiss = { showLicensesDialog = false })
    }

    val availableUpdate = updateState as? UpdateCheckState.Available
    if (showUpdateDialog && availableUpdate != null) {
        val release = availableUpdate.release
        UpdateReleaseDialog(
            currentVersion = availableUpdate.currentVersion,
            release = release,
            onDownloadApk = {
                val targetUrl = release.apkUrl ?: release.releaseUrl
                val opened = openExternalUpdateUrl(context, targetUrl)
                browserOpenError = !opened
                showUpdateDialog = false
                if (!opened) {
                    Toast.makeText(context, R.string.update_error_open_browser, Toast.LENGTH_SHORT).show()
                }
            },
            onOpenReleasePage = {
                val opened = openExternalUpdateUrl(context, release.releaseUrl)
                browserOpenError = !opened
                showUpdateDialog = false
                if (!opened) {
                    Toast.makeText(context, R.string.update_error_open_browser, Toast.LENGTH_SHORT).show()
                }
            },
            onSkipVersion = if (appSettings.dismissedUpdateVersion == release.versionName) {
                null
            } else {
                {
                    settingsRepository.setDismissedUpdateVersion(release.versionName)
                    showUpdateDialog = false
                }
            },
            onDismiss = { showUpdateDialog = false },
        )
    }
}

@Composable
private fun SettingsGroupHeader(text: String) {
    StudioSectionLabel(
        text = text,
        modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 10.dp),
    )
}

@Composable
private fun SettingsLeadingBadge(
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        border = BorderStroke(1.dp, StudioTheme.colors.borderSubtle),
        modifier = Modifier.size(40.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private data class SegmentOption<T>(val value: T, val label: String)

@Composable
private fun <T> StudioSegmentedSelector(
    options: List<SegmentOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
) {
    val studioColors = StudioTheme.colors
    Surface(
        shape = MaterialTheme.shapes.small,
        color = studioColors.mutedSurface,
        border = BorderStroke(1.dp, studioColors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (option in options) {
                val selected = option.value == selectedValue
                val segmentShape = RoundedCornerShape(7.dp)
                Surface(
                    shape = segmentShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp)
                            .clip(segmentShape)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(option.value) },
                            )
                            .padding(horizontal = 6.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoFilterCard(
    filter: VideoFilter,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val studioColors = StudioTheme.colors
    val shape = MaterialTheme.shapes.medium
    Surface(
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            studioColors.mutedSurface
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else studioColors.borderSubtle,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onClick,
                )
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VideoFilterSwatch(
                filter = filter,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = StudioIcons.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VideoFilterSwatch(
    filter: VideoFilter,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(StageBezel),
    ) {
        val w = size.width
        val h = size.height
        if (w < 1f || h < 1f) return@Canvas

        // Miniature 8x5 emerald sunset tile scene.
        val skyDark = Color(0xFF1A2B24)
        val skyMid = Color(0xFF284639)
        val sunCore = Color(0xFFF5CC74)
        val sunEdge = Color(0xFFE39B43)
        val hillBright = Color(0xFF6BB082)
        val hillMid = Color(0xFF396B4F)
        val hillDeep = Color(0xFF1F3E2D)

        when (filter) {
            VideoFilter.PIXELATED, VideoFilter.LCD_GRID -> {
                val cols = 8
                val rows = 5
                val cw = w / cols
                val ch = h / rows
                val paletteGrid = arrayOf(
                    arrayOf(skyDark, skyDark, skyMid, skyMid, skyMid, skyDark, skyDark, skyDark),
                    arrayOf(skyDark, skyMid, skyMid, sunEdge, sunCore, skyMid, skyMid, skyDark),
                    arrayOf(skyMid, hillMid, sunEdge, sunCore, sunCore, sunEdge, hillMid, skyMid),
                    arrayOf(hillMid, hillBright, hillBright, hillMid, hillMid, hillBright, hillMid, hillDeep),
                    arrayOf(hillDeep, hillMid, hillMid, hillDeep, hillDeep, hillMid, hillDeep, hillDeep),
                )
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        drawRect(
                            color = paletteGrid[r][c],
                            topLeft = Offset(c * cw, r * ch),
                            size = Size(cw + 0.5f, ch + 0.5f),
                        )
                    }
                }
                if (filter == VideoFilter.LCD_GRID) {
                    val gridColor = Color(0xFF090F0C).copy(alpha = 0.52f)
                    val lineStroke = (minOf(cw, ch) * 0.14f).coerceIn(1f, 2.2f)
                    for (c in 1 until cols) {
                        val x = c * cw
                        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = lineStroke)
                    }
                    for (r in 1 until rows) {
                        val y = r * ch
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = lineStroke)
                    }
                }
            }
            VideoFilter.SMOOTH -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(skyDark, skyMid, hillMid, hillDeep),
                    ),
                    size = size,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(sunCore, sunEdge.copy(alpha = 0.72f), Color.Transparent),
                        center = Offset(w * 0.52f, h * 0.42f),
                        radius = minOf(w, h) * 0.52f,
                    ),
                    radius = minOf(w, h) * 0.52f,
                    center = Offset(w * 0.52f, h * 0.42f),
                )
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(hillBright.copy(alpha = 0.85f), hillDeep),
                        startY = h * 0.54f,
                        endY = h * 1.1f,
                    ),
                    topLeft = Offset(-w * 0.12f, h * 0.56f),
                    size = Size(w * 0.78f, h * 0.72f),
                )
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(hillMid.copy(alpha = 0.92f), hillDeep),
                        startY = h * 0.50f,
                        endY = h * 1.1f,
                    ),
                    topLeft = Offset(w * 0.42f, h * 0.52f),
                    size = Size(w * 0.72f, h * 0.76f),
                )
            }
        }

        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

@Composable
private fun DeckFinishCard(
    finish: DeckFinish,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val studioColors = StudioTheme.colors
    val shape = MaterialTheme.shapes.medium
    val swatches = when (finish) {
        DeckFinish.DARK_PINE -> listOf(PineBg, DarkPineDeckPalette.keyFace, StageAccent)
        DeckFinish.WARM_CREAM -> listOf(WarmCreamShell, Forest, Terracotta)
    }

    Surface(
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            studioColors.mutedSurface
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else studioColors.borderSubtle,
        ),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onClick,
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DeckFinishPreviewChip(
                    finish = finish,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (swatch in swatches) {
                            Surface(
                                shape = CircleShape,
                                color = swatch,
                                border = BorderStroke(0.75.dp, studioColors.borderStrong.copy(alpha = 0.55f)),
                                modifier = Modifier.size(11.dp),
                            ) {}
                        }
                    }
                }
            }

            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = StudioIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckFinishPreviewChip(
    finish: DeckFinish,
    modifier: Modifier = Modifier,
) {
    val isWarm = finish == DeckFinish.WARM_CREAM
    val palette = if (isWarm) WarmCreamDeckPalette else DarkPineDeckPalette
    val shellFill = if (isWarm) WarmCreamShell else PineBg
    val shellBorder = if (isWarm) Color(0xFFC5BDA8) else Color(0xFF2D3C33)
    val aColor = if (isWarm) Forest else StageAccent
    val bColor = if (isWarm) Terracotta else Color(0xFFC2724A)

    Canvas(
        modifier = modifier.clip(RoundedCornerShape(10.dp)),
    ) {
        val w = size.width
        val h = size.height
        if (w < 1f || h < 1f) return@Canvas

        val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        // Handheld shell background
        drawRoundRect(
            color = shellFill,
            size = size,
            cornerRadius = corner,
        )

        // Upper recessed dark LCD bezel band
        val bezelPadH = w * 0.08f
        val bezelTop = h * 0.10f
        val bezelW = w - bezelPadH * 2f
        val bezelH = h * 0.42f
        val bezelCorner = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        drawRoundRect(
            color = StageBezel,
            topLeft = Offset(bezelPadH, bezelTop),
            size = Size(bezelW, bezelH),
            cornerRadius = bezelCorner,
        )

        // Miniature GBA screen glow inside bezel
        val lcdInset = 3.dp.toPx()
        val lcdX = bezelPadH + lcdInset
        val lcdY = bezelTop + lcdInset
        val lcdW = (bezelW - lcdInset * 2f).coerceAtLeast(1f)
        val lcdH = (bezelH - lcdInset * 2f).coerceAtLeast(1f)
        clipRect(lcdX, lcdY, lcdX + lcdW, lcdY + lcdH) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1D352B), Color(0xFF34614B), Color(0xFF1A2F26)),
                    startY = lcdY,
                    endY = lcdY + lcdH,
                ),
                topLeft = Offset(lcdX, lcdY),
                size = Size(lcdW, lcdH),
            )
            drawCircle(
                color = Color(0xFFF3C671),
                radius = lcdH * 0.24f,
                center = Offset(lcdX + lcdW * 0.5f, lcdY + lcdH * 0.48f),
            )
        }

        // Tactile control deck band below bezel
        val deckCenterY = h * 0.76f
        val dpadCx = w * 0.22f
        val armLen = h * 0.26f
        val armThick = armLen * 0.36f
        val armCorner = CornerRadius(armThick * 0.28f, armThick * 0.28f)
        drawRoundRect(
            color = palette.keyFace,
            topLeft = Offset(dpadCx - armLen / 2f, deckCenterY - armThick / 2f),
            size = Size(armLen, armThick),
            cornerRadius = armCorner,
        )
        drawRoundRect(
            color = palette.keyFace,
            topLeft = Offset(dpadCx - armThick / 2f, deckCenterY - armLen / 2f),
            size = Size(armThick, armLen),
            cornerRadius = armCorner,
        )
        drawCircle(
            color = if (isWarm) Color.Black.copy(alpha = 0.20f) else StageAccent.copy(alpha = 0.65f),
            radius = armThick * 0.24f,
            center = Offset(dpadCx, deckCenterY),
        )

        // Tiny center speaker slits
        val slitStroke = 1.4.dp.toPx()
        for (i in -1..1) {
            val sx = w * 0.50f + i * 4.dp.toPx()
            drawLine(
                color = palette.speakerSlot,
                start = Offset(sx, deckCenterY - 3.dp.toPx()),
                end = Offset(sx, deckCenterY + 3.dp.toPx()),
                strokeWidth = slitStroke,
                cap = StrokeCap.Round,
            )
        }

        // Right A & B face buttons
        val btnR = (h * 0.085f).coerceAtLeast(3.5.dp.toPx())
        drawCircle(
            color = bColor,
            radius = btnR,
            center = Offset(w * 0.72f, deckCenterY + btnR * 0.45f),
        )
        drawCircle(
            color = aColor,
            radius = btnR,
            center = Offset(w * 0.84f, deckCenterY - btnR * 0.45f),
        )

        // Outer shell border
        drawRoundRect(
            color = shellBorder,
            size = size,
            cornerRadius = corner,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            if (summary != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = valueText,
                    style = StudioMonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@Composable
private fun GamepadStatusRow(connectedName: String?) {
    val studioColors = StudioTheme.colors
    val isConnected = connectedName != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box {
            SettingsLeadingBadge(
                icon = StudioIcons.Gamepad,
                containerColor = if (isConnected) studioColors.gbaContainer else studioColors.mutedSurface,
                iconTint = if (isConnected) studioColors.gbaOnContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isConnected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(studioColors.statusRunning),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = if (connectedName != null) {
                    stringResource(R.string.settings_gamepad_connected, connectedName)
                } else {
                    stringResource(R.string.settings_gamepad_none)
                },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isConnected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isConnected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.settings_gamepad_map_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LicensesDialog(onDismiss: () -> Unit) {
    val studioColors = StudioTheme.colors
    val entries = stringResource(R.string.settings_licenses_body)
        .split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StudioBrandBadge(size = 28.dp)
                Text(
                    text = stringResource(R.string.settings_licenses_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = {
            StudioSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                shape = MaterialTheme.shapes.medium,
                containerColor = studioColors.mutedSurface,
            ) {
                entries.forEachIndexed { index, line ->
                    if (index > 0) StudioHairlineDivider()
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_close),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
}

@Composable
private fun UpdateCheckRow(
    updateState: UpdateCheckState,
    browserOpenError: Boolean,
    onCheckNow: () -> Unit,
    onViewDetails: () -> Unit,
) {
    val studioColors = StudioTheme.colors
    val isAvailable = updateState is UpdateCheckState.Available
    val isUpToDate = updateState is UpdateCheckState.UpToDate
    val isError = updateState is UpdateCheckState.Error
    val isChecking = updateState is UpdateCheckState.Checking

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box {
                SettingsLeadingBadge(
                    icon = StudioIcons.Update,
                    containerColor = when {
                        isAvailable || isUpToDate -> studioColors.gbaContainer
                        else -> studioColors.mutedSurface
                    },
                    iconTint = when {
                        isAvailable -> studioColors.gbaOnContainer
                        isUpToDate -> studioColors.statusRunning
                        isError -> studioColors.statusDanger
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
                if (isAvailable) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(1.5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isAvailable) {
                            stringResource(R.string.update_available_title)
                        } else {
                            stringResource(R.string.settings_check_updates)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isAvailable) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!isAvailable) {
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = studioColors.mutedSurface,
                            border = BorderStroke(1.dp, studioColors.borderSubtle),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                                style = StudioMonoStyle.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                when (updateState) {
                    UpdateCheckState.Idle -> Unit
                    UpdateCheckState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.update_checking),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is UpdateCheckState.UpToDate -> {
                        Text(
                            text = stringResource(R.string.update_up_to_date, updateState.currentVersion),
                            style = MaterialTheme.typography.bodySmall,
                            color = studioColors.statusRunning,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    is UpdateCheckState.Available -> {
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = studioColors.gbaContainer,
                            border = BorderStroke(1.dp, studioColors.gbaOnContainer.copy(alpha = 0.22f)),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.update_available_summary,
                                    updateState.currentVersion,
                                    updateState.release.versionName,
                                ),
                                style = StudioMonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = studioColors.gbaOnContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    is UpdateCheckState.Error -> {
                        Text(
                            text = stringResource(R.string.update_error_network),
                            style = MaterialTheme.typography.bodySmall,
                            color = studioColors.statusDanger,
                        )
                    }
                }
            }
        }

        if (!isChecking) {
            when (updateState) {
                is UpdateCheckState.Available -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onViewDetails,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = StudioIcons.Update,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.update_view_details),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        OutlinedButton(
                            onClick = onCheckNow,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, studioColors.borderStrong),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = StudioIcons.Update,
                                contentDescription = stringResource(R.string.settings_check_updates),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                is UpdateCheckState.Error -> {
                    OutlinedButton(
                        onClick = onCheckNow,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, studioColors.statusDanger.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = studioColors.statusDanger,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.update_retry),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                else -> {
                    OutlinedButton(
                        onClick = onCheckNow,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, studioColors.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = StudioIcons.Update,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_check_updates),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        if (browserOpenError) {
            Text(
                text = stringResource(R.string.update_error_open_browser),
                style = MaterialTheme.typography.bodySmall,
                color = studioColors.statusDanger,
            )
        }
    }
}
