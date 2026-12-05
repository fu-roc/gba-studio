package com.gbastudio.android.ui.game

import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable

import android.content.Context
import android.media.AudioManager
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import java.text.SimpleDateFormat
import java.util.Locale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbastudio.android.AppContainer
import com.gbastudio.android.R
import com.gbastudio.android.session.InputMask
import com.gbastudio.android.session.SessionState
import com.gbastudio.android.ui.theme.GbaStageTheme
import com.gbastudio.android.ui.theme.StageBezel
import com.gbastudio.android.ui.theme.StageBlack
import com.gbastudio.android.ui.theme.StageDeck
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun GameRoute(
    buttonVibration: Boolean,
    container: AppContainer,
    sha256: String,
    onExit: () -> Unit,
) {
    val viewModel: GameViewModel = viewModel(
        key = "game-$sha256",
        factory = GameViewModel.Factory(container, sha256),
    )
    val session by viewModel.session.collectAsStateWithLifecycle()
    val game by viewModel.game.collectAsStateWithLifecycle()
    val menuOpen by viewModel.menuOpen.collectAsStateWithLifecycle()
    var editingLayout by remember { mutableStateOf(false) }
    val slots by viewModel.slots.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val exitBlocked by viewModel.exitBlocked.collectAsStateWithLifecycle()
    val slotSync by viewModel.slotSync.collectAsStateWithLifecycle()
    val scanPrompt = stringResource(R.string.sync_scan_prompt)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::syncSlotFromQr)
    }

    val context = LocalContext.current
    DisposableEffect(Unit) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val listener = AudioManager.OnAudioFocusChangeListener { focused ->
            viewModel.setAudioFocus(focused == AudioManager.AUDIOFOCUS_GAIN)
        }
        val request = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_GAME)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(listener)
            .build()
        viewModel.setAudioFocus(audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        onDispose {
            audio.abandonAudioFocusRequest(request)
        }
    }

    LaunchedEffect(notice) {
        if (notice != null && notice != "rom_missing") {
            delay(2_000)
            viewModel.consumeNotice()
        }
    }

    BackHandler(enabled = session.state == SessionState.RUNNING || session.state == SessionState.PAUSED) {
        if (!busy) {
            if (editingLayout) editingLayout = false
            else if (menuOpen) viewModel.closeMenu(true) else viewModel.openMenu()
        }
    }

    GameScreen(
        buttonVibration = buttonVibration,
        title = game?.displayName ?: stringResource(R.string.game_loading),
        session = if (notice == "rom_missing") session.copy(state = SessionState.FAILED) else session,
        menuOpen = menuOpen,
        editingLayout = editingLayout,
        onEditLayout = { editingLayout = true },
        onFinishLayout = { editingLayout = false },
        slots = slots,
        busy = busy,
        notice = notice,
        onSurfaceReady = viewModel::attachSurface,
        onSurfaceLost = viewModel::detachSurface,
        onTouchMask = viewModel::setTouchMask,
        onGamepadMask = viewModel::setGamepadMask,
        onOpenMenu = viewModel::openMenu,
        onCloseMenu = viewModel::closeMenu,
        onSpeed = viewModel::setSpeed,
        onMuted = viewModel::setMuted,
        onSave = viewModel::saveState,
        onLoad = viewModel::loadState,
        onSync = viewModel::selectSlotSync,
        onExit = { viewModel.exit(onExited = onExit) },
    )
    slotSync?.let { selection ->
        AlertDialog(
            onDismissRequest = viewModel::cancelSlotSync,
            title = { Text(stringResource(R.string.state_sync_title, selection.slot)) },
            text = {
                Text(stringResource(when {
                    busy -> R.string.state_sync_wait
                    selection.confirmReplace -> R.string.state_sync_confirm
                    else -> R.string.state_sync_hint
                }))
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    if (selection.confirmReplace) viewModel.confirmSlotSync()
                    else scanner.launch(ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt(scanPrompt)
                        setBeepEnabled(false)
                        setOrientationLocked(false)
                    })
                }) {
                    Text(stringResource(if (selection.confirmReplace) R.string.menu_overwrite_action else R.string.sync_scan))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = viewModel::cancelSlotSync) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    if (exitBlocked) {
        AlertDialog(
            onDismissRequest = viewModel::dismissExitBlocked,
            title = { Text(stringResource(R.string.menu_exit_failed)) },
            text = { Text(stringResource(R.string.menu_exit_failed_body)) },
            confirmButton = {
                TextButton(onClick = { viewModel.exit(onExited = onExit) }) {
                    Text(stringResource(R.string.menu_retry))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.exit(discardUnsaved = true, onExited = onExit) }) {
                    Text(stringResource(R.string.menu_exit_without_save))
                }
            },
        )
    }
}

@Composable
fun GameScreen(
    buttonVibration: Boolean,
    title: String,
    session: com.gbastudio.android.session.SessionUiState,
    menuOpen: Boolean,
    editingLayout: Boolean,
    onEditLayout: () -> Unit,
    onFinishLayout: () -> Unit,
    slots: Map<Int, SlotInfo>,
    busy: Boolean,
    notice: String?,
    onSurfaceReady: (android.view.Surface) -> Unit,
    onSurfaceLost: (android.view.Surface) -> Unit,
    onTouchMask: (Int) -> Unit,
    onGamepadMask: (Int) -> Unit,
    onOpenMenu: () -> Unit,
    onCloseMenu: (Boolean) -> Unit,
    onSpeed: (Int) -> Unit,
    onMuted: (Boolean) -> Unit,
    onSave: (Int) -> Unit,
    onLoad: (Int) -> Unit,
    onSync: (Int) -> Unit,
    onExit: () -> Unit,
) {
    // While the menu is open the touch pad is released so no button stays held.
    val touchEnabled = !menuOpen && !editingLayout && session.state == SessionState.RUNNING
    val context = LocalContext.current
    val layoutPrefs = remember(context) { context.getSharedPreferences("game_layout", Context.MODE_PRIVATE) }
    val savedLayouts = remember(layoutPrefs) {
        mutableStateMapOf(
            false to layoutPrefs.readGameLayout(false),
            true to layoutPrefs.readGameLayout(true),
        )
    }
    val draftLayouts = remember(editingLayout) { mutableStateMapOf<Boolean, GameLayout>() }
    // The core reports its own picture size; the surface is laid out to exactly
    // that rectangle so the chrome never sits on top of the image.
    val ratio = if (session.height > 0) session.width.toFloat() / session.height else 3f / 2f

    GbaStageTheme {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(StageBlack, StageDeck, StageBlack)),
                ),
        ) {
            val landscape = maxWidth > maxHeight
            val layout = draftLayouts[landscape] ?: savedLayouts.getValue(landscape)
            // The picture is full-bleed and the pads float on top of it, the way a
            // phone is actually held: both thumbs live at the bottom corners of the
            // glass, not in a column down one side.
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                GameStage(
                    // The picture is centred in the band the pads leave free, so
                    // the dark glass is shared evenly above and below it instead
                    // of pooling in one half. Sideways the band at the bottom is
                    // deep enough for SELECT/START to sit clear of the game.
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = if (landscape) 0.dp else 56.dp,
                            bottom = if (landscape) 64.dp else 176.dp,
                        ),
                    alignTop = false,
                    state = session.state,
                    ratio = ratio,
                    screenScale = layout.screenScale,
                    onSurfaceReady = onSurfaceReady,
                    onSurfaceLost = onSurfaceLost,
                    onPadMask = onGamepadMask,
                    onExit = onExit,
                )
                // The pads are hidden, not just disabled, while the menu is up:
                // dimmed circles peeking out from under the dialog read as
                // leftover chrome rather than as a modal.
                if (!menuOpen || editingLayout) {
                    Controls(
                        buttonVibration = buttonVibration,
                        enabled = touchEnabled,
                        onMask = onTouchMask,
                        landscape = landscape,
                        editing = editingLayout,
                        layout = layout,
                        onControlMoved = { control, position ->
                            draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).let {
                                it.copy(positions = it.positions + (control to position))
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (editingLayout) {
                    LayoutEditor(
                        landscape = landscape,
                        scale = layout.screenScale,
                        onScale = { scale ->
                            draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(screenScale = scale)
                        },
                        onReset = { draftLayouts[landscape] = GameLayout() },
                        onCancel = onFinishLayout,
                        onSave = {
                            draftLayouts.forEach { (orientation, draft) ->
                                layoutPrefs.writeGameLayout(orientation, draft)
                                savedLayouts[orientation] = draft
                            }
                            onFinishLayout()
                        },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                } else TopBar(
                    title = title,
                    speed = session.speed,
                    muted = session.muted,
                    landscape = landscape,
                    onOpenMenu = onOpenMenu,
                )
                if (notice != null && !menuOpen) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 132.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = StageBezel,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        tonalElevation = 6.dp,
                    ) {
                        Text(
                            noticeText(notice),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        if (menuOpen && !editingLayout) {
            PauseMenu(
                title = title,
                session = session,
                slots = slots,
                busy = busy,
                notice = notice,
                onSpeed = onSpeed,
                onMuted = onMuted,
                onSave = onSave,
                onLoad = onLoad,
                onSync = onSync,
                onEditLayout = onEditLayout,
                onResume = { onCloseMenu(true) },
                onExit = onExit,
            )
        }
    }
}

@Composable
private fun noticeText(notice: String): String = when (notice) {
    "open_failed" -> stringResource(R.string.game_open_failed)
    "rom_missing" -> stringResource(R.string.game_rom_missing)
    "state_saved" -> stringResource(R.string.notice_state_saved)
    "state_loaded" -> stringResource(R.string.notice_state_loaded)
    "state_save_failed" -> stringResource(R.string.notice_state_save_failed)
    "state_load_failed" -> stringResource(R.string.notice_state_load_failed)
    "state_sync_bad_qr" -> stringResource(R.string.state_sync_bad_qr)
    "state_sync_empty" -> stringResource(R.string.state_sync_empty)
    "state_sync_failed" -> stringResource(R.string.sync_failed)
    "state_sync_complete" -> stringResource(R.string.sync_complete)
    "state_sync_local" -> stringResource(R.string.sync_applied_locally)
    "state_sync_wrong_rom" -> stringResource(R.string.sync_wrong_game)
    "state_sync_cancelled" -> stringResource(R.string.sync_not_applied)
    "battery_write_failed" -> stringResource(R.string.notice_battery_failed)
    else -> notice
}

@Composable
private fun LayoutEditor(
    landscape: Boolean,
    scale: Float,
    onScale: (Float) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 520.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = StageBezel,
        contentColor = Color.White,
        tonalElevation = 4.dp,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(
                stringResource(if (landscape) R.string.layout_landscape else R.string.layout_portrait),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(stringResource(R.string.layout_drag), style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.layout_screen_size, (scale * 100).roundToInt()),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.width(10.dp))
                Slider(
                    value = scale,
                    onValueChange = onScale,
                    valueRange = GameLayout.MIN_SCALE..1f,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onReset) { Text(stringResource(R.string.layout_reset)) }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                TextButton(onClick = onSave) { Text(stringResource(R.string.layout_save)) }
            }
        }
    }
}

/**
 * The picture itself, full-bleed. The SurfaceView is sized to the core's own
 * aspect ratio, so the renderer's letterbox never shows and the floating pads
 * simply sit over the margins.
 */
@Composable
private fun GameStage(
    state: SessionState,
    ratio: Float,
    screenScale: Float,
    alignTop: Boolean = false,
    onSurfaceReady: (android.view.Surface) -> Unit,
    onSurfaceLost: (android.view.Surface) -> Unit,
    onPadMask: (Int) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier,
        contentAlignment = if (alignTop) Alignment.TopCenter else Alignment.Center,
    ) {
        val frameWidth = minOf(maxWidth, maxHeight * ratio) * screenScale
        val frameHeight = frameWidth / ratio
        // A soft bloom so the picture sits in the dark instead of being pasted on.
        Box(
            Modifier
                .size(frameWidth * 1.10f, frameHeight * 1.18f)
                .background(
                    Brush.radialGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        EmulatorHost(
            modifier = Modifier
                .size(frameWidth, frameHeight)
                .clip(RoundedCornerShape(6.dp)),
            onSurfaceReady = onSurfaceReady,
            onSurfaceLost = onSurfaceLost,
            onPadMask = onPadMask,
        )
        Box(
            Modifier
                .size(frameWidth, frameHeight)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(6.dp),
                ),
        )
        if (state == SessionState.OPENING) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = StageBezel,
                tonalElevation = 4.dp,
            ) {
                Row(
                    Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        stringResource(R.string.game_loading),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
        if (state == SessionState.FAILED) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.game_open_failed),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onExit) { Text(stringResource(R.string.action_back)) }
            }
        }
    }
}

/**
 * Pause, title, and the current speed. Upright it floats above the picture,
 * where the bezel is empty. Sideways the picture fills the height, so the same
 * controls move into the left margin under the L shoulder, clear of both the
 * game and the thumbs.
 */
@Composable
private fun TopBar(
    title: String,
    speed: Int,
    muted: Boolean,
    landscape: Boolean,
    onOpenMenu: () -> Unit,
) {
    if (landscape) {
        Column(
            Modifier
                .padding(start = 18.dp, top = 76.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = StageBezel.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                tonalElevation = 3.dp,
            ) {
                IconButton(onClick = onOpenMenu, modifier = Modifier.size(46.dp)) {
                    Icon(
                        Icons.Filled.Pause,
                        contentDescription = stringResource(R.string.menu_open),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (muted) Chip(stringResource(R.string.menu_mute))
            if (speed != 1) Chip(speed.toString() + "x", accent = true)
        }
        return
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            shape = CircleShape,
            color = StageBezel.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            tonalElevation = 3.dp,
        ) {
            Row(
                Modifier.padding(start = 2.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onOpenMenu, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Filled.Pause,
                        contentDescription = stringResource(R.string.menu_open),
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = if (landscape) 200.dp else 190.dp),
                )
                if (muted) {
                    Spacer(Modifier.width(8.dp))
                    Chip(stringResource(R.string.menu_mute))
                }
                if (speed != 1) {
                    Spacer(Modifier.width(6.dp))
                    Chip(speed.toString() + "x", accent = true)
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, accent: Boolean = false) {
    Surface(
        shape = CircleShape,
        color = if (accent) MaterialTheme.colorScheme.secondary.copy(alpha = 0.20f)
        else Color.White.copy(alpha = 0.10f),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (accent) MaterialTheme.colorScheme.secondary
            else Color.White.copy(alpha = 0.80f),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
        )
    }
}

/**
 * Wraps the SurfaceView and keeps it at the console aspect ratio. Compose cannot
 * size a SurfaceView from the native side, so the ratio is applied here.
 */
@Composable
private fun EmulatorHost(
    onSurfaceReady: (android.view.Surface) -> Unit,
    onSurfaceLost: (android.view.Surface) -> Unit,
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

/**
 * The floating pads. A phone is held by both hands: the D-pad sits at the
 * bottom-left corner of the glass and the face buttons at the bottom-right,
 * where both thumbs already rest. Nothing is stacked in one column and nothing
 * needs a second hand.
 *
 * Upright, the shoulders move to the side edges where the index fingers close
 * around the phone. Sideways, the picture keeps a band of its own along the
 * bottom so SELECT/START never sit on top of the game.
 */
@Composable
private fun Controls(
    buttonVibration: Boolean,
    enabled: Boolean,
    onMask: (Int) -> Unit,
    landscape: Boolean,
    editing: Boolean,
    layout: GameLayout,
    onControlMoved: (TouchControl, Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The cross and the face buttons each read their own pointer stream, so a
    // thumb can roll from one button to the next without lifting. The pills are
    // plain press/release pairs.
    var directions by remember { mutableIntStateOf(0) }
    var face by remember { mutableIntStateOf(0) }
    val held = remember { mutableStateListOf<Int>() }
    val latestOnMask by rememberUpdatedState(onMask)
    val vibrationEnabled by rememberUpdatedState(buttonVibration)
    val view = LocalView.current
    var previousMask by remember { mutableIntStateOf(0) }

    fun emit() {
        var mask = directions or face
        for (bit in held) mask = mask or bit
        val nextMask = InputMask.normalize(mask)
        val newlyPressed = nextMask and previousMask.inv()
        previousMask = nextMask
        latestOnMask(nextMask)
        if (enabled && vibrationEnabled && newlyPressed != 0) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_PRESS)
        }
    }

    DisposableEffect(enabled) {
        if (!enabled) {
            held.clear()
            directions = 0
            face = 0
            previousMask = 0
            latestOnMask(0)
        }
        onDispose { }
    }

    val press: (Int) -> Unit = { bit -> held.add(bit); emit() }
    val release: (Int) -> Unit = { bit -> held.remove(bit); emit() }

    val padSide = if (landscape) 148.dp else 158.dp
    val faceSide = if (landscape) 132.dp else 148.dp
    val edge = if (landscape) 18.dp else 10.dp
    BoxWithConstraints(modifier) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight
        @Composable
        fun Place(
            control: TouchControl,
            width: Dp,
            height: Dp,
            x: Dp,
            y: Dp,
            content: @Composable () -> Unit,
        ) {
            PlacedControl(
                viewportWidth, viewportHeight, width, height, x, y,
                layout.positions[control], editing, { onControlMoved(control, it) }, content,
            )
        }

        Place(TouchControl.DIRECTIONS, padSide, padSide, edge, viewportHeight - edge - padSide) {
            DPad(enabled, directions, { directions = it; emit() }, side = padSide)
        }
        Place(TouchControl.FACE, faceSide, faceSide, viewportWidth - edge - faceSide, viewportHeight - edge - faceSide) {
            ActionPad(enabled, face, { face = it; emit() }, side = faceSide)
        }

        val centerWidth = if (landscape) 84.dp else 62.dp
        val centerHeight = if (landscape) 38.dp else 32.dp
        val centerX = (viewportWidth - centerWidth) / 2
        val centerY = viewportHeight - edge - centerHeight
        val centerSpacing = (centerWidth + 10.dp) / 2
        Place(
            TouchControl.SELECT, centerWidth, centerHeight,
            if (landscape) centerX - centerSpacing else centerX,
            if (landscape) centerY else centerY - centerHeight - 8.dp,
        ) {
            PillButton(stringResource(R.string.button_select), enabled, held.contains(InputMask.SELECT),
                { press(InputMask.SELECT) }, { release(InputMask.SELECT) }, Modifier.fillMaxWidth(), wide = landscape)
        }
        Place(
            TouchControl.START, centerWidth, centerHeight,
            if (landscape) centerX + centerSpacing else centerX, centerY,
        ) {
            PillButton(stringResource(R.string.button_start), enabled, held.contains(InputMask.START),
                { press(InputMask.START) }, { release(InputMask.START) }, Modifier.fillMaxWidth(), wide = landscape)
        }

        val shoulderWidth = if (landscape) 84.dp else 42.dp
        val shoulderHeight = if (landscape) 38.dp else 78.dp
        Place(
            TouchControl.L, shoulderWidth, shoulderHeight, edge,
            if (landscape) edge else viewportHeight - edge - padSide - 14.dp - shoulderHeight,
        ) {
            PillButton("L", enabled, held.contains(InputMask.L),
                { press(InputMask.L) }, { release(InputMask.L) }, wide = landscape, vertical = !landscape)
        }
        Place(
            TouchControl.R, shoulderWidth, shoulderHeight, viewportWidth - edge - shoulderWidth,
            if (landscape) edge else viewportHeight - edge - faceSide - 14.dp - shoulderHeight,
        ) {
            PillButton("R", enabled, held.contains(InputMask.R),
                { press(InputMask.R) }, { release(InputMask.R) }, wide = landscape, vertical = !landscape)
        }
    }
}

/**
 * One rounded cross drawn in a single canvas. The whole square is a touch
 * surface rather than four separate hit boxes: a finger that lands on an arm
 * reports that arm, a finger in the gap between two arms reports the diagonal,
 * and sliding the thumb walks the direction round instead of dropping it.
 */
@Composable
private fun DPad(
    enabled: Boolean,
    held: Int,
    onDirections: (Int) -> Unit,
    side: Dp = 132.dp,
    modifier: Modifier = Modifier,
) {
    val latest by rememberUpdatedState(onDirections)
    val pad = Color.White.copy(alpha = 0.13f)
    val glyphColor = Color.White.copy(alpha = 0.72f)
    val activeColor = MaterialTheme.colorScheme.primary

    Box(
        modifier
            .size(side)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    val fingers = mutableMapOf<PointerId, Int>()
                    while (true) {
                        val event = awaitPointerEvent()
                        var changed = false
                        for (change in event.changes) {
                            if (change.pressed) {
                                val bits = directionBits(change.position, size.width.toFloat())
                                if (fingers[change.id] != bits) {
                                    fingers[change.id] = bits
                                    changed = true
                                }
                            } else if (fingers.remove(change.id) != null) {
                                changed = true
                            }
                        }
                        if (changed) {
                            var mask = 0
                            for (bits in fingers.values) mask = mask or bits
                            latest(mask)
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension
            val a = s / 3f
            val r = CornerRadius(a * 0.34f, a * 0.34f)
            drawRoundRect(pad, topLeft = Offset(0f, a), size = Size(s, a), cornerRadius = r)
            drawRoundRect(pad, topLeft = Offset(a, 0f), size = Size(a, s), cornerRadius = r)

            val cx = s / 2f
            val cy = s / 2f
            val k = a * 0.20f
            val stroke = a * 0.11f
            val arrows = listOf(
                InputMask.UP to listOf(
                    Offset(cx - k, cy - a * 0.72f + k),
                    Offset(cx, cy - a * 0.72f),
                    Offset(cx + k, cy - a * 0.72f + k),
                ),
                InputMask.DOWN to listOf(
                    Offset(cx - k, cy + a * 0.72f - k),
                    Offset(cx, cy + a * 0.72f),
                    Offset(cx + k, cy + a * 0.72f - k),
                ),
                InputMask.LEFT to listOf(
                    Offset(cx - a * 0.72f + k, cy - k),
                    Offset(cx - a * 0.72f, cy),
                    Offset(cx - a * 0.72f + k, cy + k),
                ),
                InputMask.RIGHT to listOf(
                    Offset(cx + a * 0.72f - k, cy - k),
                    Offset(cx + a * 0.72f, cy),
                    Offset(cx + a * 0.72f - k, cy + k),
                ),
            )
            for ((bit, points) in arrows) {
                val active = (held and bit) != 0
                val tint = if (active) activeColor else glyphColor
                drawLine(tint, points[0], points[1], stroke, StrokeCap.Round)
                drawLine(tint, points[1], points[2], stroke, StrokeCap.Round)
            }
        }
    }
}

/**
 * Turns a finger position on the cross into direction bits. A press on an arm
 * is cardinal; a press in the notch between two arms is that diagonal, which is
 * how a real cross behaves and what GBA games expect when walking.
 */
private fun directionBits(position: Offset, side: Float): Int {
    val dx = position.x - side / 2f
    val dy = position.y - side / 2f
    val ax = kotlin.math.abs(dx)
    val ay = kotlin.math.abs(dy)
    // The centre of the cross is inert, like the pivot on the real thing.
    if (ax < side * 0.10f && ay < side * 0.10f) return 0
    val horizontal = if (dx < 0) InputMask.LEFT else InputMask.RIGHT
    val vertical = if (dy < 0) InputMask.UP else InputMask.DOWN
    return when {
        ax > ay * 1.6f -> horizontal
        ay > ax * 1.6f -> vertical
        else -> horizontal or vertical
    }
}

/**
 * B low-left, A up-right: the diagonal of a real GBA, which lets one thumb roll
 * between the two without moving the hand. Both buttons share one touch
 * surface, so rolling actually works instead of needing a lift.
 */
@Composable
private fun ActionPad(
    enabled: Boolean,
    held: Int,
    onFace: (Int) -> Unit,
    side: Dp = 124.dp,
    modifier: Modifier = Modifier,
) {
    val latest by rememberUpdatedState(onFace)
    Box(
        modifier
            .size(side)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    val fingers = mutableMapOf<PointerId, Int>()
                    while (true) {
                        val event = awaitPointerEvent()
                        var changed = false
                        for (change in event.changes) {
                            if (change.pressed) {
                                val bit = faceBit(change.position, size.width.toFloat())
                                if (fingers[change.id] != bit) {
                                    fingers[change.id] = bit
                                    changed = true
                                }
                            } else if (fingers.remove(change.id) != null) {
                                changed = true
                            }
                        }
                        if (changed) {
                            var mask = 0
                            for (bit in fingers.values) mask = mask or bit
                            latest(mask)
                        }
                    }
                }
            },
    ) {
        RoundButton(
            label = "B",
            pressed = (held and InputMask.B) != 0,
            modifier = Modifier.align(Alignment.BottomStart),
        )
        RoundButton(
            label = "A",
            pressed = (held and InputMask.A) != 0,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

/** Whichever face button is nearer to the finger wins; the split is the diagonal. */
private fun faceBit(position: Offset, side: Float): Int {
    val a = Offset(side * 0.75f, side * 0.25f)
    val b = Offset(side * 0.25f, side * 0.75f)
    return if ((position - a).getDistance() <= (position - b).getDistance()) {
        InputMask.A
    } else {
        InputMask.B
    }
}

@Composable
private fun RoundButton(
    label: String,
    pressed: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(66.dp),
        shape = CircleShape,
        color = if (pressed) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.13f),
        border = BorderStroke(
            1.dp,
            if (pressed) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.16f),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (pressed) MaterialTheme.colorScheme.onPrimary
                else Color.White.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun PillButton(
    label: String,
    enabled: Boolean,
    pressed: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    vertical: Boolean = false,
) {
    // The caller owns the width of the fill-width pills; the fixed shapes are
    // decided here so every shoulder and every SELECT/START matches.
    val shape = when {
        vertical -> Modifier.width(42.dp).height(78.dp)
        wide -> Modifier.width(84.dp).height(38.dp)
        else -> Modifier.height(32.dp)
    }
    Surface(
        modifier = modifier
            .then(shape)
            .hold(enabled, onPress, onRelease),
        shape = RoundedCornerShape(19.dp),
        color = if (pressed) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f),
        border = BorderStroke(
            1.dp,
            if (pressed) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (pressed) MaterialTheme.colorScheme.onPrimary
                else Color.White.copy(alpha = 0.78f),
                maxLines = 1,
            )
        }
    }
}

/**
 * A press-and-hold target. Compose has no press/release pair on click, so the
 * pointer stream is read directly: press registers immediately and every way of
 * leaving the button releases it.
 */
@Composable
private fun Modifier.hold(
    enabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
): Modifier {
    var pressed by remember { mutableStateOf(false) }
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    return this.pointerInput(enabled) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val down = event.changes.any { it.pressed }
                when (event.type) {
                    PointerEventType.Press -> if (enabled && !pressed) {
                        pressed = true
                        press()
                    }
                    PointerEventType.Release, PointerEventType.Exit -> if (pressed) {
                        pressed = false
                        release()
                    }
                    else -> if (!down && pressed) {
                        pressed = false
                        release()
                    }
                }
            }
        }
    }
}

@Composable
private fun PauseMenu(
    title: String,
    session: com.gbastudio.android.session.SessionUiState,
    slots: Map<Int, SlotInfo>,
    busy: Boolean,
    notice: String?,
    onSpeed: (Int) -> Unit,
    onMuted: (Boolean) -> Unit,
    onSave: (Int) -> Unit,
    onLoad: (Int) -> Unit,
    onSync: (Int) -> Unit,
    onEditLayout: () -> Unit,
    onResume: () -> Unit,
    onExit: () -> Unit,
) {
    // Saving over a filled slot is destructive, so it goes through a confirm
    // step; an empty slot saves immediately.
    var pendingOverwrite by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingLoad by rememberSaveable { mutableStateOf<Int?>(null) }
    var firstSlot by rememberSaveable { mutableStateOf(1) }
    Box(
        Modifier.fillMaxSize().background(Color(0xE6050609)).statusBarsPadding().navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints {
            // A phone held sideways has ~390 dp of height. Stacked, the body does
            // not fit and Resume ends up below the fold, so the slots move into a
            // column of their own and the dialog widens to match.
            val compact = maxHeight < 460.dp
            Surface(
                // Order matters: widthIn first caps the incoming constraint, then
                // fillMaxWidth fills that cap. Reversed, the cap is ignored and
                // the dialog stretches across a landscape phone.
                modifier = Modifier
                    .widthIn(max = if (compact) 560.dp else 460.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(28.dp),
                color = StageBezel,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 8.dp,
            ) {
                val header: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.menu_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                title,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = onEditLayout, enabled = !busy) {
                            Text(stringResource(R.string.layout_edit))
                        }
                    }
                }

                val speedBlock: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (compact) {
                            Text(stringResource(R.string.menu_speed), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(12.dp))
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(Modifier.padding(4.dp)) {
                                for (speed in listOf(1, 2, 4)) {
                                    Segment(
                                        label = "${speed}x",
                                        selected = session.speed == speed,
                                        onClick = { onSpeed(speed) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Surface(
                            onClick = { onMuted(!session.muted) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (session.muted) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (session.muted) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Text(
                                if (session.muted) stringResource(R.string.menu_unmute)
                                else stringResource(R.string.menu_mute),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (session.muted) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                }

                val slotsBlock: @Composable () -> Unit = {
                    val save = { slot: Int ->
                        if (slots[slot] == null) onSave(slot) else pendingOverwrite = slot
                    }
                    Column {
                        // Sideways the heading costs a row the layout cannot spare.
                        if (!compact) {
                            Text(
                                stringResource(R.string.menu_slots),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { firstSlot = 1 }, enabled = firstSlot != 1 && !busy) {
                                Text(stringResource(R.string.state_sync_slot_range, 1, 4))
                            }
                            TextButton(onClick = { firstSlot = 5 }, enabled = firstSlot != 5 && !busy) {
                                Text(stringResource(R.string.state_sync_slot_range, 5, 8))
                            }
                        }
                        if (compact) {
                            for (pair in (firstSlot..firstSlot + 3).chunked(2)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (slot in pair) {
                                        Box(Modifier.weight(1f)) {
                                            SlotRow(slot, slots[slot], busy, { save(slot) }, { pendingLoad = slot },
                                                onSync.takeIf { session.platform == "GBA" }?.let { { it(slot) } }, compact = true)
                                        }
                                    }
                                }
                            }
                        } else {
                            for (slot in firstSlot..firstSlot + 3) {
                                SlotRow(slot, slots[slot], busy, { save(slot) }, { pendingLoad = slot },
                                    onSync.takeIf { session.platform == "GBA" }?.let { { it(slot) } })
                            }
                        }
                    }
                }

                Column(
                    Modifier
                        .padding(horizontal = if (compact) 18.dp else 20.dp, vertical = if (compact) 14.dp else 20.dp),
                ) {
                    header()
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                        if (!compact) {
                            Text(stringResource(R.string.menu_speed), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(4.dp))
                        }
                        speedBlock()
                        Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                        slotsBlock()
                    }
                    if (notice != null) {
                        Text(
                            noticeText(notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (notice.endsWith("failed")) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onResume,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).height(if (compact) 46.dp else 52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.menu_resume), fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onExit,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).height(if (compact) 46.dp else 52.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(stringResource(R.string.menu_library))
                        }
                    }
                }
            }
        }
    }

    pendingLoad?.let { slot ->
        AlertDialog(
            onDismissRequest = { pendingLoad = null },
            title = { Text(stringResource(R.string.menu_load_title, slot)) },
            text = { Text(stringResource(R.string.menu_load_body)) },
            confirmButton = {
                TextButton(onClick = { pendingLoad = null; onLoad(slot) }) {
                    Text(stringResource(R.string.menu_slot_load))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingLoad = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val target = pendingOverwrite
    if (target != null) {
        AlertDialog(
            onDismissRequest = { pendingOverwrite = null },
            title = { Text(stringResource(R.string.menu_overwrite_title)) },
            text = { Text(stringResource(R.string.menu_overwrite_body)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingOverwrite = null
                    onSave(target)
                }) { Text(stringResource(R.string.menu_overwrite_action)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingOverwrite = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            containerColor = StageBezel,
        )
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun SlotRow(
    slot: Int,
    info: SlotInfo?,
    busy: Boolean,
    onSave: () -> Unit,
    onLoad: () -> Unit,
    onSync: (() -> Unit)?,
    compact: Boolean = false,
) {
    val stamp = info?.let {
        if (compact) shortDateFormat.format(Date(it.savedAt))
        else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it.savedAt))
    }
    val text: @Composable RowScope.() -> Unit = {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.menu_slot, slot),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stamp ?: stringResource(R.string.menu_slot_empty),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, top = if (compact) 0.dp else 4.dp, bottom = if (compact) 0.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            text()
            TextButton(onClick = onSave, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(stringResource(R.string.menu_slot_save))
            }
            TextButton(onClick = onLoad, enabled = info != null && !busy, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(stringResource(R.string.menu_slot_load))
            }
            if (onSync != null && compact) {
                IconButton(onClick = onSync, enabled = !busy, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Filled.Sync, contentDescription = stringResource(R.string.state_sync_action))
                }
            } else if (onSync != null) {
                TextButton(onClick = onSync, enabled = !busy, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(stringResource(R.string.state_sync_action))
                }
            }
        }
    }
}

private val shortDateFormat = SimpleDateFormat("M/d HH:mm", Locale.getDefault())
