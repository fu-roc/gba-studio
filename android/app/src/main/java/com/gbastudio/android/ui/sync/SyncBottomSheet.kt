package com.gbastudio.android.ui.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbastudio.android.R
import com.gbastudio.android.data.SaveSyncClient
import com.gbastudio.android.data.SyncPhase
import com.gbastudio.android.ui.theme.StudioHairlineDivider
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioMonoStyle
import com.gbastudio.android.ui.theme.StudioSurfaceCard
import com.gbastudio.android.ui.theme.StudioTheme

data class SyncSheetState(
    val title: String,
    val subtitle: String,
    val targetLabel: String,
    val busy: Boolean = false,
    val phase: SyncPhase? = null,
    val conflictMessage: String? = null,
    val confirmPrimaryLabel: String? = null,
    val confirmSecondaryLabel: String? = null,
    val initialPairingCode: String = "",
    val supportsManualDirection: Boolean = true,
    val errorMessage: String? = null,
    val successMessage: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuidedSyncBottomSheet(
    state: SyncSheetState,
    onScanQr: () -> Unit,
    onReceiveManual: (String) -> Unit,
    onSendManual: (String) -> Unit,
    onConfirmConflict: () -> Unit,
    onDeclineConflict: () -> Unit,
    onCancelTransfer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val studio = StudioTheme.colors
    var manualExpanded by rememberSaveable(state.targetLabel) { mutableStateOf(false) }
    var pairingCode by rememberSaveable(state.initialPairingCode, state.targetLabel) {
        mutableStateOf(state.initialPairingCode)
    }
    var maskPairing by rememberSaveable { mutableStateOf(false) }

    val trimmedCode = pairingCode.trim()
    val pairingValid = trimmedCode.isNotEmpty() && SaveSyncClient.parseManualPairing(trimmedCode) != null
    val showFormatError = trimmedCode.isNotEmpty() && !pairingValid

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
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            // Header row: QR studio badge, title/subtitle, target pill, and close control.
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
                            imageVector = StudioIcons.SyncQr,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.subtitle.isNotBlank()) {
                        Text(
                            text = state.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    modifier = Modifier.widthIn(max = 128.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = studio.mutedSurface,
                    border = BorderStroke(1.dp, studio.borderSubtle),
                ) {
                    Text(
                        text = state.targetLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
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

            Spacer(Modifier.height(14.dp))
            StudioHairlineDivider()
            Spacer(Modifier.height(16.dp))

            when {
                state.conflictMessage != null -> {
                    SyncConflictCard(
                        message = state.conflictMessage,
                        primaryLabel = state.confirmPrimaryLabel ?: stringResource(R.string.sync_replace_action),
                        secondaryLabel = state.confirmSecondaryLabel ?: stringResource(R.string.action_cancel),
                        busy = state.busy,
                        onConfirm = onConfirmConflict,
                        onDecline = onDeclineConflict,
                    )
                }

                state.busy -> {
                    SyncProgressCard(
                        phase = state.phase,
                        onCancel = onCancelTransfer,
                    )
                }

                else -> {
                    // Guided PC <-> Phone two-step card.
                    StudioSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = studio.mutedSurface,
                        borderColor = studio.borderSubtle,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sync_step_pc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.sync_step_scan),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    state.errorMessage?.let { msg ->
                        Spacer(Modifier.height(12.dp))
                        SyncStatusBanner(
                            message = msg,
                            isError = true,
                        )
                    }

                    state.successMessage?.let { msg ->
                        Spacer(Modifier.height(12.dp))
                        SyncStatusBanner(
                            message = msg,
                            isError = false,
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Button(
                        onClick = onScanQr,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = StudioIcons.SyncQr,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.sync_scan),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    TextButton(
                        onClick = { manualExpanded = !manualExpanded },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(
                            text = stringResource(
                                if (manualExpanded) R.string.sync_hide_manual else R.string.sync_manual,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    if (manualExpanded) {
                        Spacer(Modifier.height(6.dp))
                        StudioSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = MaterialTheme.colorScheme.surface,
                            borderColor = studio.borderSubtle,
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                OutlinedTextField(
                                    value = pairingCode,
                                    onValueChange = { pairingCode = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text(stringResource(R.string.sync_pairing)) },
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.sync_pairing_placeholder),
                                            style = StudioMonoStyle,
                                        )
                                    },
                                    textStyle = StudioMonoStyle.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    singleLine = true,
                                    isError = showFormatError,
                                    supportingText = if (showFormatError) {
                                        {
                                            Text(
                                                text = stringResource(R.string.sync_invalid_pairing),
                                                color = studio.statusDanger,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    visualTransformation = if (maskPairing) {
                                        PasswordVisualTransformation()
                                    } else {
                                        VisualTransformation.None
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { maskPairing = !maskPairing }) {
                                            Icon(
                                                imageVector = if (maskPairing) {
                                                    StudioIcons.VisibilityOn
                                                } else {
                                                    StudioIcons.VisibilityOff
                                                },
                                                contentDescription = stringResource(R.string.sync_toggle_visibility),
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                )

                                Spacer(Modifier.height(12.dp))

                                if (state.supportsManualDirection) {
                                    Text(
                                        text = stringResource(R.string.sync_direction_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = { onReceiveManual(trimmedCode) },
                                            enabled = pairingValid,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(46.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                        ) {
                                            Icon(
                                                imageVector = StudioIcons.Download,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.sync_receive_pc),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { onSendManual(trimmedCode) },
                                            enabled = pairingValid,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(46.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, studio.borderStrong),
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                        ) {
                                            Icon(
                                                imageVector = StudioIcons.Upload,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.sync_send_pc),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = { onReceiveManual(trimmedCode) },
                                        enabled = pairingValid,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = StudioIcons.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.sync_receive_pc))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncProgressCard(
    phase: SyncPhase?,
    onCancel: () -> Unit,
) {
    val studio = StudioTheme.colors
    val phaseRes = when (phase) {
        SyncPhase.CONNECTING, null -> R.string.sync_phase_connecting
        SyncPhase.WAITING_PEER -> R.string.sync_phase_waiting_peer
        SyncPhase.TRANSFERRING -> R.string.sync_phase_transferring
    }

    StudioSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = studio.mutedSurface,
        borderColor = studio.borderSubtle,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.4.dp,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(phaseRes),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, studio.borderStrong),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
private fun SyncConflictCard(
    message: String,
    primaryLabel: String,
    secondaryLabel: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDecline: () -> Unit,
) {
    val studio = StudioTheme.colors
    StudioSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = studio.statusPaused.copy(alpha = 0.12f),
        borderColor = studio.statusPaused.copy(alpha = 0.50f),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = StudioIcons.Warning,
                    contentDescription = null,
                    tint = studio.statusPaused,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, studio.borderStrong),
                ) {
                    Text(
                        text = secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onConfirm,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = primaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncStatusBanner(
    message: String,
    isError: Boolean,
) {
    val studio = StudioTheme.colors
    val tone = if (isError) studio.statusDanger else studio.statusRunning
    StudioSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = tone.copy(alpha = 0.12f),
        borderColor = tone.copy(alpha = 0.42f),
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isError) StudioIcons.Warning else StudioIcons.Check,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
