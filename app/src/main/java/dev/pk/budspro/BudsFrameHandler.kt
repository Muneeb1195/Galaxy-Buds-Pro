package dev.pk.budspro

import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.Frame
import dev.pk.budspro.protocol.Msg
import dev.pk.budspro.protocol.Placement
import dev.pk.budspro.protocol.SwVersionDecoder
import dev.pk.budspro.protocol.u
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/**
 * Handles session-open initialization and incoming SPP frame routing for [Buds].
 */
internal class BudsFrameHandler(
    private val prefs: Prefs,
    private val state: MutableStateFlow<BudsState>,
    private val fota: FotaCoordinator,
    private val lockAcks: MutableSharedFlow<Boolean>,
    private val isSessionValid: (BudsSession, Long) -> Boolean,
    private val isGenCurrent: (Long) -> Boolean,
    private val currentAddress: () -> String?,
    private val sendCommand: (Int, Long?) -> Unit,
    private val relock: (Boolean, Long?) -> Unit,
    private val onNoiseModeUpdated: () -> Unit,
    private val onSwVersionUpdated: (String) -> Unit,
) {
    @Volatile var hasLiveSwVersion: Boolean = false
        private set

    @Volatile private var hasLiveBuild: Boolean = false

    fun onConnected(deviceAddress: String, curSessionScope: CoroutineScope, gen: Long) {
        hasLiveSwVersion = false
        hasLiveBuild = false
        if (prefs.lockTouch.value && !fota.isActive) {
            relock(true, gen)
            curSessionScope.launch {
                delay(2_500)
                if (isGenCurrent(gen) && !fota.isActive) relock(true, gen)
            }
        }
        val cachedBuild = prefs.getCachedBuild(deviceAddress)
        val cachedSw = prefs.getCachedSwVersion(deviceAddress)
        if (cachedBuild != null || cachedSw != null) {
            state.update { it.copy(build = cachedBuild ?: it.build, swVersion = cachedSw ?: it.swVersion) }
        }
        // Always refresh from live frames so firmware updates done elsewhere overwrite cached metadata.
        sendCommand(Msg.BUILD_INFO, gen)
        requestLiveSwVersion(gen)
    }

    fun onDisconnected() {
        hasLiveSwVersion = false
        hasLiveBuild = false
    }

    fun requestLiveSwVersion(gen: Long) {
        sendCommand(Msg.FOTA_DEVICE_INFO_SW_VERSION, gen)
        sendCommand(Msg.DEBUG_GET_ALL_DATA, gen)
    }

    fun handle(f: Frame, expectedSession: BudsSession, curSessionScope: CoroutineScope, gen: Long) {
        if (!isSessionValid(expectedSession, gen)) return
        val p = f.payload
        when (f.id) {
            Msg.FOTA_OPEN, Msg.FOTA_CONTROL, Msg.FOTA_UPDATE, Msg.FOTA_RESULT, Msg.FOTA_EMERGENCY ->
                fota.onIncomingFrame(f)
            Msg.FOTA_DEVICE_INFO_SW_VERSION -> {
                SwVersionDecoder.decodeFromFotaInfo(p)?.let { sw ->
                    hasLiveSwVersion = true
                    state.update { it.copy(swVersion = sw) }
                    prefs.setCachedSwVersion(currentAddress(), sw)
                    onSwVersionUpdated(sw)
                }
            }
            Msg.DEBUG_GET_ALL_DATA -> {
                if (!hasLiveSwVersion) {
                    SwVersionDecoder.decodeFromDebugAllData(p)?.let { sw ->
                        hasLiveSwVersion = true
                        state.update { it.copy(swVersion = sw) }
                        prefs.setCachedSwVersion(currentAddress(), sw)
                        onSwVersionUpdated(sw)
                    }
                }
            }
            Msg.STATUS_UPDATED -> {
                var old = state.value
                val new = state.updateAndGet { cur ->
                    old = cur
                    cur.withStatus(p)
                }
                if (fota.isActive) return
                val caseOrCoupleChanged = old.coupled != new.coupled ||
                    old.placementL == Placement.IN_CASE || new.placementL == Placement.IN_CASE ||
                    old.placementR == Placement.IN_CASE || new.placementR == Placement.IN_CASE
                if (caseOrCoupleChanged &&
                    (old.placementL != new.placementL || old.placementR != new.placementR || old.coupled != new.coupled)
                ) {
                    relock(true, gen)
                    curSessionScope.launch {
                        delay(2_000)
                        if (isGenCurrent(gen) && !fota.isActive) relock(true, gen)
                    }
                }
            }
            Msg.EXTENDED_STATUS -> {
                val new = state.updateAndGet { cur -> cur.withExtended(p) }
                new.noiseMode?.let { mode ->
                    prefs.setLastNoiseMode(mode)
                    onNoiseModeUpdated()
                }
                if (!fota.isActive && new.touchLocked == false) {
                    relock(false, gen)
                }
            }
            Msg.NOISE_CONTROLS_UPDATE -> if (p.isNotEmpty()) {
                val mode = p[0].u
                state.update { it.copy(noiseMode = mode) }
                prefs.setLastNoiseMode(mode)
                onNoiseModeUpdated()
            }
            Msg.TOUCH_UPDATED -> if (p.isNotEmpty()) {
                state.update { it.copy(touchLocked = p[0].u == 1) }
                if (p[0].u != 1 && !fota.isActive) relock(false, gen)
            }
            Msg.TOUCH_ON_BUDS -> if (!fota.isActive) relock(false, gen)
            Msg.ACK -> if (p.size >= 2 && p[0].u == Msg.LOCK_TOUCHPAD) {
                val locked = p[1].u == 1
                state.update { it.copy(touchLocked = locked) }
                lockAcks.tryEmit(locked)
            }
            Msg.BUILD_INFO -> if (p.size > 2 && !hasLiveBuild) {
                hasLiveBuild = true
                val text = String(p, 2, p.size - 2, Charsets.US_ASCII).trim { it <= ' ' }
                state.update { it.copy(build = text) }
                prefs.setCachedBuild(currentAddress(), text)
            }
        }
    }
}
