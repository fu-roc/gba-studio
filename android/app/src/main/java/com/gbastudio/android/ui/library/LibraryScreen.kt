package com.gbastudio.android.ui.library

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbastudio.android.R
import com.gbastudio.android.data.AppUpdateChecker
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.GameSaveSummary
import com.gbastudio.android.data.ImportFailure
import com.gbastudio.android.data.SettingsRepository
import com.gbastudio.android.data.UpdateCheckState
import com.gbastudio.android.data.UpdateReleaseInfo
import com.gbastudio.android.ui.sync.GuidedSyncBottomSheet
import com.gbastudio.android.ui.sync.SyncSheetState
import com.gbastudio.android.ui.theme.StudioBrandBadge
import com.gbastudio.android.ui.theme.StudioHairlineDivider
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioSectionLabel
import com.gbastudio.android.ui.theme.StudioSurfaceCard
import com.gbastudio.android.ui.theme.StudioTheme
import com.gbastudio.android.ui.update.UpdateReleaseDialog
import com.gbastudio.android.ui.update.openExternalUpdateUrl
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryRoute(
    viewModel: LibraryViewModel,
    updateChecker: AppUpdateChecker,
    settingsRepository: SettingsRepository,
    onOpenGame: (Game) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val games by viewModel.games.collectAsStateWithLifecycle()
    val recent by viewModel.mostRecent.collectAsStateWithLifecycle()
    val saveSummaries by viewModel.saveSummaries.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updateChecker.state.collectAsStateWithLifecycle()
    val appSettings by settingsRepository.settings.collectAsStateWithLifecycle()
    val availableUpdate = (updateState as? UpdateCheckState.Available)
        ?.takeIf { appSettings.dismissedUpdateVersion != it.release.versionName }
    var showUpdateDialog by rememberSaveable { mutableStateOf(false) }
    var externalNotice by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val browserErrorText = stringResource(R.string.update_error_open_browser)

    // Refresh save badges when returning from a game session.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSaveSummaries()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.importRoms(uris)
    }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::importBattery)
    val saveExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
        viewModel::exportBattery,
    )
    val scanPrompt = stringResource(R.string.sync_scan_prompt)
    val syncScanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::syncFromQr)
    }

    LibraryScreen(
        games = games,
        recent = recent,
        saveSummaries = saveSummaries,
        state = state,
        availableUpdate = availableUpdate?.release,
        externalNotice = externalNotice,
        onConsumeExternalNotice = { externalNotice = null },
        onOpenUpdateDialog = { showUpdateDialog = true },
        onDismissUpdate = {
            availableUpdate?.release?.versionName?.let(settingsRepository::setDismissedUpdateVersion)
        },
        onImport = { if (!state.busy && !state.importing) picker.launch(arrayOf("*/*")) },
        onOpenGame = { if (!state.busy && !state.importing) onOpenGame(it) },
        onToggleFavorite = viewModel::toggleFavorite,
        onRequestRename = viewModel::requestRename,
        onCancelRename = viewModel::cancelRename,
        onConfirmRename = viewModel::confirmRename,
        onRequestDelete = viewModel::requestDelete,
        onCancelDelete = viewModel::cancelDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onDismissMessage = viewModel::consumeMessage,
        onDismissBatchDetails = viewModel::dismissBatchDetails,
        onOpenSettings = onOpenSettings,
        onImportBattery = { game ->
            if (viewModel.selectBatteryImport(game)) savePicker.launch(arrayOf("*/*"))
        },
        onExportBattery = { game -> viewModel.requestBatteryExport(game) { saveExporter.launch(it) } },
        onSyncBattery = viewModel::openSync,
    )

    if (showUpdateDialog && availableUpdate != null) {
        val release = availableUpdate.release
        UpdateReleaseDialog(
            currentVersion = availableUpdate.currentVersion,
            release = release,
            onDownloadApk = {
                val targetUrl = release.apkUrl ?: release.releaseUrl
                if (openExternalUpdateUrl(context, targetUrl)) {
                    showUpdateDialog = false
                } else {
                    showUpdateDialog = false
                    externalNotice = browserErrorText
                }
            },
            onOpenReleasePage = {
                if (openExternalUpdateUrl(context, release.releaseUrl)) {
                    showUpdateDialog = false
                } else {
                    showUpdateDialog = false
                    externalNotice = browserErrorText
                }
            },
            onSkipVersion = {
                settingsRepository.setDismissedUpdateVersion(release.versionName)
                showUpdateDialog = false
            },
            onDismiss = { showUpdateDialog = false },
        )
    }

    state.syncGame?.let { game ->
        val sheetState = SyncSheetState(
            title = stringResource(R.string.sync_title),
            subtitle = cleanGameTitle(game.displayName),
            targetLabel = "GBA · .sav",
            busy = state.syncBusy,
            phase = state.syncPhase,
            conflictMessage = if (state.syncConflict) stringResource(R.string.sync_conflict) else null,
            confirmPrimaryLabel = stringResource(R.string.sync_use_pc),
            confirmSecondaryLabel = stringResource(R.string.sync_keep_phone),
            initialPairingCode = viewModel.savedSyncCode(),
            supportsManualDirection = true,
            errorMessage = state.syncErrorRes?.let { stringResource(it) },
            successMessage = state.syncSuccessRes?.let { stringResource(it) },
        )
        GuidedSyncBottomSheet(
            state = sheetState,
            onScanQr = {
                syncScanner.launch(
                    ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt(scanPrompt)
                        setBeepEnabled(false)
                        setOrientationLocked(false)
                    },
                )
            },
            onReceiveManual = { code -> viewModel.sync(code, toComputer = false) },
            onSendManual = { code -> viewModel.sync(code, toComputer = true) },
            onConfirmConflict = viewModel::useComputerSave,
            onDeclineConflict = viewModel::declineComputerSave,
            onCancelTransfer = viewModel::cancelSync,
            onDismiss = viewModel::closeSync,
        )
    }

    state.pendingBatteryImport?.let { game ->
        AlertDialog(
            onDismissRequest = viewModel::cancelBatteryImport,
            title = { Text(stringResource(R.string.battery_import)) },
            text = { Text(stringResource(R.string.battery_import_confirm, cleanGameTitle(game.displayName))) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmBatteryImport) {
                    Text(stringResource(R.string.battery_import_action))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelBatteryImport) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    state.batteryNotice?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissBatteryNotice,
            title = { Text(stringResource(R.string.battery_title)) },
            text = { Text(stringResource(message)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissBatteryNotice) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
}

@Composable
fun LibraryScreen(
    games: List<Game>,
    recent: Game?,
    saveSummaries: Map<String, GameSaveSummary>,
    state: LibraryUiState,
    availableUpdate: UpdateReleaseInfo? = null,
    externalNotice: String? = null,
    onConsumeExternalNotice: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    onImport: () -> Unit,
    onOpenGame: (Game) -> Unit,
    onToggleFavorite: (Game) -> Unit,
    onRequestRename: (Game) -> Unit,
    onCancelRename: () -> Unit,
    onConfirmRename: (String) -> Unit,
    onRequestDelete: (Game) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissMessage: () -> Unit,
    onDismissBatchDetails: () -> Unit,
    onOpenSettings: () -> Unit,
    onImportBattery: (Game) -> Unit,
    onExportBattery: (Game) -> Unit,
    onSyncBattery: (Game) -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val studio = StudioTheme.colors
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    var activeSort by rememberSaveable { mutableStateOf(LibrarySort.RECENT) }
    var viewMode by rememberSaveable { mutableStateOf(LibraryViewMode.GRID) }
    var actionSheetGame by remember { mutableStateOf<Game?>(null) }

    val importSucceeded = state.message == "imported" || state.message == "already_present"
    val batchSnackbarText = state.batchSummary?.let { summary ->
        if (summary.skipped == 0 && summary.failed == 0) {
            stringResource(R.string.import_batch_done, summary.imported)
        } else {
            stringResource(R.string.import_batch_summary, summary.imported, summary.skipped, summary.failed)
        }
    }
    val snackbarText = batchSnackbarText
        ?: state.message?.takeIf { importSucceeded }?.let { messageText(it) }

    LaunchedEffect(snackbarText) {
        if (snackbarText != null) {
            snackbar.showSnackbar(snackbarText)
            if (!state.showBatchDetails) onDismissMessage()
        }
    }

    LaunchedEffect(externalNotice) {
        if (externalNotice != null) {
            snackbar.showSnackbar(externalNotice)
            onConsumeExternalNotice()
        }
    }

    val filteredGames = remember(games, searchQuery, activeFilter, activeSort) {
        filterAndSortGames(games, searchQuery, activeFilter, activeSort)
    }
    val heroGame = remember(games, recent) { selectHeroGame(games, recent) }
    val availablePlatforms = remember(games) { games.map { it.platform.uppercase() }.toSet() }
    val hasFavorites = remember(games) { games.any { it.isFavorite } }
    val hasRecent = remember(games) { games.any { it.lastPlayedAt != null } }
    val totalBytes = remember(games) { games.sumOf { it.sizeBytes } }
    val actionsEnabled = !state.busy && !state.importing

    val visibleChips = remember(hasRecent, hasFavorites, availablePlatforms, activeFilter) {
        buildList {
            add(LibraryFilter.ALL)
            if (hasRecent || activeFilter == LibraryFilter.RECENT) add(LibraryFilter.RECENT)
            if (hasFavorites || activeFilter == LibraryFilter.FAVORITES) add(LibraryFilter.FAVORITES)
            if (availablePlatforms.size > 1) {
                if ("GBA" in availablePlatforms || activeFilter == LibraryFilter.GBA) add(LibraryFilter.GBA)
                if ("GBC" in availablePlatforms || activeFilter == LibraryFilter.GBC) add(LibraryFilter.GBC)
                if ("GB" in availablePlatforms || activeFilter == LibraryFilter.GB) add(LibraryFilter.GB)
            }
        }
    }

    val context = LocalContext.current
    val totalSummaryText = if (games.isNotEmpty()) {
        stringResource(
            R.string.library_count_and_size,
            games.size,
            Formatter.formatShortFileSize(context, totalBytes),
        )
    } else {
        null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 900.dp)
                    .fillMaxSize()
                    .align(Alignment.TopCenter),
            ) {
                LibraryHeader(
                    subtitle = totalSummaryText,
                    showImport = games.isNotEmpty(),
                    hasUpdateBadge = availableUpdate != null,
                    actionsEnabled = actionsEnabled,
                    onImport = onImport,
                    onOpenSettings = onOpenSettings,
                )
                StudioHairlineDivider()

                if (games.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (availableUpdate != null) {
                            LibraryUpdateBanner(
                                versionName = availableUpdate.versionName,
                                onView = onOpenUpdateDialog,
                                onDismiss = onDismissUpdate,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                            )
                        }
                        EmptyLibraryHero(onImport = onImport)
                    }
                } else {
                    val featuredHero = heroGame?.takeIf { searchQuery.isBlank() && activeFilter == LibraryFilter.ALL }
                    LazyVerticalGrid(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        columns = if (viewMode == LibraryViewMode.LIST) {
                            GridCells.Fixed(1)
                        } else {
                            GridCells.Adaptive(minSize = 156.dp)
                        },
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 14.dp,
                            bottom = 28.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (availableUpdate != null) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "library-update-banner") {
                                LibraryUpdateBanner(
                                    versionName = availableUpdate.versionName,
                                    onView = onOpenUpdateDialog,
                                    onDismiss = onDismissUpdate,
                                )
                            }
                        }

                        if (featuredHero != null) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "library-hero") {
                                LibraryHero(
                                    game = featuredHero,
                                    saveSummary = saveSummaries[featuredHero.sha256],
                                    lastPlayedLabel = lastPlayedLabel(featuredHero),
                                    onOpenGame = onOpenGame,
                                )
                            }
                        }

                        item(span = { GridItemSpan(maxLineSpan) }, key = "library-controls") {
                            SearchSortAndFilterBlock(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                activeFilter = activeFilter,
                                visibleChips = visibleChips,
                                onFilterChange = { activeFilter = it },
                                activeSort = activeSort,
                                onSortChange = { activeSort = it },
                                viewMode = viewMode,
                                onToggleViewMode = {
                                    viewMode = if (viewMode == LibraryViewMode.GRID) {
                                        LibraryViewMode.LIST
                                    } else {
                                        LibraryViewMode.GRID
                                    }
                                },
                            )
                        }

                        item(span = { GridItemSpan(maxLineSpan) }, key = "library-section") {
                            StudioSectionLabel(
                                text = filterTitle(activeFilter),
                                count = filteredGames.size,
                                modifier = Modifier.padding(top = 2.dp),
                                trailing = {
                                    Text(
                                        text = sortLabel(activeSort),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                            )
                        }

                        if (filteredGames.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "library-filtered-empty") {
                                EmptyFilteredState(
                                    onClear = {
                                        searchQuery = ""
                                        activeFilter = LibraryFilter.ALL
                                    },
                                )
                            }
                        } else {
                            items(filteredGames, key = { it.sha256 }) { game ->
                                val itemSubtitle = cardSubtitle(game)
                                val summary = saveSummaries[game.sha256]
                                if (viewMode == LibraryViewMode.LIST) {
                                    GameListRow(
                                        game = game,
                                        subtitle = itemSubtitle,
                                        saveSummary = summary,
                                        actionsEnabled = actionsEnabled,
                                        onOpen = onOpenGame,
                                        onToggleFavorite = onToggleFavorite,
                                        onOpenActions = { actionSheetGame = it },
                                    )
                                } else {
                                    GameGridCard(
                                        game = game,
                                        subtitle = itemSubtitle,
                                        saveSummary = summary,
                                        actionsEnabled = actionsEnabled,
                                        onOpen = onOpenGame,
                                        onToggleFavorite = onToggleFavorite,
                                        onOpenActions = { actionSheetGame = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.importing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    StudioSurfaceCard(
                        shape = MaterialTheme.shapes.large,
                        borderColor = studio.borderStrong,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                            )
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = if (state.importTotal > 1) {
                                    stringResource(R.string.library_importing_batch, state.importCurrent, state.importTotal)
                                } else {
                                    stringResource(R.string.library_importing)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
        }
    }

    actionSheetGame?.let { selected ->
        val latest = games.firstOrNull { it.sha256 == selected.sha256 }
        if (latest == null) {
            actionSheetGame = null
        } else {
            GameActionSheet(
                game = latest,
                subtitle = cardSubtitle(latest),
                saveSummary = saveSummaries[latest.sha256],
                actionsEnabled = actionsEnabled,
                onDismiss = { actionSheetGame = null },
                onPlay = onOpenGame,
                onToggleFavorite = onToggleFavorite,
                onRename = onRequestRename,
                onSyncBattery = onSyncBattery,
                onImportBattery = onImportBattery,
                onExportBattery = onExportBattery,
                onDelete = onRequestDelete,
            )
        }
    }

    state.pendingRename?.let { game ->
        var text by remember(game.sha256) { mutableStateOf(cleanGameTitle(game.displayName)) }
        AlertDialog(
            onDismissRequest = onCancelRename,
            title = { Text(stringResource(R.string.library_rename_title)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.library_rename_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = { onConfirmRename(text) },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRename) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    state.pendingDelete?.let { game ->
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text(stringResource(R.string.library_delete_title)) },
            text = { Text(stringResource(R.string.library_delete_body, cleanGameTitle(game.displayName))) },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = studio.statusDanger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (state.showBatchDetails && state.batchSummary != null) {
        val summary = state.batchSummary
        AlertDialog(
            onDismissRequest = {
                onDismissBatchDetails()
                onDismissMessage()
            },
            title = { Text(stringResource(R.string.import_batch_details_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.import_batch_summary,
                            summary.imported,
                            summary.skipped,
                            summary.failed,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    StudioHairlineDivider()
                    summary.details.forEach { entry ->
                        val reason = when {
                            entry.alreadyPresent -> stringResource(R.string.import_already_present)
                            entry.failure != null -> failureMessage(entry.failure)
                            entry.errorMessage != null -> entry.errorMessage
                            else -> stringResource(R.string.import_error_unreadable)
                        }
                        Column {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (entry.alreadyPresent) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    studio.statusDanger
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismissBatchDetails()
                        onDismissMessage()
                    },
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }

    val failure = state.importFailure
    val dialogText = failure?.let { failureMessage(it) }
        ?: state.message?.takeUnless { importSucceeded }?.let { messageText(it) }
    if (dialogText != null) {
        AlertDialog(
            onDismissRequest = onDismissMessage,
            title = { Text(stringResource(R.string.import_failed_title)) },
            text = { Text(dialogText) },
            confirmButton = {
                TextButton(onClick = onDismissMessage) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
}

@Composable
private fun LibraryHeader(
    subtitle: String?,
    showImport: Boolean,
    hasUpdateBadge: Boolean,
    actionsEnabled: Boolean,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val studio = StudioTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StudioBrandBadge(size = 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showImport) {
            FilledTonalButton(
                onClick = onImport,
                enabled = actionsEnabled,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = StudioIcons.ImportRom,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.library_import),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(2.dp))
        }
        IconButton(
            onClick = onOpenSettings,
            enabled = actionsEnabled,
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = StudioIcons.Settings,
                    contentDescription = stringResource(R.string.action_settings),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
                if (hasUpdateBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(9.dp)
                            .background(studio.terracotta, CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryUpdateBanner(
    versionName: String,
    onView: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cleanVersion = versionName.removePrefix("v").removePrefix("V")
    StudioSurfaceCard(
        onClick = onView,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = StudioIcons.Update,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.update_available_banner, cleanVersion),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onView,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.update_view_details),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = StudioIcons.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchSortAndFilterBlock(
    query: String,
    onQueryChange: (String) -> Unit,
    activeFilter: LibraryFilter,
    visibleChips: List<LibraryFilter>,
    onFilterChange: (LibraryFilter) -> Unit,
    activeSort: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    viewMode: LibraryViewMode,
    onToggleViewMode: () -> Unit,
) {
    val studio = StudioTheme.colors
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studio.borderSubtle),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = StudioIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.library_search_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = StudioIcons.Close,
                                contentDescription = stringResource(R.string.library_search_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }

            Box {
                Surface(
                    onClick = { sortMenuExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, studio.borderSubtle),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = StudioIcons.Sort,
                            contentDescription = stringResource(R.string.library_sort),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    LibrarySort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(sortLabel(option)) },
                            trailingIcon = if (option == activeSort) {
                                {
                                    Icon(
                                        imageVector = StudioIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                sortMenuExpanded = false
                                onSortChange(option)
                            },
                        )
                    }
                }
            }

            Surface(
                onClick = onToggleViewMode,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, studio.borderSubtle),
                modifier = Modifier.size(44.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (viewMode == LibraryViewMode.GRID) {
                            StudioIcons.ListView
                        } else {
                            StudioIcons.GridView
                        },
                        contentDescription = stringResource(
                            if (viewMode == LibraryViewMode.GRID) {
                                R.string.library_view_list
                            } else {
                                R.string.library_view_grid
                            },
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        if (visibleChips.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                visibleChips.forEach { chip ->
                    LibraryFilterChip(
                        label = filterChipLabel(chip),
                        selected = activeFilter == chip,
                        onClick = { onFilterChange(chip) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val studio = StudioTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        shape = RoundedCornerShape(8.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = studio.borderSubtle,
            selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
        ),
    )
}

@Composable
private fun EmptyFilteredState(onClear: () -> Unit) {
    val studio = StudioTheme.colors
    StudioSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        containerColor = studio.mutedSurface,
        borderColor = studio.borderSubtle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = StudioIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.library_empty_filtered_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.library_empty_filtered_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onClear,
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(stringResource(R.string.library_search_clear))
            }
        }
    }
}

@Composable
private fun filterChipLabel(filter: LibraryFilter): String = when (filter) {
    LibraryFilter.ALL -> stringResource(R.string.library_filter_all)
    LibraryFilter.RECENT -> stringResource(R.string.library_filter_recent)
    LibraryFilter.FAVORITES -> stringResource(R.string.library_filter_favorites)
    LibraryFilter.GBA -> "GBA"
    LibraryFilter.GBC -> "GBC"
    LibraryFilter.GB -> "GB"
}

@Composable
private fun filterTitle(filter: LibraryFilter): String = when (filter) {
    LibraryFilter.ALL -> stringResource(R.string.library_all)
    LibraryFilter.RECENT -> stringResource(R.string.library_filter_recent)
    LibraryFilter.FAVORITES -> stringResource(R.string.library_filter_favorites)
    LibraryFilter.GBA -> "GBA"
    LibraryFilter.GBC -> "GBC"
    LibraryFilter.GB -> "GB"
}

@Composable
private fun sortLabel(sort: LibrarySort): String = when (sort) {
    LibrarySort.RECENT -> stringResource(R.string.library_sort_recent)
    LibrarySort.FAVORITE -> stringResource(R.string.library_sort_favorite)
    LibrarySort.NAME -> stringResource(R.string.library_sort_name)
}

@Composable
private fun failureMessage(failure: ImportFailure): String = when (failure) {
    ImportFailure.UNSUPPORTED_EXTENSION -> stringResource(R.string.import_error_extension)
    ImportFailure.TOO_LARGE -> stringResource(R.string.import_error_too_large)
    ImportFailure.NOT_ENOUGH_SPACE -> stringResource(R.string.import_error_space)
    ImportFailure.UNREADABLE -> stringResource(R.string.import_error_unreadable)
}

@Composable
private fun messageText(message: String): String = when (message) {
    "already_present" -> stringResource(R.string.import_already_present)
    "imported" -> stringResource(R.string.import_done)
    else -> message
}

private val yearPattern = Regex("\\s*\\d{4}\\s*年?")

@Composable
private fun rememberDateFormatter(): DateFormat {
    val configuration = LocalConfiguration.current
    val locale = ConfigurationCompat.getLocales(configuration)[0] ?: Locale.getDefault()
    return remember(locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
    }
}

@Composable
private fun lastPlayedLabel(game: Game): String {
    val played = game.lastPlayedAt ?: return stringResource(R.string.library_never_played)
    val stamp = rememberDateFormatter()
        .format(Date(played))
        .replace(yearPattern, "")
    return stringResource(R.string.library_last_played, stamp)
}

@Composable
private fun cardSubtitle(game: Game): String {
    val size = Formatter.formatShortFileSize(LocalContext.current, game.sizeBytes)
    val played = game.lastPlayedAt
    val whenText = if (played == null) {
        stringResource(R.string.library_never_played)
    } else {
        rememberDateFormatter()
            .format(Date(played))
            .replace(yearPattern, "")
    }
    return "$size · $whenText"
}
