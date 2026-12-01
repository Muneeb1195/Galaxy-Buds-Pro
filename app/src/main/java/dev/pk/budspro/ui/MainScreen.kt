@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package dev.pk.budspro.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pk.budspro.Buds
import dev.pk.budspro.FotaState
import dev.pk.budspro.Link
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.NoiseMode
import dev.pk.budspro.ui.components.BatteryHeroDeck
import dev.pk.budspro.ui.components.ExpressiveConnectedButtonGroup
import dev.pk.budspro.ui.components.ExpressiveHintBanner
import dev.pk.budspro.ui.components.ExpressiveSectionCard
import dev.pk.budspro.ui.components.ExpressiveSwitchRow
import dev.pk.budspro.ui.components.FastPairSheet
import dev.pk.budspro.ui.components.FirmwareTransferPopupDialog
import dev.pk.budspro.ui.components.SoftwareUpdateFooterCard
import dev.pk.budspro.ui.components.SoftwareUpdateSheet
import dev.pk.budspro.ui.components.SoundAndConnectivitySection
import dev.pk.budspro.ui.components.TouchAndFindSection
import dev.pk.budspro.ui.icons.BudsIcons

@Composable
fun MainScreen() {
    var granted by remember { mutableStateOf(Buds.hasPermission()) }
    var showUpdateSheet by rememberSaveable { mutableStateOf(false) }
    var showFlashPopup by rememberSaveable { mutableStateOf(false) }
    var showFastPairSheet by rememberSaveable { mutableStateOf(false) }

    val btPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        Buds.wake()
    }

    val link by Buds.link.collectAsStateWithLifecycle()
    val state by Buds.state.collectAsStateWithLifecycle()
    val lock by Buds.prefs.lockTouch.collectAsStateWithLifecycle()
    val fotaState by Buds.fotaState.collectAsStateWithLifecycle()
    val fastPairState by Buds.fastPairState.collectAsStateWithLifecycle()
    val failures by Buds.failures.collectAsStateWithLifecycle()
    val connected = link == Link.CONNECTED && state.hasStatus

    LaunchedEffect(Unit) {
        if (!granted) btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }
    LaunchedEffect(fotaState) {
        when (fotaState) {
            is FotaState.Transferring -> {
                showFlashPopup = true
                showUpdateSheet = false
            }
            is FotaState.Idle, FotaState.Checking, is FotaState.Downloading, is FotaState.ReadyToFlash -> {
                showFlashPopup = false
            }
            is FotaState.Succeeded, is FotaState.Failed -> Unit
        }
    }
    LifecycleStartEffect(Unit) {
        granted = Buds.hasPermission()
        Buds.acquire(Buds.HOLD_UI)
        onStopOrDispose { Buds.release(Buds.HOLD_UI) }
    }

    // Secondary sections default to collapsed so the top dashboard stays uncluttered.
    var soundExpanded by rememberSaveable { mutableStateOf(false) }
    var touchExpanded by rememberSaveable { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            MediumTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_title),
                        style = MaterialTheme.typography.headlineLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    ConnectionStatusPill(link = link, hasStatus = state.hasStatus)
                    Spacer(Modifier.width(12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AnimatedVisibility(
                    visible = !granted,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    PermissionSection(
                        onAllow = { btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                    )
                }

                BatteryHeroDeck(
                    state = state,
                    connected = connected,
                )

                DevicePickerBar(
                    link = link,
                    connected = connected,
                    failures = failures,
                    granted = granted,
                    onOpenFastPair = { showFastPairSheet = true },
                )

                AnimatedVisibility(
                    visible = connected,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TouchpadLockSection(
                            lock = lock,
                            state = state,
                            onLock = Buds::setLockTouch,
                        )

                        QuickNoiseControlSection(state = state)

                        SoundAndConnectivitySection(
                            state = state,
                            expanded = soundExpanded,
                            onToggleExpanded = { soundExpanded = !soundExpanded },
                        )

                        TouchAndFindSection(
                            state = state,
                            lock = lock,
                            expanded = touchExpanded,
                            onToggleExpanded = { touchExpanded = !touchExpanded },
                        )

                        SoftwareUpdateFooterCard(
                            state = state,
                            fotaState = fotaState,
                            onClick = { showUpdateSheet = true },
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showUpdateSheet && !showFlashPopup) {
        SoftwareUpdateSheet(
            state = state,
            connected = connected,
            fotaState = fotaState,
            onDismiss = { showUpdateSheet = false },
        )
    }

    if (showFlashPopup) {
        FirmwareTransferPopupDialog(
            state = state,
            fotaState = fotaState,
            onDismiss = {
                showFlashPopup = false
                Buds.dismissFotaErrorOrResult()
            },
        )
    }

    if (showFastPairSheet) {
        val activeTarget = remember(granted, link) { Buds.targetDevice() }
        FastPairSheet(
            fastPairState = fastPairState,
            connected = connected,
            connectedDeviceName = activeTarget?.let { Buds.deviceName(it) },
            connectedAddress = activeTarget?.address,
            onDismiss = { showFastPairSheet = false },
        )
    }
}

@Composable
private fun ConnectionStatusPill(link: Link, hasStatus: Boolean) {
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
                LoadingIndicator(
                    modifier = Modifier.size(16.dp),
                    color = contentColor,
                )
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
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PermissionSection(onAllow: () -> Unit) {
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

@Composable
private fun DevicePickerBar(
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
                        Icon(
                            imageVector = BudsIcons.BluetoothSearching,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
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
                                        Icon(
                                            imageVector = BudsIcons.BluetoothSearching,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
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

@Composable
private fun TouchpadLockSection(
    lock: Boolean,
    state: BudsState,
    onLock: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    ExpressiveSectionCard(
        title = stringResource(R.string.section_touchpad),
        icon = if (lock) BudsIcons.Lock else BudsIcons.LockOpen,
        emphasized = lock,
        modifier = Modifier.testTag("touchpad_lock_card"),
    ) {
        ExpressiveSwitchRow(
            title = stringResource(R.string.lock_touch_title),
            subtitle = stringResource(R.string.lock_touch_subtitle),
            checked = lock,
            onCheckedChange = onLock,
            emphasized = lock,
            testTag = "lock_touch_switch",
        )

        if (state.touchLocked != null && state.touchLocked != lock) {
            ExpressiveHintBanner(
                text = stringResource(
                    if (state.touchLocked) R.string.lock_mismatch_locked else R.string.lock_mismatch_unlocked,
                ),
                icon = BudsIcons.WarningAmber,
                containerColor = if (lock) cs.surface.copy(alpha = 0.25f) else cs.surfaceContainerHighest,
                contentColor = if (lock) cs.onPrimaryContainer else cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QuickNoiseControlSection(state: BudsState) {
    val cs = MaterialTheme.colorScheme
    ExpressiveSectionCard(
        title = stringResource(R.string.section_noise),
        icon = BudsIcons.NoiseAware,
        modifier = Modifier.testTag("noise_control_card"),
    ) {
        ExpressiveConnectedButtonGroup(
            options = listOf(
                Triple(NoiseMode.OFF, stringResource(R.string.noise_off), BudsIcons.NoiseControlOff),
                Triple(NoiseMode.ANC, stringResource(R.string.noise_anc), BudsIcons.NoiseAware),
                Triple(NoiseMode.AMBIENT, stringResource(R.string.noise_ambient), BudsIcons.Hearing),
            ),
            selected = state.noiseMode,
            onSelect = Buds::setNoiseMode,
            testTagPrefix = "noise_mode",
        )

        AnimatedVisibility(
            visible = state.noiseMode == NoiseMode.ANC,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.anc_level_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurfaceVariant,
                )
                ExpressiveConnectedButtonGroup(
                    options = listOf(
                        Triple(1, stringResource(R.string.anc_high), null),
                        Triple(0, stringResource(R.string.anc_low), null),
                    ),
                    selected = state.ancLevel,
                    onSelect = Buds::setAncLevel,
                    testTagPrefix = "anc_level",
                )
            }
        }

        AnimatedVisibility(
            visible = state.noiseMode == NoiseMode.AMBIENT,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            var sliderVal by remember(state.ambientVolume) { mutableFloatStateOf(state.ambientVolume.toFloat()) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.ambient_level_label, sliderVal.toInt() + 1),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurfaceVariant,
                )
                Slider(
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                    valueRange = 0f..3f,
                    steps = 2,
                    onValueChangeFinished = { Buds.setAmbientVolume(sliderVal.toInt()) },
                    modifier = Modifier.testTag("ambient_level_slider"),
                )
            }
        }

        HorizontalDivider(color = cs.outlineVariant)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.voice_detect_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                )
                Text(
                    text = stringResource(R.string.voice_detect_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            val selectedVoice: Int? = if (state.detectConversations) {
                state.detectConversationsDuration.coerceIn(0, 2)
            } else {
                null
            }
            ExpressiveConnectedButtonGroup(
                options = listOf(
                    Triple(null, stringResource(R.string.noise_off), null),
                    Triple(0, stringResource(R.string.timeout_5s), null),
                    Triple(1, stringResource(R.string.timeout_10s), null),
                    Triple(2, stringResource(R.string.timeout_15s), null),
                ),
                selected = selectedVoice,
                onSelect = Buds::setVoiceDetectSelection,
                testTagPrefix = "voice_detect",
            )
        }
    }
}
