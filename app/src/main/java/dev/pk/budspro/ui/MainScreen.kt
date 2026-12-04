@file:OptIn(ExperimentalMaterial3Api::class)

package dev.pk.budspro.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pk.budspro.Buds
import dev.pk.budspro.FotaState
import dev.pk.budspro.Link
import dev.pk.budspro.R
import dev.pk.budspro.ui.components.BatteryHeroDeck
import dev.pk.budspro.ui.components.ConnectionStatusPill
import dev.pk.budspro.ui.components.DevicePickerBar
import dev.pk.budspro.ui.components.FastPairSheet
import dev.pk.budspro.ui.components.FirmwareTransferPopupDialog
import dev.pk.budspro.ui.components.PermissionSection
import dev.pk.budspro.ui.components.QuickNoiseControlSection
import dev.pk.budspro.ui.components.SoftwareUpdateFooterCard
import dev.pk.budspro.ui.components.SoftwareUpdateSheet
import dev.pk.budspro.ui.components.SoundAndConnectivitySection
import dev.pk.budspro.ui.components.TouchAndFindSection
import dev.pk.budspro.ui.components.TouchpadLockSection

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

                BatteryHeroDeck(state = state, connected = connected)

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
                        TouchpadLockSection(lock = lock, state = state, onLock = Buds::setLockTouch)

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
