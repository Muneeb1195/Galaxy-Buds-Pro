@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package dev.pk.budspro.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.pk.budspro.Buds
import dev.pk.budspro.FotaSource
import dev.pk.budspro.FotaState
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.FotaError
import dev.pk.budspro.protocol.FotaStage
import dev.pk.budspro.ui.icons.BudsIcons

/**
 * Interactive bottom footer card displaying decoded Samsung firmware version (e.g., R190XXU0AVF1)
 * and opening the Material 3 Expressive Software Update bottom sheet.
 */
@Composable
fun SoftwareUpdateFooterCard(
    state: BudsState,
    fotaState: FotaState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val checkResult = (fotaState as? FotaState.Idle)?.checkResult
    val hasUpdate = checkResult?.isUpdateAvailable == true
    val primaryLine = state.swVersion?.let { stringResource(R.string.firmware_footer_version, it) }
        ?: stringResource(R.string.section_software_update)
    val secondaryLine = state.build?.let {
        stringResource(R.string.firmware_footer_build, it, state.extRevision ?: 0)
    } ?: stringResource(R.string.update_version_unknown)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (hasUpdate) cs.primaryContainer else cs.surfaceContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .testTag("software_update_footer_card"),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (hasUpdate) cs.primary else cs.secondaryContainer),
            ) {
                Icon(
                    imageVector = BudsIcons.SystemUpdate,
                    contentDescription = null,
                    tint = if (hasUpdate) cs.onPrimary else cs.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = primaryLine,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (hasUpdate) cs.onPrimaryContainer else cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasUpdate) {
                        Surface(shape = CircleShape, color = cs.primary) {
                            Text(
                                text = stringResource(R.string.update_badge_available),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = secondaryLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasUpdate) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = BudsIcons.ChevronRight,
                contentDescription = stringResource(R.string.section_software_update),
                tint = if (hasUpdate) cs.onPrimaryContainer else cs.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Full Samsung Galaxy Buds Pro (SM-R190) FOTA Software Update bottom sheet supporting:
 * - On-demand Samsung official version check & download
 * - Local `.bin` selection via zero-permission Android SAF
 * - Strict pre-flight safety checklist & confirmation gate
 * - Live RFCOMM transfer progress with M3E wavy indicator
 */
@Composable
fun SoftwareUpdateSheet(
    state: BudsState,
    connected: Boolean,
    fotaState: FotaState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isFlashing = fotaState is FotaState.Transferring
    var showConfirmDialog by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { !isFlashing },
    )
    val binPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) Buds.loadLocalFirmware(context, uri)
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isFlashing) onDismiss() },
        sheetState = sheetState,
        containerColor = cs.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.primaryContainer),
                ) {
                    Icon(
                        imageVector = BudsIcons.SystemUpdate,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_software_update),
                        style = MaterialTheme.typography.titleLarge,
                        color = cs.onSurface,
                    )
                    Text(
                        text = state.swVersion ?: state.build ?: stringResource(R.string.update_version_unknown),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            AnimatedContent(targetState = fotaState, label = "fota_stage_content") { current ->
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (current) {
                        is FotaState.Idle -> {
                            IdleUpdateContent(
                                current = current,
                                onCheck = Buds::checkFirmwareUpdate,
                                onDownload = Buds::downloadLatestFirmware,
                                onPickLocal = { binPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                            )
                        }
                        FotaState.Checking -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                            ) {
                                LoadingIndicator(modifier = Modifier.size(32.dp))
                                Text(
                                    text = stringResource(R.string.update_checking),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                        is FotaState.Downloading -> {
                            val pct = (current.progress * 100).toInt().coerceIn(0, 100)
                            Text(
                                text = stringResource(R.string.update_downloading, pct),
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onSurface,
                            )
                            LinearWavyProgressIndicator(
                                progress = { current.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                onClick = Buds::cancelFirmwareFlash,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("fota_cancel_download_button"),
                            ) {
                                Text(stringResource(R.string.update_cancel))
                            }
                        }
                        is FotaState.ReadyToFlash -> {
                            ReadyToFlashContent(
                                ready = current,
                                state = state,
                                connected = connected,
                                onStart = { showConfirmDialog = true },
                                onCancel = Buds::cancelFirmwareFlash,
                            )
                        }
                        is FotaState.Transferring -> {
                            TransferringContent(transfer = current, onCancel = Buds::cancelFirmwareFlash)
                        }
                        is FotaState.Succeeded -> {
                            ExpressiveHintBanner(
                                text = stringResource(R.string.update_success_body),
                                icon = BudsIcons.CheckCircle,
                                containerColor = cs.secondaryContainer,
                                contentColor = cs.onSecondaryContainer,
                            )
                            Button(
                                onClick = {
                                    Buds.dismissFotaErrorOrResult()
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("fota_done_button"),
                            ) {
                                Text(stringResource(R.string.update_done))
                            }
                        }
                        is FotaState.Failed -> {
                            ExpressiveHintBanner(
                                text = fotaErrorText(current.error),
                                icon = BudsIcons.WarningAmber,
                                containerColor = cs.errorContainer,
                                contentColor = cs.onErrorContainer,
                            )
                            FilledTonalButton(
                                onClick = Buds::dismissFotaErrorOrResult,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("fota_retry_button"),
                            ) {
                                Text(stringResource(R.string.update_check_action))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            icon = { Icon(BudsIcons.WarningAmber, contentDescription = null) },
            title = { Text(stringResource(R.string.update_confirm_title)) },
            text = { Text(stringResource(R.string.update_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        Buds.startFirmwareFlash(context)
                    },
                    modifier = Modifier.testTag("fota_confirm_proceed_button"),
                ) {
                    Text(stringResource(R.string.update_confirm_proceed))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text(stringResource(R.string.update_cancel))
                }
            },
        )
    }
}

@Composable
private fun IdleUpdateContent(
    current: FotaState.Idle,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onPickLocal: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    current.error?.let { err ->
        ExpressiveHintBanner(
            text = fotaErrorText(err),
            icon = BudsIcons.WarningAmber,
            containerColor = cs.errorContainer,
            contentColor = cs.onErrorContainer,
        )
    }

    current.checkResult?.let { result ->
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (result.isUpdateAvailable) cs.primaryContainer else cs.secondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (result.isUpdateAvailable) {
                        stringResource(R.string.update_available_title, result.latestVersion)
                    } else {
                        stringResource(R.string.update_up_to_date_title)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (result.isUpdateAvailable) cs.onPrimaryContainer else cs.onSecondaryContainer,
                )
                Text(
                    text = if (result.isUpdateAvailable) {
                        stringResource(R.string.update_available_subtitle)
                    } else {
                        stringResource(R.string.update_up_to_date_subtitle, result.latestVersion)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.isUpdateAvailable) {
                        cs.onPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        cs.onSecondaryContainer.copy(alpha = 0.85f)
                    },
                )
                Text(
                    text = stringResource(
                        when (result.source) {
                            FotaSource.SAMSUNG_FOTA -> R.string.update_source_samsung
                            FotaSource.GITHUB_ARCHIVE -> R.string.update_source_github
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (result.isUpdateAvailable) {
                        cs.onPrimaryContainer.copy(alpha = 0.72f)
                    } else {
                        cs.onSecondaryContainer.copy(alpha = 0.72f)
                    },
                )
                if (result.isUpdateAvailable) {
                    Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("fota_download_button"),
                    ) {
                        Icon(BudsIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.update_download_action))
                    }
                }
            }
        }
    }

    Button(
        onClick = onCheck,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("fota_check_updates_button"),
    ) {
        Icon(BudsIcons.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.update_check_action))
    }

    FilledTonalButton(
        onClick = onPickLocal,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("fota_pick_local_bin_button"),
    ) {
        Icon(BudsIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.update_local_action))
    }
}

@Composable
private fun ReadyToFlashContent(
    ready: FotaState.ReadyToFlash,
    state: BudsState,
    connected: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sizeLabel = String.format("%.1f MB", ready.binary.totalSize / (1024f * 1024f))
    val coupledOk = connected && state.coupled && state.batteryL != null && state.batteryR != null
    val batteryOk = (state.batteryL ?: 0) >= Buds.FOTA_MIN_BATTERY && (state.batteryR ?: 0) >= Buds.FOTA_MIN_BATTERY
    val canStart = coupledOk && batteryOk

    ExpressiveHintBanner(
        text = stringResource(
            R.string.update_package_verified,
            ready.sourceLabel,
            ready.binary.segments.size,
            sizeLabel,
        ),
        icon = BudsIcons.CheckCircle,
        containerColor = cs.secondaryContainer,
        contentColor = cs.onSecondaryContainer,
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.update_safety_title),
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
            )
            SafetyCheckRow(passed = coupledOk, text = stringResource(R.string.update_check_coupled))
            SafetyCheckRow(passed = batteryOk, text = stringResource(R.string.update_check_battery))
            SafetyCheckRow(passed = connected, text = stringResource(R.string.update_check_case))
        }
    }

    Button(
        onClick = onStart,
        enabled = canStart,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("fota_start_install_button"),
    ) {
        Text(stringResource(R.string.update_start_action))
    }

    OutlinedButton(
        onClick = onCancel,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("fota_cancel_ready_button"),
    ) {
        Text(stringResource(R.string.update_cancel))
    }
}

@Composable
private fun SafetyCheckRow(passed: Boolean, text: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (passed) BudsIcons.CheckCircle else BudsIcons.WarningAmber,
            contentDescription = null,
            tint = if (passed) cs.primary else cs.error,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (passed) cs.onSurface else cs.error,
        )
    }
}

@Composable
private fun TransferringContent(
    transfer: FotaState.Transferring,
    onCancel: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val pct = (transfer.progress * 100).toInt().coerceIn(0, 100)
    val stageLabel = when (transfer.stage) {
        FotaStage.OPENING_SESSION -> stringResource(R.string.update_stage_opening)
        FotaStage.STREAMING_DATA -> stringResource(R.string.update_stage_streaming, pct)
        FotaStage.VERIFYING_COPY -> stringResource(R.string.update_stage_verifying)
        FotaStage.REBOOTING -> stringResource(R.string.update_stage_rebooting)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.tertiary.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stageLabel,
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface,
            )
            if (transfer.stage == FotaStage.STREAMING_DATA) {
                LinearWavyProgressIndicator(
                    progress = { transfer.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = cs.tertiary,
                    trackColor = cs.surfaceContainerHighest,
                )
                Text(
                    text = stringResource(
                        R.string.update_transfer_meta,
                        transfer.currentSegment,
                        transfer.totalSegments,
                        transfer.bytesPerSec,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp), color = cs.tertiary)
                    Text(
                        text = stringResource(R.string.update_confirm_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (transfer.canCancel) {
        Spacer(Modifier.height(2.dp))
        OutlinedButton(
            onClick = onCancel,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("fota_cancel_transfer_button"),
        ) {
            Text(stringResource(R.string.update_cancel))
        }
    }
}

@Composable
private fun fotaErrorText(error: FotaError): String = when (error) {
    is FotaError.Network -> if (error.detail.isNullOrBlank()) {
        stringResource(R.string.update_error_network)
    } else {
        stringResource(R.string.update_error_network_detail, error.detail)
    }
    FotaError.InvalidBinary -> stringResource(R.string.update_error_invalid_binary)
    FotaError.WrongModel -> stringResource(R.string.update_error_wrong_model)
    FotaError.LowBattery -> stringResource(R.string.update_error_battery)
    FotaError.NotCoupled -> stringResource(R.string.update_error_coupled)
    FotaError.Disconnected -> stringResource(R.string.update_error_disconnected)
    FotaError.Timeout -> stringResource(R.string.update_error_timeout)
    FotaError.Cancelled -> stringResource(R.string.update_error_cancelled)
    is FotaError.SessionRejected -> stringResource(R.string.update_error_session, error.code)
    is FotaError.TransferRejected -> stringResource(R.string.update_error_transfer, error.code)
}

/**
 * Centered modal pop-up displaying live firmware transfer progress and final completion/error state
 * inside the app without requiring notification permissions.
 */
@Composable
fun FirmwareTransferPopupDialog(
    state: BudsState,
    fotaState: FotaState,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isFlashing = fotaState is FotaState.Transferring

    Dialog(
        onDismissRequest = { if (!isFlashing) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isFlashing,
            dismissOnClickOutside = !isFlashing,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .testTag("fota_progress_popup"),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                when (fotaState) {
                                    is FotaState.Failed -> cs.errorContainer
                                    is FotaState.Succeeded -> cs.secondaryContainer
                                    else -> cs.tertiaryContainer
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = when (fotaState) {
                                is FotaState.Failed -> BudsIcons.WarningAmber
                                is FotaState.Succeeded -> BudsIcons.CheckCircle
                                else -> BudsIcons.SystemUpdate
                            },
                            contentDescription = null,
                            tint = when (fotaState) {
                                is FotaState.Failed -> cs.onErrorContainer
                                is FotaState.Succeeded -> cs.onSecondaryContainer
                                else -> cs.onTertiaryContainer
                            },
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.section_software_update),
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface,
                        )
                        Text(
                            text = state.swVersion ?: state.build ?: stringResource(R.string.update_version_unknown),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }

                AnimatedContent(targetState = fotaState, label = "fota_popup_content") { current ->
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (current) {
                            is FotaState.Transferring -> {
                                TransferringContent(
                                    transfer = current,
                                    onCancel = Buds::cancelFirmwareFlash,
                                )
                            }
                            is FotaState.Succeeded -> {
                                ExpressiveHintBanner(
                                    text = stringResource(R.string.update_success_body),
                                    icon = BudsIcons.CheckCircle,
                                    containerColor = cs.secondaryContainer,
                                    contentColor = cs.onSecondaryContainer,
                                )
                                Button(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag("fota_popup_done_button"),
                                ) {
                                    Text(stringResource(R.string.update_done))
                                }
                            }
                            is FotaState.Failed -> {
                                ExpressiveHintBanner(
                                    text = fotaErrorText(current.error),
                                    icon = BudsIcons.WarningAmber,
                                    containerColor = cs.errorContainer,
                                    contentColor = cs.onErrorContainer,
                                )
                                FilledTonalButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("fota_popup_dismiss_button"),
                                ) {
                                    Text(stringResource(R.string.update_close))
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}
