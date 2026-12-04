@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package dev.pk.budspro.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.pk.budspro.Buds
import dev.pk.budspro.FirmwareUpdateStatus
import dev.pk.budspro.FotaSource
import dev.pk.budspro.FotaState
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.FirmwareVersionRelation
import dev.pk.budspro.ui.icons.BudsIcons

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
            ExpressiveModalHeader(
                icon = BudsIcons.SystemUpdate,
                title = stringResource(R.string.section_software_update),
                subtitle = state.swVersion ?: state.build ?: stringResource(R.string.update_version_unknown),
            )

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
                        is FotaState.Transferring -> Unit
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
        val (containerColor, contentColor, titleColor) = when (result.status) {
            FirmwareUpdateStatus.UPDATE_AVAILABLE -> Triple(
                cs.primaryContainer,
                cs.onPrimaryContainer,
                cs.onPrimaryContainer,
            )
            FirmwareUpdateStatus.UP_TO_DATE -> Triple(
                cs.secondaryContainer,
                cs.onSecondaryContainer,
                cs.onSecondaryContainer,
            )
            FirmwareUpdateStatus.CURRENT_VERSION_UNKNOWN -> Triple(
                cs.surfaceContainerHighest,
                cs.onSurfaceVariant,
                cs.onSurface,
            )
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("fota_check_result_card"),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = when (result.status) {
                        FirmwareUpdateStatus.UPDATE_AVAILABLE ->
                            stringResource(R.string.update_available_title, result.latestVersion)
                        FirmwareUpdateStatus.UP_TO_DATE ->
                            stringResource(R.string.update_up_to_date_title)
                        FirmwareUpdateStatus.CURRENT_VERSION_UNKNOWN ->
                            stringResource(R.string.update_version_unknown_title)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = titleColor,
                )
                Text(
                    text = when (result.status) {
                        FirmwareUpdateStatus.UPDATE_AVAILABLE ->
                            stringResource(R.string.update_available_subtitle)
                        FirmwareUpdateStatus.UP_TO_DATE ->
                            stringResource(
                                R.string.update_up_to_date_subtitle,
                                result.installedVersion.orEmpty(),
                                result.latestVersion,
                            )
                        FirmwareUpdateStatus.CURRENT_VERSION_UNKNOWN ->
                            stringResource(R.string.update_version_unknown_subtitle, result.latestVersion)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.88f),
                )
                Text(
                    text = stringResource(
                        when (result.source) {
                            FotaSource.SAMSUNG_FOTA -> R.string.update_source_samsung
                            FotaSource.GITHUB_ARCHIVE -> R.string.update_source_github
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.72f),
                )
                if (result.status == FirmwareUpdateStatus.UPDATE_AVAILABLE) {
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

    if (ready.versionRelation == FirmwareVersionRelation.SAME ||
        ready.versionRelation == FirmwareVersionRelation.OLDER
    ) {
        ExpressiveHintBanner(
            text = stringResource(
                if (ready.versionRelation == FirmwareVersionRelation.SAME) {
                    R.string.update_local_same_warning
                } else {
                    R.string.update_local_older_warning
                },
                ready.installedVersion.orEmpty(),
            ),
            icon = BudsIcons.WarningAmber,
            containerColor = cs.errorContainer,
            contentColor = cs.onErrorContainer,
            modifier = Modifier.testTag("fota_local_version_warning"),
        )
    }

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
