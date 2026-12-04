@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.pk.budspro.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pk.budspro.Buds
import dev.pk.budspro.Link
import dev.pk.budspro.R
import dev.pk.budspro.ui.icons.BudsIcons

/** Top bar pill reflecting live RFCOMM connection state, permission errors, and status loading. */
@Composable
fun ConnectionStatusPill(link: Link, hasStatus: Boolean) {
    val cs = MaterialTheme.colorScheme
    val isConnected = link == Link.CONNECTED && hasStatus
    val isConnecting = link == Link.CONNECTING || (link == Link.CONNECTED && !hasStatus)

    val containerColor by animateColorAsState(
        targetValue = when {
            isConnected -> cs.secondaryContainer
            isConnecting -> cs.primaryContainer
            link == Link.BT_OFF || link == Link.NO_PERMISSION -> cs.errorContainer
            else -> cs.surfaceContainerHigh
        },
        label = "status_pill_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isConnected -> cs.onSecondaryContainer
            isConnecting -> cs.onPrimaryContainer
            link == Link.BT_OFF || link == Link.NO_PERMISSION -> cs.onErrorContainer
            else -> cs.onSurfaceVariant
        },
        label = "status_pill_fg",
    )

    val label = when (link) {
        Link.NO_PERMISSION -> stringResource(R.string.status_no_permission)
        Link.BT_OFF -> stringResource(R.string.status_bt_off)
        Link.NO_DEVICE -> stringResource(R.string.status_no_device)
        Link.CONNECTING -> stringResource(R.string.status_connecting)
        Link.CONNECTED -> if (hasStatus) stringResource(R.string.status_connected) else stringResource(R.string.status_reading)
        Link.DISCONNECTED -> stringResource(R.string.status_disconnected)
    }

    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.testTag("connection_status_pill"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isConnecting) {
                LoadingIndicator(modifier = Modifier.size(16.dp), color = contentColor)
            } else {
                Icon(
                    imageVector = when {
                        isConnected -> BudsIcons.BluetoothConnected
                        link == Link.BT_OFF -> BudsIcons.BluetoothDisabled
                        else -> BudsIcons.Bluetooth
                    },
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = contentColor, maxLines = 1)
        }
    }
}

/** Error-accented prompt shown when BLUETOOTH_CONNECT has not yet been granted. */
@Composable
fun PermissionSection(onAllow: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    ExpressiveSectionCard(
        title = stringResource(R.string.section_permission_title),
        icon = BudsIcons.Security,
        containerColor = cs.errorContainer,
        badgeColor = cs.error,
        iconTint = cs.onError,
    ) {
        Text(
            text = stringResource(R.string.section_permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onErrorContainer,
        )
        Button(
            onClick = onAllow,
            colors = ButtonDefaults.buttonColors(
                containerColor = cs.error,
                contentColor = cs.onError,
            ),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("allow_bluetooth_button"),
        ) {
            Text(stringResource(R.string.action_allow_permission))
        }
    }
}

/** Active paired-earbuds bar with Fast Pair launcher and bonded device dropdown. */
@Composable
fun DevicePickerBar(
    link: Link,
    connected: Boolean,
    failures: Int,
    granted: Boolean,
    onOpenFastPair: () -> Unit,
) {
    val devices = remember(granted, link) { Buds.bondedDevices() }
    val address by Buds.prefs.address.collectAsStateWithLifecycle()
    val current = devices.firstOrNull { it.address == address }
    var menuExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = BudsIcons.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = current?.let { Buds.deviceName(it) } ?: stringResource(R.string.status_no_device),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!connected) {
                    FilledTonalButton(
                        onClick = onOpenFastPair,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("fast_pair_open_button"),
                    ) {
                        Icon(BudsIcons.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_fast_pair))
                    }
                }

                if (devices.isNotEmpty()) {
                    Box {
                        FilledTonalButton(
                            onClick = { menuExpanded = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("device_picker_button"),
                        ) {
                            Icon(
                                imageVector = BudsIcons.ExpandMore,
                                contentDescription = stringResource(R.string.action_choose_device),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            devices.forEach { d ->
                                DropdownMenuItem(
                                    text = { Text("${Buds.deviceName(d)} (${d.address})") },
                                    onClick = {
                                        menuExpanded = false
                                        Buds.selectDevice(d.address)
                                    },
                                )
                            }
                            if (connected) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_pair_another)) },
                                    leadingIcon = {
                                        Icon(BudsIcons.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenFastPair()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (link != Link.CONNECTED && failures >= 2) {
            ExpressiveHintBanner(
                text = stringResource(R.string.connection_troubleshoot_hint),
                icon = BudsIcons.Info,
            )
        }
    }
}
