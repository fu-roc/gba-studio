package com.gbastudio.android.ui.game

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.Surface as AndroidSurface
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbastudio.android.AppContainer
import com.gbastudio.android.R
import com.gbastudio.android.data.AppSettings
import com.gbastudio.android.data.DeckFinish
import com.gbastudio.android.data.VideoFilter
import com.gbastudio.android.session.SessionState
import com.gbastudio.android.session.SessionUiState
import com.gbastudio.android.ui.sync.GuidedSyncBottomSheet
import com.gbastudio.android.ui.sync.SyncSheetState
import com.gbastudio.android.ui.theme.DeckPalette
import com.gbastudio.android.ui.theme.GbaStageTheme
import com.gbastudio.android.ui.theme.MintPaper
import com.gbastudio.android.ui.theme.StageBezel
import com.gbastudio.android.ui.theme.StageBezelBorder
import com.gbastudio.android.ui.theme.StageBlack
import com.gbastudio.android.ui.theme.StageDeck
import com.gbastudio.android.ui.theme.StudioTheme
import com.gbastudio.android.ui.theme.studioDeckPalette
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun GameRoute(
    container: AppContainer,
    sha256: String,
    onExit: () -> Unit,
) {
    val viewModel: GameViewModel = viewModel(
        key = "game-$sha256",
        factory = GameViewModel.Factory(container, sha256),
    )
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val game by viewModel.game.collectAsStateWithLifecycle()
    val menuOpen by viewModel.menuOpen.collectAsStateWithLifecycle()
    val slots by viewModel.slots.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val exitBlocked by viewModel.exitBlocked.collectAsStateWithLifecycle()
    val slotSync by viewModel.slotSync.collectAsStateWithLifecycle()

    var editingLayout by rememberSaveable { mutableStateOf(false) }
    val connectedGamepad = rememberConnectedGamepadName()

    val scanPrompt = stringResource(R.string.sync_scan_prompt)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::syncSlotFromQr)
    }

    val context = LocalContext.current
    val view = LocalView.current

    // Enter immersive fullscreen while playing and restore system bars on exit.
    DisposableEffect(view) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val listener = AudioManager.OnAudioFocusChangeListener { focused ->
            viewModel.setAudioFocus(focused == AudioManager.AUDIOFOCUS_GAIN)
        }
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(listener)
            .build()
        viewModel.setAudioFocus(audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        onDispose {
            audio.abandonAudioFocusRequest(request)
        }
    }

    LaunchedEffect(notice) {
        if (notice != null && notice?.key != "rom_missing") {
            delay(2_000)
            viewModel.consumeNotice()
        }
    }

    // Preserve exact system Back hierarchy:
    // Slot sync sheet -> Layout Editor -> Pause Dashboard -> Pause game.
    BackHandler(enabled = session.state == SessionState.RUNNING || session.state == SessionState.PAUSED) {
        if (slotSync != null) {
            if (slotSync?.busy == true) viewModel.cancelSlotTransfer() else viewModel.closeSlotSync()
        } else if (!busy) {
            when {
                editingLayout -> editingLayout = false
                menuOpen -> viewModel.closeMenu(true)
                else -> viewModel.openMenu()
            }
        }
    }

    val effectiveSession = if (notice?.key == "rom_missing") {
        session.copy(state = SessionState.FAILED)
    } else {
        session
    }
    val resolvedTitle = game?.displayName?.let(::stripRomExtension)
        ?: stringResource(R.string.game_loading)

    GbaStageTheme {
        GameScreen(
            settings = settings,
            title = resolvedTitle,
            session = effectiveSession,
            menuOpen = menuOpen,
            editingLayout = editingLayout,
            gamepadConnected = connectedGamepad != null,
            slots = slots,
            busy = busy,
            notice = notice,
            onEditLayout = { editingLayout = true },
            onFinishLayout = { editingLayout = false },
            onSurfaceReady = viewModel::attachSurface,
            onSurfaceLost = viewModel::detachSurface,
            onTouchMask = viewModel::setTouchMask,
            onGamepadMask = viewModel::setGamepadMask,
            onOpenMenu = viewModel::openMenu,
            onCloseMenu = viewModel::closeMenu,
            onQuickSave = viewModel::quickSave,
            onQuickLoad = viewModel::quickLoad,
            onRestart = viewModel::resetGame,
            onSpeed = viewModel::setSpeed,
            onCycleSpeed = viewModel::cycleSpeed,
            onTurboHoldChanged = viewModel::setTemporaryTurbo,
            onMuted = viewModel::setMuted,
            onVideoFilter = viewModel::setVideoFilter,
            onDeckFinish = viewModel::setDeckFinish,
            onVibrationEnabled = viewModel::setVibrationEnabled,
            onSaveSlot = viewModel::saveState,
            onLoadSlot = viewModel::loadState,
            onSyncSlot = viewModel::selectSlotSync,
            onExit = { viewModel.exit(onExited = onExit) },
        )

        slotSync?.let { sync ->
            val sheetState = SyncSheetState(
                title = stringResource(R.string.state_sync_title, sync.slot),
                subtitle = stringResource(R.string.state_sync_hint),
                targetLabel = "${session.platform.uppercase()} · ${stringResource(R.string.menu_slot, sync.slot)}",
                busy = sync.busy,
                phase = sync.phase,
                conflictMessage = if (sync.confirmReplace) stringResource(R.string.state_sync_confirm) else null,
                confirmPrimaryLabel = stringResource(R.string.sync_replace_action),
                confirmSecondaryLabel = stringResource(R.string.action_cancel),
                initialPairingCode = remember(sync.slot) { viewModel.savedSyncCode() },
                supportsManualDirection = true,
                errorMessage = sync.errorKey?.let { noticeText(it) },
                successMessage = sync.successKey?.let { noticeText(it) },
            )
            GuidedSyncBottomSheet(
                state = sheetState,
                onScanQr = {
                    scanner.launch(
                        ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt(scanPrompt)
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                        },
                    )
                },
                onReceiveManual = { code -> viewModel.syncSlotManual(code, toComputer = false) },
                onSendManual = { code -> viewModel.syncSlotManual(code, toComputer = true) },
                onConfirmConflict = viewModel::confirmSlotSync,
                onDeclineConflict = viewModel::declineSlotSyncConflict,
                onCancelTransfer = viewModel::cancelSlotTransfer,
                onDismiss = viewModel::closeSlotSync,
            )
        }

        if (exitBlocked) {
            AlertDialog(
                onDismissRequest = viewModel::dismissExitBlocked,
                containerColor = StageBezel,
                titleContentColor = MintPaper,
                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = { Text(stringResource(R.string.menu_exit_failed)) },
                text = { Text(stringResource(R.string.menu_exit_failed_body)) },
                confirmButton = {
                    TextButton(onClick = { viewModel.exit(onExited = onExit) }) {
                        Text(stringResource(R.string.menu_retry))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.exit(discardUnsaved = true, onExited = onExit) }) {
                        Text(
                            stringResource(R.string.menu_exit_without_save),
                            color = StudioTheme.colors.statusDanger,
                        )
                    }
                },
            )
        }
    }
}

@Composable
fun GameScreen(
    settings: AppSettings,
    title: String,
    session: SessionUiState,
    menuOpen: Boolean,
    editingLayout: Boolean,
    gamepadConnected: Boolean,
    slots: Map<Int, SlotInfo>,
    busy: Boolean,
    notice: GameNotice?,
    onEditLayout: () -> Unit,
    onFinishLayout: () -> Unit,
    onSurfaceReady: (AndroidSurface) -> Unit,
    onSurfaceLost: (AndroidSurface) -> Unit,
    onTouchMask: (Int) -> Unit,
    onGamepadMask: (Int) -> Unit,
    onOpenMenu: () -> Unit,
    onCloseMenu: (Boolean) -> Unit,
    onQuickSave: () -> Unit,
    onQuickLoad: () -> Unit,
    onRestart: () -> Unit,
    onSpeed: (Int) -> Unit,
    onCycleSpeed: () -> Unit,
    onTurboHoldChanged: (Boolean) -> Unit,
    onMuted: (Boolean) -> Unit,
    onVideoFilter: (VideoFilter) -> Unit,
    onDeckFinish: (DeckFinish) -> Unit,
    onVibrationEnabled: (Boolean) -> Unit,
    onSaveSlot: (Int) -> Unit,
    onLoadSlot: (Int) -> Unit,
    onSyncSlot: (Int) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val layoutPrefs = remember(context) { context.getSharedPreferences("game_layout", Context.MODE_PRIVATE) }
    val savedLayouts = remember(layoutPrefs) {
        mutableStateMapOf(
            false to readGameLayout(layoutPrefs, landscape = false),
            true to readGameLayout(layoutPrefs, landscape = true),
        )
    }
    val draftLayouts = remember(editingLayout) { mutableStateMapOf<Boolean, GameLayout>() }
    var snapToGrid by rememberSaveable { mutableStateOf(true) }
    var mirrorMode by rememberSaveable { mutableStateOf(true) }
    var forceShowTouch by rememberSaveable(gamepadConnected) { mutableStateOf(false) }

    val ratio = if (session.height > 0) session.width.toFloat() / session.height else 3f / 2f
    val hideTouchForGamepad = gamepadConnected && settings.autoHideControlsOnGamepad && !forceShowTouch && !editingLayout
    val touchEnabled = !menuOpen && !editingLayout && !hideTouchForGamepad && session.state == SessionState.RUNNING

    val noticeLabel = notice?.let { noticeText(it.key) }

    // Pitch-dark outer stage background extends behind cutouts cleanly.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StageBlack),
    ) {
        // Safe cutout-aware stage box: punch-hole cameras never clip HUD, viewport, or controls.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding(),
        ) {
            val landscape = maxWidth > maxHeight
            val deckPalette = studioDeckPalette(warmCream = !landscape && settings.deckFinish == DeckFinish.WARM_CREAM)
            val layout = draftLayouts[landscape] ?: savedLayouts.getValue(landscape)
            val geometry = computeStageGeometry(
                containerWidthDp = maxWidth.value,
                containerHeightDp = maxHeight.value,
                landscape = landscape,
                aspectRatio = ratio,
                screenScale = layout.screenScale,
                portraitScreenBias = layout.portraitScreenBias,
            )

            // 1. Hardware shell / side-rail backdrop (below LCD bezel & controls).
            if (!landscape) {
                PortraitPocketDeckBackdrop(
                    deckBounds = geometry.deckBounds,
                    deckPalette = deckPalette,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (geometry.sideRailMode) {
                LandscapeSideRailBackdrop(
                    viewport = geometry.viewport,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 2. Recessed obsidian-pine LCD housing bezel behind the SurfaceView.
            val vp = geometry.viewport
            if (vp.width > 0f && vp.height > 0f) {
                val bezelPad = 5f
                val bezelLeft = (vp.left - bezelPad).coerceAtLeast(0f)
                val bezelTop = (vp.top - bezelPad).coerceAtLeast(geometry.topBarHeightDp)
                val bezelW = (vp.width + bezelPad * 2f).coerceAtMost(maxWidth.value - bezelLeft)
                val bezelH = (vp.height + bezelPad * 2f).coerceAtMost(maxHeight.value - bezelTop)

                // Soft ambient bloom behind LCD bezel.
                Box(
                    modifier = Modifier
                        .offset(
                            x = (bezelLeft - 14f).coerceAtLeast(0f).dp,
                            y = (bezelTop - 14f).coerceAtLeast(0f).dp,
                        )
                        .size(width = (bezelW + 28f).dp, height = (bezelH + 28f).dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )

                // Recessed LCD housing surround.
                Box(
                    modifier = Modifier
                        .offset(x = bezelLeft.dp, y = bezelTop.dp)
                        .size(width = bezelW.dp, height = bezelH.dp)
                        .background(deckPalette.bezelBg, RoundedCornerShape(10.dp))
                        .border(1.5.dp, deckPalette.bezelBorder, RoundedCornerShape(10.dp)),
                )
            }

            // 3. SINGLE STABLE EmulatorHost (SurfaceView) composition slot across all orientations.
            //    No Compose clip() or alpha() applied directly on SurfaceView (API 29-32 safe).
            EmulatorHost(
                modifier = Modifier
                    .offset(x = vp.left.dp, y = vp.top.dp)
                    .size(width = vp.width.dp, height = vp.height.dp),
                onSurfaceReady = onSurfaceReady,
                onSurfaceLost = onSurfaceLost,
                onPadMask = onGamepadMask,
            )

            // 4. Loading / Failure overlays over the viewport area.
            if (session.state == SessionState.OPENING) {
                Box(
                    modifier = Modifier
                        .offset(x = vp.left.dp, y = vp.top.dp)
                        .size(width = vp.width.dp, height = vp.height.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StageBezel,
                        border = BorderStroke(1.dp, StageBezelBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.game_loading), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            } else if (session.state == SessionState.FAILED) {
                Box(
                    modifier = Modifier
                        .offset(x = vp.left.dp, y = vp.top.dp)
                        .size(width = vp.width.dp, height = vp.height.dp)
                        .background(StageBlack.copy(alpha = 0.86f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = noticeLabel ?: stringResource(R.string.game_open_failed),
                            style = MaterialTheme.typography.titleMedium,
                            color = MintPaper,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onExit, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                }
            }

            // 5. Layout editor alignment guides (below virtual controls when editing).
            if (editingLayout) {
                LayoutEditorGuides(
                    geometry = geometry,
                    snapToGrid = snapToGrid,
                    mirrorMode = mirrorMode,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 6. Virtual gamepad controls (removed when pause menu opens or auto-hidden for gamepad).
            if ((!menuOpen && !hideTouchForGamepad) || editingLayout) {
                VirtualControls(
                    deckPalette = deckPalette,
                    buttonVibration = settings.vibrationEnabled,
                    abComboEnabled = settings.abComboEnabled,
                    enabled = touchEnabled,
                    landscape = landscape,
                    aspectRatio = ratio,
                    editing = editingLayout,
                    snapToGrid = snapToGrid,
                    layout = layout,
                    effectiveOpacity = layout.effectiveOpacity(settings.defaultControlOpacity),
                    onMask = onTouchMask,
                    onControlMoved = { control, position ->
                        val base = draftLayouts[landscape] ?: layout
                        val updated = base.copy(positions = base.positions + (control to position))
                        draftLayouts[landscape] = if (mirrorMode) {
                            mirrorControlPair(updated, control)
                        } else {
                            updated
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (hideTouchForGamepad && !menuOpen) {
                GamepadConnectedPill(
                    compact = landscape && !geometry.sideRailMode,
                    onShowTouchControls = { forceShowTouch = true },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                )
            }

            // 7. In-game HUD or collapsible Layout Editor toolbar.
            if (editingLayout) {
                LayoutEditorOverlay(
                    landscape = landscape,
                    layout = layout,
                    defaultOpacity = settings.defaultControlOpacity,
                    snapToGrid = snapToGrid,
                    mirrorMode = mirrorMode,
                    onToggleSnap = { snapToGrid = !snapToGrid },
                    onToggleMirror = { mirrorMode = !mirrorMode },
                    onScreenScale = { scale ->
                        draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(screenScale = scale)
                    },
                    onPortraitBias = { bias ->
                        draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(portraitScreenBias = bias)
                    },
                    onControlScale = { cs ->
                        draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(controlScale = cs)
                    },
                    onOpacityOverride = { op ->
                        draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(opacityOverride = op)
                    },
                    onReset = {
                        draftLayouts[landscape] = defaultGameLayout(landscape)
                    },
                    onCancel = onFinishLayout,
                    onSave = {
                        draftLayouts.forEach { (orientation, draft) ->
                            writeGameLayout(layoutPrefs, orientation, draft)
                            savedLayouts[orientation] = draft
                        }
                        onFinishLayout()
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            } else if (!menuOpen) {
                GameHud(
                    geometry = geometry,
                    deckPalette = deckPalette,
                    landscape = landscape,
                    title = title,
                    platform = session.platform,
                    speed = session.speed,
                    muted = session.muted,
                    busy = busy,
                    onOpenMenu = onOpenMenu,
                    onQuickSave = onQuickSave,
                    onCycleSpeed = onCycleSpeed,
                    onTurboHoldChanged = onTurboHoldChanged,
                    onToggleMute = { onMuted(!session.muted) },
                )
            }

            // 8. Floating studio status toast when playing (Quick Save, Load, Restart, errors).
            if (notice != null && noticeLabel != null && !menuOpen && !editingLayout) {
                GameNoticeToast(
                    notice = notice,
                    text = noticeLabel,
                    modifier = Modifier
                        .align(if (landscape) Alignment.BottomCenter else Alignment.TopCenter)
                        .padding(
                            top = if (landscape) 0.dp else (geometry.topBarHeightDp + 10f).dp,
                            bottom = if (landscape) 18.dp else 0.dp,
                            start = 16.dp,
                            end = 16.dp,
                        ),
                )
            }

            // 9. Pause Command Dashboard Sheet (portrait bottom sheet / landscape 2-column studio).
            if (menuOpen && !editingLayout) {
                PauseDashboardSheet(
                    title = title,
                    session = session,
                    settings = settings,
                    slots = slots,
                    busy = busy,
                    notice = notice,
                    noticeLabel = noticeLabel,
                    landscape = landscape,
                    onResume = { onCloseMenu(true) },
                    onQuickSave = onQuickSave,
                    onQuickLoad = onQuickLoad,
                    onSpeed = onSpeed,
                    onMuted = onMuted,
                    onRestart = onRestart,
                    onEditLayout = onEditLayout,
                    onSaveSlot = onSaveSlot,
                    onLoadSlot = onLoadSlot,
                    onSyncSlot = onSyncSlot,
                    onVideoFilter = onVideoFilter,
                    onDeckFinish = onDeckFinish,
                    onVibrationEnabled = onVibrationEnabled,
                    onExit = onExit,
                )
            }
        }
    }
}

/**
 * Portrait lower tactile handheld shell housing with subtle top chamfer seam and signature
 * triple engraved speaker slits in the lower-right corner.
 */
@Composable
private fun PortraitPocketDeckBackdrop(
    deckBounds: LayoutBounds,
    deckPalette: DeckPalette,
    modifier: Modifier = Modifier,
) {
    if (deckBounds.height <= 0f) return
    Box(
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .offset(x = deckBounds.left.dp, y = deckBounds.top.dp)
                .size(width = deckBounds.width.dp, height = deckBounds.height.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(deckPalette.shellBg, deckPalette.shellAccent),
                    ),
                ),
        ) {
            // Crisp top deck seam separating upper LCD housing from tactile control faceplate.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.TopCenter),
            ) {
                Box(
                    Modifier
                        .size(width = deckBounds.width.dp, height = 1.dp)
                        .background(deckPalette.bezelBorder.copy(alpha = 0.65f)),
                )
            }

            // Engraved triple speaker slits at bottom-right (echoing desktop handheld-library.webp).
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 14.dp)
                    .size(width = 34.dp, height = 18.dp),
            ) {
                val stroke = 2.4.dp.toPx()
                for (i in 0..2) {
                    val x = size.width * (0.20f + i * 0.30f)
                    drawLine(
                        color = deckPalette.speakerSlot.copy(alpha = 0.72f),
                        start = Offset(x, size.height * 0.85f),
                        end = Offset(x + size.width * 0.14f, size.height * 0.15f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

/** Subtle matte OLED side rails framing the centered LCD on wide 19.5:9–21:9 phones in landscape. */
@Composable
private fun LandscapeSideRailBackdrop(
    viewport: LayoutBounds,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val leftRailW = (viewport.left.dp.toPx() - 6.dp.toPx()).coerceAtLeast(0f)
        val rightRailStart = (viewport.right.dp.toPx() + 6.dp.toPx()).coerceAtMost(size.width)
        val rightRailW = (size.width - rightRailStart).coerceAtLeast(0f)

        if (leftRailW > 0f) {
            drawRect(
                color = StageDeck,
                topLeft = Offset.Zero,
                size = androidx.compose.ui.geometry.Size(leftRailW, size.height),
            )
            drawLine(
                color = StageBezelBorder.copy(alpha = 0.55f),
                start = Offset(leftRailW, 0f),
                end = Offset(leftRailW, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }
        if (rightRailW > 0f) {
            drawRect(
                color = StageDeck,
                topLeft = Offset(rightRailStart, 0f),
                size = androidx.compose.ui.geometry.Size(rightRailW, size.height),
            )
            drawLine(
                color = StageBezelBorder.copy(alpha = 0.55f),
                start = Offset(rightRailStart, 0f),
                end = Offset(rightRailStart, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }
}

@Composable
private fun EmulatorHost(
    onSurfaceReady: (AndroidSurface) -> Unit,
    onSurfaceLost: (AndroidSurface) -> Unit,
    onPadMask: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            EmulatorSurfaceView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
        },
        update = { view -> view.bind(onSurfaceReady, onSurfaceLost, onPadMask) },
        onRelease = { view -> view.unbind() },
    )
}

private fun stripRomExtension(name: String): String =
    if (name.substringAfterLast('.', "").lowercase() in setOf("gba", "gb", "gbc")) {
        name.substringBeforeLast('.').ifBlank { name }
    } else {
        name
    }

@Composable
private fun noticeText(key: String): String = when (key) {
    "open_failed" -> stringResource(R.string.game_open_failed)
    "rom_missing" -> stringResource(R.string.game_rom_missing)
    "state_saved" -> stringResource(R.string.notice_state_saved)
    "state_loaded" -> stringResource(R.string.notice_state_loaded)
    "state_save_failed" -> stringResource(R.string.notice_state_save_failed)
    "state_load_failed" -> stringResource(R.string.notice_state_load_failed)
    "quick_saved" -> stringResource(R.string.notice_quick_saved)
    "quick_loaded" -> stringResource(R.string.notice_quick_loaded)
    "quick_failed" -> stringResource(R.string.notice_quick_failed)
    "restarted" -> stringResource(R.string.notice_restarted)
    "state_sync_bad_qr" -> stringResource(R.string.state_sync_bad_qr)
    "state_sync_empty" -> stringResource(R.string.state_sync_empty)
    "state_sync_failed" -> stringResource(R.string.sync_failed)
    "state_sync_complete" -> stringResource(R.string.sync_complete)
    "state_sync_local" -> stringResource(R.string.sync_applied_locally)
    "state_sync_wrong_rom" -> stringResource(R.string.sync_wrong_game)
    "state_sync_wrong_direction" -> stringResource(R.string.sync_wrong_direction)
    "state_sync_cancelled" -> stringResource(R.string.sync_not_applied)
    "sync_cancelled" -> stringResource(R.string.sync_cancelled)
    "sync_invalid_pairing" -> stringResource(R.string.sync_invalid_pairing)
    "battery_write_failed" -> stringResource(R.string.notice_battery_failed)
    else -> key
}
