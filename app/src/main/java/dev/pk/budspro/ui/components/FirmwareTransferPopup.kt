@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.pk.budspro.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.pk.budspro.Buds
import dev.pk.budspro.FotaState
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.FotaError
import dev.pk.budspro.protocol.FotaStage
import dev.pk.budspro.ui.icons.BudsIcons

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
                ExpressiveModalHeader(
                    icon = when (fotaState) {
                        is FotaState.Failed -> BudsIcons.WarningAmber
                        is FotaState.Succeeded -> BudsIcons.CheckCircle
                        else -> BudsIcons.SystemUpdate
                    },
                    title = stringResource(R.string.section_software_update),
                    subtitle = state.swVersion ?: state.build ?: stringResource(R.string.update_version_unknown),
                    badgeColor = when (fotaState) {
                        is FotaState.Failed -> cs.errorContainer
                        is FotaState.Succeeded -> cs.secondaryContainer
                        else -> cs.tertiaryContainer
                    },
                    iconTint = when (fotaState) {
                        is FotaState.Failed -> cs.onErrorContainer
                        is FotaState.Succeeded -> cs.onSecondaryContainer
                        else -> cs.onTertiaryContainer
                    },
                )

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
internal fun fotaErrorText(error: FotaError): String = when (error) {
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
