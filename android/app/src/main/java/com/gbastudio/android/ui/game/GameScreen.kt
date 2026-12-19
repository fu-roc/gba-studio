package com.gbastudio.android.ui.game

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbastudio.android.AppContainer
import com.gbastudio.android.R
import com.gbastudio.android.session.InputMask
import com.gbastudio.android.session.SessionState
import com.gbastudio.android.ui.theme.GbaStageTheme
import com.gbastudio.android.ui.theme.StageBezel
import com.gbastudio.android.ui.theme.StageBlack
import com.gbastudio.android.ui.theme.StageButtonBorder
import com.gbastudio.android.ui.theme.StageButtonFace
import com.gbastudio.android.ui.theme.StageDeck
import com.gbastudio.android.ui.theme.Terracotta
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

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
    buttonVibration: Boolean,
    defaultControlOpacity: Float,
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
    val view = LocalView.current

    // Enter immersive fullscreen while playing and restore system bars on leave.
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
        val request = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_GAME)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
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
        defaultControlOpacity = defaultControlOpacity,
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
                Text(
                    stringResource(
                        when {
                            busy -> R.string.state_sync_wait
                            selection.confirmReplace -> R.string.state_sync_confirm
                            else -> R.string.state_sync_hint
                        },
                    ),
                )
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
    defaultControlOpacity: Float,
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
    val touchEnabled = !menuOpen && !editingLayout && session.state == SessionState.RUNNING
    val context = LocalContext.current
    val layoutPrefs = remember(context) { context.getSharedPreferences("game_layout", Context.MODE_PRIVATE) }
    val savedLayouts = remember(layoutPrefs, defaultControlOpacity) {
        mutableStateMapOf(
            false to layoutPrefs.readGameLayout(false, defaultControlOpacity),
            true to layoutPrefs.readGameLayout(true, defaultControlOpacity),
        )
    }
    val draftLayouts = remember(editingLayout) { mutableStateMapOf<Boolean, GameLayout>() }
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
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                GameStage(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = if (landscape) 4.dp else 56.dp,
                            bottom = if (landscape) 58.dp else 176.dp,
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
                        controlScale = layout.controlScale,
                        controlOpacity = layout.controlOpacity,
                        onScale = { scale ->
                            draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(screenScale = scale)
                        },
                        onControlScale = { cs ->
                            draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(controlScale = cs)
                        },
                        onControlOpacity = { op ->
                            draftLayouts[landscape] = (draftLayouts[landscape] ?: layout).copy(controlOpacity = op)
                        },
                        onReset = {
                            draftLayouts[landscape] = GameLayout(controlOpacity = defaultControlOpacity)
                        },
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
                } else {
                    TopBar(
                        title = title,
                        speed = session.speed,
                        muted = session.muted,
                        landscape = landscape,
                        onCycleSpeed = {
                            val next = when (session.speed) {
                                1 -> 2
                                2 -> 4
                                else -> 1
                            }
                            onSpeed(next)
                        },
                        onToggleMute = { onMuted(!session.muted) },
                        onOpenMenu = onOpenMenu,
                    )
                }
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
    controlScale: Float,
    controlOpacity: Float,
    onScale: (Float) -> Unit,
    onControlScale: (Float) -> Unit,
    onControlOpacity: (Float) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .widthIn(max = 520.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = StageBezel.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, StageButtonBorder),
        contentColor = Color.White,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (landscape) R.string.layout_landscape else R.string.layout_portrait),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.layout_drag),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            EditorSliderRow(
                label = stringResource(R.string.layout_screen_size, (scale * 100).roundToInt()),
                value = scale,
                range = GameLayout.MIN_SCALE..1f,
                onValueChange = onScale,
            )
            EditorSliderRow(
                label = stringResource(R.string.layout_control_scale, (controlScale * 100).roundToInt()),
                value = controlScale,
                range = GameLayout.MIN_CONTROL_SCALE..GameLayout.MAX_CONTROL_SCALE,
                onValueChange = onControlScale,
            )
            EditorSliderRow(
                label = stringResource(R.string.layout_control_opacity, (controlOpacity * 100).roundToInt()),
                value = controlOpacity,
                range = GameLayout.MIN_OPACITY..1f,
                onValueChange = onControlOpacity,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onReset) { Text(stringResource(R.string.layout_reset)) }
                Row {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = onSave,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.layout_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(34.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(88.dp),
            maxLines = 1,
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
    }
}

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
        // Subtle ambient bloom behind the handheld screen.
        Box(
            Modifier
                .size(frameWidth * 1.12f, frameHeight * 1.18f)
                .background(
                    Brush.radialGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        EmulatorHost(
            modifier = Modifier
                .size(frameWidth, frameHeight)
                .clip(RoundedCornerShape(8.dp)),
            onSurfaceReady = onSurfaceReady,
            onSurfaceLost = onSurfaceLost,
            onPadMask = onPadMask,
        )
        // Recessed handheld LCD bezel frame.
        Box(
            Modifier
                .size(frameWidth, frameHeight)
                .border(
                    width = 1.5.dp,
                    color = StageButtonBorder.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(8.dp),
                ),
        )
        if (state == SessionState.OPENING) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = StageBezel,
                border = BorderStroke(1.dp, StageButtonBorder),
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
 * Floating HUD with one-tap Pause, Fast-Forward cycle (1×/2×/4×), and Mute toggle.
 */
@Composable
private fun TopBar(
    title: String,
    speed: Int,
    muted: Boolean,
    landscape: Boolean,
    onCycleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    if (landscape) {
        Column(
            Modifier.padding(start = 18.dp, top = 66.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HudCircleButton(onClick = onOpenMenu) {
                Icon(
                    Icons.Filled.Pause,
                    contentDescription = stringResource(R.string.menu_open),
                    modifier = Modifier.size(19.dp),
                )
            }
            HudSpeedButton(speed = speed, onClick = onCycleSpeed)
            HudCircleButton(onClick = onToggleMute, active = muted) {
                Icon(
                    if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.hud_mute_toggle),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        return
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 12.dp, end = 12.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            shape = CircleShape,
            color = StageBezel.copy(alpha = 0.84f),
            border = BorderStroke(1.dp, StageButtonBorder.copy(alpha = 0.8f)),
            tonalElevation = 4.dp,
        ) {
            Row(
                Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onOpenMenu, modifier = Modifier.size(40.dp)) {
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
                    modifier = Modifier.widthIn(max = 156.dp),
                )
                Spacer(Modifier.width(6.dp))
                HudSpeedPill(speed = speed, onClick = onCycleSpeed)
                IconButton(onClick = onToggleMute, modifier = Modifier.size(38.dp)) {
                    Icon(
                        if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.hud_mute_toggle),
                        tint = if (muted) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HudCircleButton(
    onClick: () -> Unit,
    active: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f) else StageBezel.copy(alpha = 0.78f),
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f) else StageButtonBorder.copy(alpha = 0.8f),
        ),
        contentColor = if (active) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.88f),
        modifier = Modifier.size(42.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun HudSpeedButton(speed: Int, onClick: () -> Unit) {
    val fast = speed > 1
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (fast) MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f) else StageBezel.copy(alpha = 0.78f),
        border = BorderStroke(
            1.dp,
            if (fast) MaterialTheme.colorScheme.secondary.copy(alpha = 0.8f) else StageButtonBorder.copy(alpha = 0.8f),
        ),
        modifier = Modifier.size(42.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "${speed}×",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (fast) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.84f),
            )
        }
    }
}

@Composable
private fun HudSpeedPill(speed: Int, onClick: () -> Unit) {
    val fast = speed > 1
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (fast) MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
        border = BorderStroke(
            1.dp,
            if (fast) MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f) else Color.Transparent,
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.FastForward,
                contentDescription = stringResource(R.string.hud_speed_toggle),
                tint = if (fast) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
                "${speed}×",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (fast) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.82f),
            )
        }
    }
}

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

    val scale = layout.controlScale
    val opacity = layout.controlOpacity
    val padSide = (if (landscape) 148.dp else 158.dp) * scale
    val faceSide = (if (landscape) 134.dp else 148.dp) * scale
    val edge = if (landscape) 18.dp else 12.dp

    BoxWithConstraints(modifier.alpha(opacity)) {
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
            ActionPad(enabled, face, { face = it; emit() }, side = faceSide, buttonDiameter = 64.dp * scale)
        }

        val centerWidth = (if (landscape) 84.dp else 64.dp) * scale
        val centerHeight = (if (landscape) 36.dp else 32.dp) * scale
        val centerX = (viewportWidth - centerWidth) / 2
        val centerY = viewportHeight - edge - centerHeight
        val centerSpacing = (centerWidth + 10.dp) / 2
        Place(
            TouchControl.SELECT, centerWidth, centerHeight,
            if (landscape) centerX - centerSpacing else centerX,
            if (landscape) centerY else centerY - centerHeight - 8.dp,
        ) {
            PillButton(
                label = stringResource(R.string.button_select),
                enabled = enabled,
                pressed = held.contains(InputMask.SELECT),
                onPress = { press(InputMask.SELECT) },
                onRelease = { release(InputMask.SELECT) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Place(
            TouchControl.START, centerWidth, centerHeight,
            if (landscape) centerX + centerSpacing else centerX, centerY,
        ) {
            PillButton(
                label = stringResource(R.string.button_start),
                enabled = enabled,
                pressed = held.contains(InputMask.START),
                onPress = { press(InputMask.START) },
                onRelease = { release(InputMask.START) },
                modifier = Modifier.fillMaxSize(),
            )
        }

        val shoulderWidth = (if (landscape) 86.dp else 44.dp) * scale
        val shoulderHeight = (if (landscape) 38.dp else 76.dp) * scale
        Place(
            TouchControl.L, shoulderWidth, shoulderHeight, edge,
            if (landscape) edge else viewportHeight - edge - padSide - 14.dp - shoulderHeight,
        ) {
            PillButton(
                label = "L",
                enabled = enabled,
                pressed = held.contains(InputMask.L),
                onPress = { press(InputMask.L) },
                onRelease = { release(InputMask.L) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Place(
            TouchControl.R, shoulderWidth, shoulderHeight, viewportWidth - edge - shoulderWidth,
            if (landscape) edge else viewportHeight - edge - faceSide - 14.dp - shoulderHeight,
        ) {
            PillButton(
                label = "R",
                enabled = enabled,
                pressed = held.contains(InputMask.R),
                onPress = { press(InputMask.R) },
                onRelease = { release(InputMask.R) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Tactile retro D-pad with recessed housing, subtle rim highlight, and concave pivot dimple.
 */
@Composable
private fun DPad(
    enabled: Boolean,
    held: Int,
    onDirections: (Int) -> Unit,
    side: Dp = 148.dp,
    modifier: Modifier = Modifier,
) {
    val latest by rememberUpdatedState(onDirections)
    val baseFill = StageButtonFace.copy(alpha = 0.88f)
    val rimColor = StageButtonBorder.copy(alpha = 0.90f)
    val glyphColor = Color.White.copy(alpha = 0.68f)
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
            val r = CornerRadius(a * 0.30f, a * 0.30f)

            // Subtle circular recessed well behind the cross.
            drawCircle(
                color = Color.Black.copy(alpha = 0.34f),
                radius = s * 0.48f,
                center = Offset(s / 2f, s / 2f),
            )

            // Cross arms body.
            drawRoundRect(baseFill, topLeft = Offset(0f, a), size = Size(s, a), cornerRadius = r)
            drawRoundRect(baseFill, topLeft = Offset(a, 0f), size = Size(a, s), cornerRadius = r)

            // Tactile edge outline.
            drawRoundRect(rimColor, topLeft = Offset(0f, a), size = Size(s, a), cornerRadius = r, style = Stroke(width = 2.2f))
            drawRoundRect(rimColor, topLeft = Offset(a, 0f), size = Size(a, s), cornerRadius = r, style = Stroke(width = 2.2f))
            // Inner center patch to blend overlapping strokes seamlessly.
            drawRect(baseFill, topLeft = Offset(a + 1f, a + 1f), size = Size(a - 2f, a - 2f))

            // Concave center pivot dimple.
            val cx = s / 2f
            val cy = s / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = a * 0.34f,
                ),
                radius = a * 0.34f,
                center = Offset(cx, cy),
            )

            val k = a * 0.19f
            val stroke = a * 0.105f
            val arrows = listOf(
                InputMask.UP to listOf(
                    Offset(cx - k, cy - a * 0.74f + k),
                    Offset(cx, cy - a * 0.74f),
                    Offset(cx + k, cy - a * 0.74f + k),
                ),
                InputMask.DOWN to listOf(
                    Offset(cx - k, cy + a * 0.74f - k),
                    Offset(cx, cy + a * 0.74f),
                    Offset(cx + k, cy + a * 0.74f - k),
                ),
                InputMask.LEFT to listOf(
                    Offset(cx - a * 0.74f + k, cy - k),
                    Offset(cx - a * 0.74f, cy),
                    Offset(cx - a * 0.74f + k, cy + k),
                ),
                InputMask.RIGHT to listOf(
                    Offset(cx + a * 0.74f - k, cy - k),
                    Offset(cx + a * 0.74f, cy),
                    Offset(cx + a * 0.74f - k, cy + k),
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

private fun directionBits(position: Offset, side: Float): Int {
    val dx = position.x - side / 2f
    val dy = position.y - side / 2f
    val ax = kotlin.math.abs(dx)
    val ay = kotlin.math.abs(dy)
    if (ax < side * 0.10f && ay < side * 0.10f) return 0
    val horizontal = if (dx < 0) InputMask.LEFT else InputMask.RIGHT
    val vertical = if (dy < 0) InputMask.UP else InputMask.DOWN
    return when {
        ax > ay * 1.6f -> horizontal
        ay > ax * 1.6f -> vertical
        else -> horizontal or vertical
    }
}

@Composable
private fun ActionPad(
    enabled: Boolean,
    held: Int,
    onFace: (Int) -> Unit,
    side: Dp = 136.dp,
    buttonDiameter: Dp = 64.dp,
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
            accentColor = Terracotta,
            diameter = buttonDiameter,
            modifier = Modifier.align(Alignment.BottomStart),
        )
        RoundButton(
            label = "A",
            pressed = (held and InputMask.A) != 0,
            accentColor = MaterialTheme.colorScheme.primary,
            diameter = buttonDiameter,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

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
    accentColor: Color,
    diameter: Dp,
    modifier: Modifier = Modifier,
) {
    val bgBrush = if (pressed) {
        Brush.verticalGradient(listOf(accentColor, accentColor.copy(alpha = 0.85f)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF28352E), StageButtonFace))
    }
    Box(
        modifier = modifier
            .size(diameter)
            .clip(CircleShape)
            .background(bgBrush)
            .border(
                width = 1.5.dp,
                color = if (pressed) accentColor else StageButtonBorder,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (pressed) Color(0xFF0A140E) else Color.White.copy(alpha = 0.88f),
        )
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
) {
    val accent = MaterialTheme.colorScheme.primary
    val bgBrush = if (pressed) {
        Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.85f)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF232F29), StageButtonFace))
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bgBrush)
            .border(
                width = 1.2.dp,
                color = if (pressed) accent else StageButtonBorder,
                shape = RoundedCornerShape(18.dp),
            )
            .hold(enabled, onPress, onRelease),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (pressed) Color(0xFF0A140E) else Color.White.copy(alpha = 0.82f),
            maxLines = 1,
        )
    }
}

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
    var pendingOverwrite by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingLoad by rememberSaveable { mutableStateOf<Int?>(null) }
    var firstSlot by rememberSaveable { mutableStateOf(1) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xE6050806))
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints {
            val compact = maxHeight < 460.dp
            Surface(
                modifier = Modifier
                    .widthIn(max = if (compact) 580.dp else 460.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(26.dp),
                color = StageBezel,
                border = BorderStroke(1.dp, StageButtonBorder),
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
                        Surface(
                            onClick = onEditLayout,
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            color = StageButtonFace,
                            border = BorderStroke(1.dp, StageButtonBorder),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.layout_edit),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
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
                            shape = RoundedCornerShape(14.dp),
                            color = StageDeck,
                            border = BorderStroke(1.dp, StageButtonBorder.copy(alpha = 0.6f)),
                        ) {
                            Row(Modifier.padding(4.dp)) {
                                for (speed in listOf(1, 2, 4)) {
                                    Segment(
                                        label = "${speed}×",
                                        selected = session.speed == speed,
                                        onClick = { onSpeed(speed) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Surface(
                            onClick = { onMuted(!session.muted) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (session.muted) MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
                            else StageDeck,
                            border = BorderStroke(
                                1.dp,
                                if (session.muted) MaterialTheme.colorScheme.secondary
                                else StageButtonBorder.copy(alpha = 0.7f),
                            ),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (session.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = if (session.muted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (session.muted) stringResource(R.string.menu_unmute)
                                    else stringResource(R.string.menu_mute),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (session.muted) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                val slotsBlock: @Composable () -> Unit = {
                    val save = { slot: Int ->
                        if (slots[slot] == null) onSave(slot) else pendingOverwrite = slot
                    }
                    Column {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (!compact) {
                                Text(
                                    stringResource(R.string.menu_slots),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = StageDeck,
                                border = BorderStroke(1.dp, StageButtonBorder.copy(alpha = 0.5f)),
                            ) {
                                Row(Modifier.padding(3.dp)) {
                                    Segment(
                                        label = stringResource(R.string.state_sync_slot_range, 1, 4),
                                        selected = firstSlot == 1,
                                        onClick = { if (!busy) firstSlot = 1 },
                                        horizontalPadding = 12.dp,
                                    )
                                    Segment(
                                        label = stringResource(R.string.state_sync_slot_range, 5, 8),
                                        selected = firstSlot == 5,
                                        onClick = { if (!busy) firstSlot = 5 },
                                        horizontalPadding = 12.dp,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        if (compact) {
                            for (pair in (firstSlot..firstSlot + 3).chunked(2)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (slot in pair) {
                                        Box(Modifier.weight(1f)) {
                                            SlotRow(
                                                slot, slots[slot], busy, { save(slot) }, { pendingLoad = slot },
                                                onSync.takeIf { session.platform == "GBA" }?.let { { it(slot) } },
                                                compact = true,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            for (slot in firstSlot..firstSlot + 3) {
                                SlotRow(
                                    slot, slots[slot], busy, { save(slot) }, { pendingLoad = slot },
                                    onSync.takeIf { session.platform == "GBA" }?.let { { it(slot) } },
                                )
                            }
                        }
                    }
                }

                Column(
                    Modifier.padding(
                        horizontal = if (compact) 18.dp else 20.dp,
                        vertical = if (compact) 14.dp else 20.dp,
                    ),
                ) {
                    header()
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
                        if (!compact) {
                            Text(
                                stringResource(R.string.menu_speed),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        speedBlock()
                        Spacer(Modifier.height(if (compact) 10.dp else 18.dp))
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

                    Spacer(Modifier.height(if (compact) 10.dp else 18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onResume,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).height(if (compact) 46.dp else 50.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.menu_resume), fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onExit,
                            enabled = !busy,
                            modifier = Modifier.weight(1f).height(if (compact) 46.dp else 50.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, StageButtonBorder),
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
private fun Segment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    horizontalPadding: Dp = 15.dp,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 6.dp),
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
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(
                    if (info != null) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                ),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.menu_slot, slot),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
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
        shape = RoundedCornerShape(14.dp),
        color = StageDeck.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, StageButtonBorder.copy(alpha = 0.45f)),
    ) {
        Row(
            Modifier.padding(
                start = 12.dp,
                end = 4.dp,
                top = if (compact) 2.dp else 4.dp,
                bottom = if (compact) 2.dp else 4.dp,
            ),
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
                IconButton(onClick = onSync, enabled = !busy, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Sync, contentDescription = stringResource(R.string.state_sync_action), modifier = Modifier.size(18.dp))
                }
            } else if (onSync != null) {
                TextButton(onClick = onSync, enabled = !busy, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(stringResource(R.string.state_sync_action))
                }
            }
        }
    }
}

private val shortDateFormat = SimpleDateFormat("M/d HH:mm", Locale.getDefault())
