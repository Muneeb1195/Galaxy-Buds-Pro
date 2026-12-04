package dev.pk.budspro

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.FirmwareParseResult
import dev.pk.budspro.protocol.FotaAction
import dev.pk.budspro.protocol.FotaError
import dev.pk.budspro.protocol.FotaTransferEngine
import dev.pk.budspro.protocol.Frame
import dev.pk.budspro.protocol.SwVersionDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates SM-R190 FOTA update checks, downloads/SAF validation, transfer watchdog timers,
 * and state transitions while delegating RFCOMM framing to [Buds].
 */
internal class FotaCoordinator(
    private val scope: CoroutineScope,
    private val currentState: () -> BudsState,
    private val awaitLiveSwVersion: suspend () -> String?,
    private val isSessionOpen: () -> Boolean,
    private val currentSessionGen: () -> Long,
    private val sendFrame: (id: Int, payload: ByteArray, expectedGen: Long) -> Unit,
    private val acquireLease: () -> Unit,
    private val releaseLease: () -> Unit,
    private val onVersionsCleared: () -> Unit,
) {
    private val engine = FotaTransferEngine()
    private val _state = MutableStateFlow<FotaState>(FotaState.Idle())
    val state: StateFlow<FotaState> = _state

    val isActive: Boolean get() = engine.isActive

    private val actionLock = Any()
    private val opGen = AtomicLong(0L)
    private val watchdogGen = AtomicLong(0L)
    private var job: Job? = null
    private var watchdogJob: Job? = null
    private var transferStartMs: Long = 0L
    private var preFlashVersion: String? = null

    fun checkUpdate() {
        if (engine.isActive) return
        job?.cancel()
        val gen = opGen.incrementAndGet()
        _state.value = FotaState.Checking
        job = scope.launch {
            val currentVersion = awaitLiveSwVersion()
            if (!isActive || opGen.get() != gen || engine.isActive) return@launch
            val outcome = FotaRepository.checkLatestOfficial(currentVersion)
            if (!isActive || opGen.get() != gen || engine.isActive) return@launch
            _state.value = when (outcome) {
                is FotaCheckOutcome.Found -> FotaState.Idle(checkResult = outcome.result)
                is FotaCheckOutcome.Failed -> FotaState.Idle(error = FotaError.Network(outcome.detail))
            }
        }
    }

    fun downloadLatest() {
        if (engine.isActive) return
        val check = (_state.value as? FotaState.Idle)?.checkResult ?: return
        if (check.status != FirmwareUpdateStatus.UPDATE_AVAILABLE) return
        job?.cancel()
        val gen = opGen.incrementAndGet()
        _state.value = FotaState.Downloading(0f, 0L, -1L)
        job = scope.launch {
            val outcome = FotaRepository.downloadAndVerify(
                url = check.downloadUrl,
                fallbackUrl = check.fallbackDownloadUrl,
                versionHint = check.latestVersion,
                onProgress = { progress, read, total ->
                    if (isActive && opGen.get() == gen && !engine.isActive) {
                        _state.value = FotaState.Downloading(progress, read, total)
                    }
                },
            )
            if (!isActive || opGen.get() != gen || engine.isActive) return@launch
            _state.value = when (outcome) {
                is FotaDownloadOutcome.Parsed -> mapParsedResult(outcome.result, check.latestVersion)
                is FotaDownloadOutcome.NetworkError -> FotaState.Failed(FotaError.Network(outcome.detail))
            }
        }
    }

    fun loadLocal(context: Context, uri: Uri) {
        if (engine.isActive) return
        job?.cancel()
        val gen = opGen.incrementAndGet()
        job = scope.launch {
            val (name, parsed) = FotaRepository.loadLocalBinary(context.applicationContext, uri)
            if (!isActive || opGen.get() != gen || engine.isActive) return@launch
            _state.value = mapParsedResult(parsed, fallbackLabel = name)
        }
    }

    fun startFlash(context: Context) {
        val ready = _state.value as? FotaState.ReadyToFlash ?: return
        val cur = currentState()
        if (!isSessionOpen() || !cur.hasStatus) {
            _state.value = FotaState.Failed(FotaError.Disconnected)
            return
        }
        if (!cur.coupled || cur.batteryL == null || cur.batteryR == null) {
            _state.value = FotaState.Failed(FotaError.NotCoupled)
            return
        }
        if (cur.batteryL < Buds.FOTA_MIN_BATTERY || cur.batteryR < Buds.FOTA_MIN_BATTERY) {
            _state.value = FotaState.Failed(FotaError.LowBattery)
            return
        }

        opGen.incrementAndGet()
        job?.cancel()
        job = null
        preFlashVersion = cur.swVersion
        transferStartMs = SystemClock.elapsedRealtime()
        acquireLease()
        // Transition _state to Transferring BEFORE starting FotaService so it never self-stops.
        synchronized(actionLock) {
            handleActionsLocked(engine.start(ready.binary))
        }
        FotaService.start(context.applicationContext)
    }

    fun cancel() {
        opGen.incrementAndGet()
        job?.cancel()
        job = null
        synchronized(actionLock) {
            if (engine.isActive) {
                cancelWatchdogLocked()
                handleActionsLocked(engine.cancel())
            } else {
                _state.value = FotaState.Idle()
            }
        }
    }

    fun dismissErrorOrResult() {
        if (!engine.isActive) {
            val priorCheck = (_state.value as? FotaState.Idle)?.checkResult
            _state.value = FotaState.Idle(checkResult = priorCheck)
        }
    }

    fun onIncomingFrame(frame: Frame) {
        synchronized(actionLock) {
            if (engine.isActive) {
                cancelWatchdogLocked()
                handleActionsLocked(engine.onFrame(frame))
            }
        }
    }

    fun onDisconnected() {
        synchronized(actionLock) {
            if (engine.isActive) {
                cancelWatchdogLocked()
                handleActionsLocked(engine.onDisconnected())
            }
        }
    }

    private fun mapParsedResult(parsed: FirmwareParseResult, fallbackLabel: String): FotaState = when (parsed) {
        is FirmwareParseResult.Valid -> {
            val installed = SwVersionDecoder.normalizeVersion(currentState().swVersion)
            val relation = SwVersionDecoder.compareRelation(installed, parsed.binary.detectedVersion)
            FotaState.ReadyToFlash(
                binary = parsed.binary,
                sourceLabel = parsed.binary.detectedVersion ?: fallbackLabel,
                versionRelation = relation,
                installedVersion = installed,
            )
        }
        FirmwareParseResult.WrongModel -> FotaState.Failed(FotaError.WrongModel)
        FirmwareParseResult.InvalidFormat, FirmwareParseResult.ChecksumMismatch ->
            FotaState.Failed(FotaError.InvalidBinary)
    }

    private fun handleActionsLocked(actions: List<FotaAction>) {
        val curGen = currentSessionGen()
        actions.forEach { action ->
            when (action) {
                is FotaAction.SendFrame -> {
                    armWatchdogLocked()
                    sendFrame(action.id, action.payload, curGen)
                }
                is FotaAction.Progress -> {
                    val snap = action.snapshot
                    val elapsedSec = ((SystemClock.elapsedRealtime() - transferStartMs) / 1000.0)
                        .coerceAtLeast(0.5)
                    val kbps = ((snap.bytesTransferred / 1024.0) / elapsedSec).toInt().coerceAtLeast(0)
                    _state.value = FotaState.Transferring(
                        stage = snap.stage,
                        progress = snap.progress,
                        currentSegment = snap.currentSegmentIndex,
                        totalSegments = snap.totalSegments,
                        bytesPerSec = kbps,
                        canCancel = snap.canCancel,
                    )
                }
                FotaAction.Completed -> {
                    cancelWatchdogLocked()
                    onVersionsCleared()
                    _state.value = FotaState.Succeeded(previousVersion = preFlashVersion)
                    releaseLease()
                }
                is FotaAction.Failed -> {
                    cancelWatchdogLocked()
                    _state.value = FotaState.Failed(action.error)
                    releaseLease()
                }
            }
        }
    }

    private fun armWatchdogLocked() {
        val gen = watchdogGen.incrementAndGet()
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(PACKET_TIMEOUT_MS)
            synchronized(actionLock) {
                if (watchdogGen.get() == gen && engine.isActive) {
                    handleActionsLocked(engine.onTimeout())
                }
            }
        }
    }

    private fun cancelWatchdogLocked() {
        watchdogGen.incrementAndGet()
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private companion object {
        const val PACKET_TIMEOUT_MS = 8_000L
    }
}
