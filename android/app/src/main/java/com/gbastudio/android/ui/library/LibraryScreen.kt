package com.gbastudio.android.ui.library

import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbastudio.android.R
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.ImportFailure
import java.text.DateFormat
import java.util.Date

private enum class LibraryFilter { ALL, FAVORITES, GBA, GB, GBC }

@Composable
fun LibraryRoute(
    viewModel: LibraryViewModel,
    onOpenGame: (Game) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val games by viewModel.games.collectAsStateWithLifecycle()
    val recent by viewModel.mostRecent.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // SAF picker supporting single or multi-select ROM import.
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
        state = state,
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
        onOpenSettings = onOpenSettings,
        onImportBattery = { game ->
            if (viewModel.selectBatteryImport(game)) savePicker.launch(arrayOf("*/*"))
        },
        onExportBattery = { game -> viewModel.requestBatteryExport(game) { saveExporter.launch(it) } },
        onSyncBattery = viewModel::openSync,
    )
    state.syncGame?.let { game ->
        var code by remember(game.sha256) { mutableStateOf(viewModel.savedSyncCode()) }
        var manual by remember(game.sha256) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = viewModel::closeSync,
            title = { Text(stringResource(R.string.sync_title)) },
            text = {
                if (state.syncConflict) Text(stringResource(R.string.sync_conflict))
                else Column {
                    Text(stringResource(R.string.sync_hint))
                    if (state.busy) CircularProgressIndicator(Modifier.padding(top = 12.dp).size(24.dp), strokeWidth = 2.dp)
                    TextButton(enabled = !state.busy, onClick = { manual = !manual }) {
                        Text(stringResource(if (manual) R.string.sync_hide_manual else R.string.sync_manual))
                    }
                    if (manual) {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it },
                            label = { Text(stringResource(R.string.sync_pairing)) },
                            enabled = !state.busy,
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        TextButton(enabled = code.isNotBlank() && !state.busy, onClick = { viewModel.sync(code, false) }) {
                            Text(stringResource(R.string.sync_receive_pc))
                        }
                        TextButton(enabled = code.isNotBlank() && !state.busy, onClick = { viewModel.sync(code, true) }) {
                            Text(stringResource(R.string.sync_send_pc))
                        }
                    }
                }
            },
            confirmButton = {
                if (state.syncConflict) TextButton(enabled = !state.busy, onClick = viewModel::useComputerSave) {
                    Text(stringResource(R.string.sync_use_pc))
                } else TextButton(enabled = !state.busy, onClick = {
                    syncScanner.launch(ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt(scanPrompt)
                        setBeepEnabled(false)
                        setOrientationLocked(false)
                    })
                }) {
                    Text(stringResource(R.string.sync_scan))
                }
            },
            dismissButton = {
                TextButton(enabled = !state.busy, onClick = viewModel::closeSync) {
                    Text(stringResource(if (state.syncConflict) R.string.sync_keep_phone else R.string.action_cancel))
                }
            },
        )
    }
    state.pendingBatteryImport?.let { game ->
        AlertDialog(
            onDismissRequest = viewModel::cancelBatteryImport,
            title = { Text(stringResource(R.string.battery_import)) },
            text = { Text(stringResource(R.string.battery_import_confirm, gameTitle(game))) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmBatteryImport) {
                    Text(stringResource(R.string.battery_import_action))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelBatteryImport) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    state.batteryNotice?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissBatteryNotice,
            title = { Text(stringResource(R.string.battery_title)) },
            text = { Text(stringResource(message)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissBatteryNotice) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    games: List<Game>,
    recent: Game?,
    state: LibraryUiState,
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
    onOpenSettings: () -> Unit,
    onImportBattery: (Game) -> Unit,
    onExportBattery: (Game) -> Unit,
    onSyncBattery: (Game) -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }

    val importSucceeded = state.message == "imported" || state.message == "already_present"
    val batchSnackbarText = state.batchResult?.let { (imported, skipped) ->
        if (skipped == 0) stringResource(R.string.import_batch_done, imported)
        else stringResource(R.string.import_batch_partial, imported, skipped)
    }
    val successText = batchSnackbarText
        ?: state.message?.takeIf { importSucceeded }?.let { messageText(it) }

    LaunchedEffect(successText) {
        if (successText != null) {
            snackbar.showSnackbar(successText)
            onDismissMessage()
        }
    }

    val filteredGames = remember(games, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        games.filter { game ->
            val matchesFilter = when (activeFilter) {
                LibraryFilter.ALL -> true
                LibraryFilter.FAVORITES -> game.isFavorite
                LibraryFilter.GBA -> game.platform.equals("GBA", ignoreCase = true)
                LibraryFilter.GB -> game.platform.equals("GB", ignoreCase = true)
                LibraryFilter.GBC -> game.platform.equals("GBC", ignoreCase = true)
            }
            val matchesSearch = q.isEmpty() ||
                gameTitle(game).lowercase().contains(q) ||
                game.platform.lowercase().contains(q)
            matchesFilter && matchesSearch
        }
    }

    val availablePlatforms = remember(games) {
        games.map { it.platform.uppercase() }.toSet()
    }
    val hasFavorites = remember(games) { games.any { it.isFavorite } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.widthIn(max = 880.dp).fillMaxSize().align(Alignment.TopCenter)) {
                LibraryHeader(
                    showImport = games.isNotEmpty(),
                    actionsEnabled = !state.importing && !state.busy,
                    onImport = onImport,
                    onOpenSettings = onOpenSettings,
                )
                if (games.isEmpty()) {
                    EmptyLibrary(onImport)
                } else {
                    SearchAndFilterBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        activeFilter = activeFilter,
                        onFilterChange = { activeFilter = it },
                        showFavorites = hasFavorites,
                        availablePlatforms = availablePlatforms,
                    )
                    if (filteredGames.isEmpty()) {
                        EmptyFilteredState(
                            onClear = {
                                searchQuery = ""
                                activeFilter = LibraryFilter.ALL
                            },
                        )
                    } else {
                        val continueGame = recent?.takeIf {
                            searchQuery.isBlank() && activeFilter == LibraryFilter.ALL
                        }
                        LazyVerticalGrid(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            columns = GridCells.Adaptive(minSize = 152.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (continueGame != null) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    ContinueCard(continueGame, onOpenGame)
                                }
                            }
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SectionTitle(
                                    text = when (activeFilter) {
                                        LibraryFilter.FAVORITES -> stringResource(R.string.library_filter_favorites)
                                        LibraryFilter.GBA -> "GBA"
                                        LibraryFilter.GB -> "GB"
                                        LibraryFilter.GBC -> "GBC"
                                        LibraryFilter.ALL -> stringResource(R.string.library_all)
                                    },
                                    count = filteredGames.size,
                                )
                            }
                            items(filteredGames, key = { it.sha256 }) { game ->
                                GameCard(
                                    game = game,
                                    onOpen = onOpenGame,
                                    onToggleFavorite = onToggleFavorite,
                                    onRename = onRequestRename,
                                    onDelete = onRequestDelete,
                                    onImportBattery = onImportBattery,
                                    onExportBattery = onExportBattery,
                                    onSyncBattery = onSyncBattery,
                                    actionsEnabled = !state.busy && !state.importing,
                                )
                            }
                        }
                    }
                }
            }
            if (state.importing) {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        tonalElevation = 6.dp,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                if (state.importTotal > 1) {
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

    state.pendingRename?.let { game ->
        var text by remember(game.sha256) { mutableStateOf(gameTitle(game)) }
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
                TextButton(onClick = onCancelRename) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    state.pendingDelete?.let { game ->
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text(stringResource(R.string.library_delete_title)) },
            text = { Text(stringResource(R.string.library_delete_body, gameTitle(game))) },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) { Text(stringResource(R.string.action_cancel)) }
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
                TextButton(onClick = onDismissMessage) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }
}

@Composable
private fun LibraryHeader(
    showImport: Boolean,
    actionsEnabled: Boolean,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(34.dp),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.VideogameAsset,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.app_name),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showImport) {
            FilledTonalButton(
                onClick = onImport,
                enabled = actionsEnabled,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text(stringResource(R.string.library_import), maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.width(4.dp))
        }
        IconButton(onClick = onOpenSettings, enabled = actionsEnabled, modifier = Modifier.size(44.dp)) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = stringResource(R.string.action_settings),
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SearchAndFilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    activeFilter: LibraryFilter,
    onFilterChange: (LibraryFilter) -> Unit,
    showFavorites: Boolean,
    availablePlatforms: Set<String>,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            stringResource(R.string.library_search_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.library_search_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibraryFilterChip(
                label = stringResource(R.string.library_filter_all),
                selected = activeFilter == LibraryFilter.ALL,
                onClick = { onFilterChange(LibraryFilter.ALL) },
            )
            if (showFavorites || activeFilter == LibraryFilter.FAVORITES) {
                LibraryFilterChip(
                    label = stringResource(R.string.library_filter_favorites),
                    selected = activeFilter == LibraryFilter.FAVORITES,
                    onClick = { onFilterChange(LibraryFilter.FAVORITES) },
                )
            }
            if ("GBA" in availablePlatforms && availablePlatforms.size > 1) {
                LibraryFilterChip(
                    label = "GBA",
                    selected = activeFilter == LibraryFilter.GBA,
                    onClick = { onFilterChange(LibraryFilter.GBA) },
                )
            }
            if ("GBC" in availablePlatforms && availablePlatforms.size > 1) {
                LibraryFilterChip(
                    label = "GBC",
                    selected = activeFilter == LibraryFilter.GBC,
                    onClick = { onFilterChange(LibraryFilter.GBC) },
                )
            }
            if ("GB" in availablePlatforms && availablePlatforms.size > 1) {
                LibraryFilterChip(
                    label = "GB",
                    selected = activeFilter == LibraryFilter.GB,
                    onClick = { onFilterChange(LibraryFilter.GB) },
                )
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
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        shape = RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        ),
    )
}

/** The one game the player is most likely to want: big, tappable, with cartridge art. */
@Composable
private fun ContinueCard(game: Game, onOpen: (Game) -> Unit) {
    Card(
        onClick = { onOpen(game) },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameArtwork(
                sha256 = game.sha256,
                modifier = Modifier.size(width = 88.dp, height = 68.dp),
                corner = 14,
                platform = game.platform,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.library_recent),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            game.platform,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    gameTitle(game),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    lastPlayed(game),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(46.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.library_continue),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.80f),
        )
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GameCard(
    game: Game,
    onOpen: (Game) -> Unit,
    onToggleFavorite: (Game) -> Unit,
    onRename: (Game) -> Unit,
    onDelete: (Game) -> Unit,
    onImportBattery: (Game) -> Unit,
    onExportBattery: (Game) -> Unit,
    onSyncBattery: (Game) -> Unit,
    actionsEnabled: Boolean,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        onClick = { onOpen(game) },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
    ) {
        Column {
            Box {
                GameArtwork(
                    sha256 = game.sha256,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1.62f),
                    corner = 18,
                    platform = game.platform,
                )
                PlatformPill(game.platform, Modifier.align(Alignment.BottomStart).padding(10.dp))

                // Quick favorite toggle on the cartridge card.
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.30f),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                ) {
                    IconButton(
                        onClick = { onToggleFavorite(game) },
                        enabled = actionsEnabled,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (game.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = stringResource(
                                if (game.isFavorite) R.string.library_favorite_remove else R.string.library_favorite_add,
                            ),
                            tint = if (game.isFavorite) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.30f)) {
                        IconButton(
                            onClick = { menuOpen = true },
                            enabled = actionsEnabled,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.action_more),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (game.platform.equals("GBA", ignoreCase = true)) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = { Text(stringResource(R.string.sync_title)) },
                                onClick = { menuOpen = false; onSyncBattery(game) },
                                enabled = actionsEnabled,
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = { Text(stringResource(R.string.battery_import)) },
                                onClick = { menuOpen = false; onImportBattery(game) },
                                enabled = actionsEnabled,
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = { Text(stringResource(R.string.battery_export)) },
                                onClick = { menuOpen = false; onExportBattery(game) },
                                enabled = actionsEnabled,
                            )
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    if (game.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            text = {
                                Text(
                                    stringResource(
                                        if (game.isFavorite) R.string.library_favorite_remove else R.string.library_favorite_add,
                                    ),
                                )
                            },
                            onClick = { menuOpen = false; onToggleFavorite(game) },
                            enabled = actionsEnabled,
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            text = { Text(stringResource(R.string.library_rename)) },
                            onClick = { menuOpen = false; onRename(game) },
                            enabled = actionsEnabled,
                        )
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; onDelete(game) },
                            enabled = actionsEnabled,
                        )
                    }
                }
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp)) {
                Text(
                    gameTitle(game),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    subtitle(game),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun gameTitle(game: Game): String {
    val name = game.displayName
    return if (name.substringAfterLast('.', "").lowercase() in setOf("gba", "gb", "gbc")) {
        name.substringBeforeLast('.').ifBlank { name }
    } else name
}

@Composable
private fun PlatformPill(platform: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color.Black.copy(alpha = 0.50f),
    ) {
        Text(
            platform,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun EmptyFilteredState(onClear: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.library_empty_filtered_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.library_empty_filtered_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onClear, shape = RoundedCornerShape(12.dp)) {
            Text(stringResource(R.string.library_search_clear))
        }
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    val bodyColor = MaterialTheme.colorScheme.primaryContainer
    val screenColor = Color(0xFF19231E)
    val accentColor = MaterialTheme.colorScheme.primary
    val buttonColor = MaterialTheme.colorScheme.tertiary

    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Retro handheld hero illustration drawn in vector canvas.
        Canvas(Modifier.size(width = 200.dp, height = 114.dp)) {
            val w = size.width
            val h = size.height
            // Handheld shell
            drawRoundRect(
                color = bodyColor,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(h * 0.28f),
            )
            // Center screen bezel
            val sw = w * 0.46f
            val sh = h * 0.62f
            val sx = (w - sw) / 2f
            val sy = (h - sh) / 2f
            drawRoundRect(
                color = screenColor,
                topLeft = Offset(sx, sy),
                size = Size(sw, sh),
                cornerRadius = CornerRadius(12f),
            )
            // Pixel sunset glow inside screen
            drawCircle(
                color = Color(0xFFF1C487),
                radius = sh * 0.22f,
                center = Offset(sx + sw * 0.5f, sy + sh * 0.58f),
            )
            drawRect(
                color = Color(0xFF284334),
                topLeft = Offset(sx + 6f, sy + sh * 0.62f),
                size = Size(sw - 12f, sh * 0.30f),
            )
            // Left D-pad
            val dx = w * 0.14f
            val dy = h * 0.48f
            val arm = h * 0.26f
            val thick = arm * 0.34f
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(dx - arm / 2f, dy - thick / 2f),
                size = Size(arm, thick),
                cornerRadius = CornerRadius(4f),
            )
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(dx - thick / 2f, dy - arm / 2f),
                size = Size(thick, arm),
                cornerRadius = CornerRadius(4f),
            )
            // Right B / A buttons
            drawCircle(
                color = accentColor,
                radius = h * 0.085f,
                center = Offset(w * 0.82f, h * 0.58f),
            )
            drawCircle(
                color = buttonColor,
                radius = h * 0.085f,
                center = Offset(w * 0.89f, h * 0.42f),
            )
        }
        Spacer(Modifier.height(26.dp))
        Text(
            stringResource(R.string.library_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.library_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(26.dp))
        Button(
            onClick = onImport,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.library_import), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.library_formats),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        )
    }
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

// The year is noise on a card, in either calendar style: "Dec 1, 2026" and "2026年12月1日".
private val yearPattern = Regex("\\s*\\d{4}\\s*年?")

@Composable
private fun lastPlayed(game: Game): String {
    val played = game.lastPlayedAt ?: return stringResource(R.string.library_never_played)
    val stamp = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(played))
        .replace(yearPattern, "")
    return stringResource(R.string.library_last_played, stamp)
}

@Composable
private fun subtitle(game: Game): String {
    val size = android.text.format.Formatter.formatShortFileSize(
        androidx.compose.ui.platform.LocalContext.current, game.sizeBytes,
    )
    val played = game.lastPlayedAt
    val whenText = if (played == null) {
        stringResource(R.string.library_never_played)
    } else {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(played))
            .replace(yearPattern, "")
    }
    return "$size · $whenText"
}
