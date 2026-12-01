@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package dev.pk.budspro.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.pk.budspro.Buds
import dev.pk.budspro.FastPairState
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsProColor
import dev.pk.budspro.protocol.NearbyBudsPro
import dev.pk.budspro.ui.icons.BudsIcons
import kotlinx.coroutines.delay

/**
 * Material 3 Expressive Samsung BLE (0x0075) Fast Pair bottom sheet.
 * Listens for Galaxy Buds Pro case-open beacons with zero location permissions
 * and lets the user pair & connect in one tap.
 */
@Composable
fun FastPairSheet(
    fastPairState: FastPairState,
    connected: Boolean,
    connectedDeviceName: String?,
    connectedAddress: String?,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var scanGranted by remember { mutableStateOf(Buds.hasScanPermission()) }
    var scanAnother by remember { mutableStateOf(false) }
    val shouldScan = !connected || scanAnother
    val scanPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        scanGranted = granted
        if (granted && shouldScan) Buds.startFastPairScan()
    }

    LaunchedEffect(scanGranted, shouldScan) {
        if (scanGranted && shouldScan) {
            Buds.startFastPairScan()
        } else {
            Buds.stopFastPairScan()
        }
    }

    LaunchedEffect(fastPairState) {
        if (fastPairState is FastPairState.Paired) {
            delay(1_100)
            Buds.resetFastPairState()
            onDismiss()
        }
    }

    DisposableEffect(Unit) {
        onDispose { Buds.stopFastPairScan() }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = {
            Buds.resetFastPairState()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = cs.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 26.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.primaryContainer),
                ) {
                    Icon(
                        imageVector = BudsIcons.BluetoothSearching,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.fast_pair_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                )
            }

            if (!shouldScan) {
                AlreadyConnectedBudsCard(
                    deviceName = connectedDeviceName,
                    address = connectedAddress,
                    onDone = {
                        Buds.resetFastPairState()
                        onDismiss()
                    },
                    onScanAnother = { scanAnother = true },
                )
            } else if (!scanGranted) {
                ExpressiveHintBanner(
                    text = stringResource(R.string.fast_pair_permission_needed),
                    icon = BudsIcons.Security,
                    containerColor = cs.secondaryContainer,
                    contentColor = cs.onSecondaryContainer,
                )
                Button(
                    onClick = { scanPermissionLauncher.launch(Manifest.permission.BLUETOOTH_SCAN) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("fast_pair_allow_scan_button"),
                ) {
                    Text(stringResource(R.string.action_allow_permission))
                }
            } else {
                AnimatedContent(targetState = fastPairState, label = "fast_pair_state") { state ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (state) {
                            FastPairState.Idle, FastPairState.Scanning -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(92.dp)
                                        .clip(CircleShape)
                                        .background(cs.primaryContainer.copy(alpha = 0.5f)),
                                ) {
                                    LoadingIndicator(modifier = Modifier.size(48.dp), color = cs.primary)
                                }
                                Text(
                                    text = stringResource(R.string.fast_pair_scanning_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = stringResource(R.string.fast_pair_scanning_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            is FastPairState.Discovered -> {
                                DiscoveredBudsCard(
                                    device = state.device,
                                    onPair = { Buds.pairDiscoveredDevice(state.device) },
                                )
                            }
                            is FastPairState.Bonding -> {
                                LoadingIndicator(modifier = Modifier.size(44.dp), color = cs.primary)
                                Text(
                                    text = stringResource(R.string.fast_pair_bonding),
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            is FastPairState.Paired -> {
                                Icon(
                                    imageVector = BudsIcons.CheckCircle,
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(48.dp),
                                )
                                Text(
                                    text = stringResource(R.string.fast_pair_paired),
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            is FastPairState.Error -> {
                                ExpressiveHintBanner(
                                    text = state.message,
                                    icon = BudsIcons.WarningAmber,
                                    containerColor = cs.errorContainer,
                                    contentColor = cs.onErrorContainer,
                                )
                                FilledTonalButton(
                                    onClick = Buds::startFastPairScan,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("fast_pair_retry_button"),
                                ) {
                                    Text(stringResource(R.string.fast_pair_retry))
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
private fun AlreadyConnectedBudsCard(
    deviceName: String?,
    address: String?,
    onDone: () -> Unit,
    onScanAnother: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fast_pair_already_connected_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_bud_left),
                    contentDescription = stringResource(R.string.cd_bud_left),
                    tint = cs.primary,
                    modifier = Modifier.size(48.dp),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_buds_case),
                    contentDescription = stringResource(R.string.cd_buds_case),
                    tint = cs.onSurface,
                    modifier = Modifier.size(52.dp),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_bud_right),
                    contentDescription = stringResource(R.string.cd_bud_right),
                    tint = cs.primary,
                    modifier = Modifier.size(48.dp),
                )
            }

            Surface(shape = CircleShape, color = cs.secondaryContainer) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = BudsIcons.CheckCircle,
                        contentDescription = null,
                        tint = cs.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.fast_pair_connected_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSecondaryContainer,
                    )
                }
            }

            Text(
                text = deviceName ?: stringResource(R.string.app_title),
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
                textAlign = TextAlign.Center,
            )

            if (!address.isNullOrBlank()) {
                Text(
                    text = address,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }

            Text(
                text = stringResource(R.string.fast_pair_connected_body),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("fast_pair_done_button"),
            ) {
                Text(stringResource(R.string.update_done))
            }

            OutlinedButton(
                onClick = onScanAnother,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("fast_pair_scan_another_button"),
            ) {
                Icon(BudsIcons.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.fast_pair_scan_another))
            }
        }
    }
}

@Composable
private fun DiscoveredBudsCard(
    device: NearbyBudsPro,
    onPair: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val colorLabel = when (device.color) {
        BudsProColor.PHANTOM_BLACK -> stringResource(R.string.fast_pair_color_black)
        BudsProColor.PHANTOM_SILVER -> stringResource(R.string.fast_pair_color_silver)
        BudsProColor.PHANTOM_VIOLET -> stringResource(R.string.fast_pair_color_violet)
        BudsProColor.UNKNOWN -> stringResource(R.string.fast_pair_color_unknown)
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_bud_left),
                    contentDescription = stringResource(R.string.cd_bud_left),
                    tint = cs.primary,
                    modifier = Modifier.size(52.dp),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_buds_case),
                    contentDescription = stringResource(R.string.cd_buds_case),
                    tint = cs.onSurface,
                    modifier = Modifier.size(56.dp),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_bud_right),
                    contentDescription = stringResource(R.string.cd_bud_right),
                    tint = cs.primary,
                    modifier = Modifier.size(52.dp),
                )
            }

            Text(
                text = device.name ?: stringResource(R.string.app_title),
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = CircleShape, color = cs.secondaryContainer) {
                    Text(
                        text = colorLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Surface(shape = CircleShape, color = cs.primaryContainer) {
                    Text(
                        text = stringResource(
                            if (device.isVeryClose) R.string.fast_pair_detected_badge
                            else R.string.fast_pair_nearby_badge,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = device.address,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )

            Button(
                onClick = onPair,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("fast_pair_confirm_button"),
            ) {
                Icon(BudsIcons.BluetoothConnected, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (device.alreadyBonded) R.string.fast_pair_action_connect
                        else R.string.fast_pair_action_pair,
                    ),
                )
            }
        }
    }
}
