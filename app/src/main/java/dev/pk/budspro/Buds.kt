package dev.pk.budspro

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.util.Log
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.FirmwareBinary
import dev.pk.budspro.protocol.FirmwareParseResult
import dev.pk.budspro.protocol.FotaAction
import dev.pk.budspro.protocol.FotaError
import dev.pk.budspro.protocol.FotaStage
import dev.pk.budspro.protocol.FotaTransferEngine
import dev.pk.budspro.protocol.Frame
import dev.pk.budspro.protocol.Msg
import dev.pk.budspro.protocol.NearbyBudsPro
import dev.pk.budspro.protocol.NoiseMode
import dev.pk.budspro.protocol.Placement
import dev.pk.budspro.protocol.SwVersionDecoder
import dev.pk.budspro.protocol.u
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class Link { NO_PERMISSION, BT_OFF, NO_DEVICE, CONNECTING, CONNECTED, DISCONNECTED }

sealed interface FotaState {
    data class Idle(
        val checkResult: UpdateCheckResult? = null,
        val error: FotaError? = null,
    ) : FotaState

    data object Checking : FotaState

    data class Downloading(
        val progress: Float,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : FotaState

    data class ReadyToFlash(
        val binary: FirmwareBinary,
        val sourceLabel: String,
    ) : FotaState

    data class Transferring(
        val stage: FotaStage,
        val progress: Float,
        val currentSegment: Int,
        val totalSegments: Int,
        val bytesPerSec: Int,
        val canCancel: Boolean,
    ) : FotaState

    data class Succeeded(
        val previousVersion: String?,
    ) : FotaState

    data class Failed(
        val error: FotaError,
    ) : FotaState
}

sealed interface FastPairState {
    data object Idle : FastPairState
    data object Scanning : FastPairState
    data class Discovered(val device: NearbyBudsPro) : FastPairState
    data class Bonding(val device: NearbyBudsPro) : FastPairState
    data class Paired(val address: String) : FastPairState
    data class Error(val message: String) : FastPairState
}

/**
 * Single entry point for talking to the earbuds. The link stays open only while at least one
 * active holder exists: the visible UI, a one-shot command (lock/tile/ACL), or an active FOTA flash.
 */
@SuppressLint("MissingPermission")
object Buds {
    private const val TAG = "Buds"
    const val HOLD_UI = "ui"
    private const val HOLD_ONESHOT = "oneshot"
    private const val HOLD_FOTA = "fota"
    private const val FOTA_PACKET_TIMEOUT_MS = 8_000L
    private const val BOND_TIMEOUT_MS = 30_000L
    const val FOTA_MIN_BATTERY = 20

    private lateinit var app: Context
    lateinit var prefs: Prefs
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Strictly FIFO single-threaded RFCOMM writer so back-to-back commands never reorder on the wire. */
    private val txDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Buds-TX").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val txScope = CoroutineScope(SupervisorJob() + txDispatcher)
    private val fotaEngine = FotaTransferEngine()

    private val _link = MutableStateFlow(Link.DISCONNECTED)
    val link: StateFlow<Link> = _link

    private val _state = MutableStateFlow(BudsState())
    val state: StateFlow<BudsState> = _state

    /** Consecutive failed connection attempts, used for exponential backoff and UI hint. */
    private val _failures = MutableStateFlow(0)
    val failures: StateFlow<Int> = _failures

    private val _fotaState = MutableStateFlow<FotaState>(FotaState.Idle())
    val fotaState: StateFlow<FotaState> = _fotaState

    private val _fastPairState = MutableStateFlow<FastPairState>(FastPairState.Idle)
    val fastPairState: StateFlow<FastPairState> = _fastPairState

    @Volatile private var session: BudsSession? = null
    @Volatile private var connectedAddress: String? = null
    @Volatile private var sessionScope: CoroutineScope? = null
    private val sessionGen = AtomicLong(0L)
    private val holders = HashMap<String, Int>()
    private var loopRunning = false
    private val wakeup = Channel<Unit>(Channel.CONFLATED)
    private val lockAcks = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
    @Volatile private var lastRelock = 0L
    private val oneshotLock = Any()
    private var oneshotLockJob: Job? = null
    private var oneshotNoiseJob: Job? = null
    private val fotaActionLock = Any()
    private val fotaOpGen = AtomicLong(0L)
    private val fotaWatchdogGen = AtomicLong(0L)
    private var fotaJob: Job? = null
    private var fotaWatchdogJob: Job? = null
    private var fotaTransferStartMs: Long = 0L
    private var fotaPreFlashVersion: String? = null
    private val fastPairGen = AtomicLong(0L)
    private var interactiveBleScanner: SamsungBleScanner? = null
    private var bondReceiver: BroadcastReceiver? = null
    private var bondTimeoutJob: Job? = null

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        app = context.applicationContext
        prefs = Prefs(app)
    }

    // ---- link holders ----

    fun acquire(tag: String) {
        _failures.value = 0
        synchronized(this) {
            holders[tag] = (holders[tag] ?: 0) + 1
            if (loopRunning) { wake(); return }
            loopRunning = true
        }
        scope.launch { runLoop() }
    }

    fun release(tag: String) {
        val toClose = synchronized(this) {
            val n = (holders[tag] ?: 0) - 1
            if (n > 0) holders[tag] = n else holders.remove(tag)
            if (holders.isEmpty()) session else null
        }
        toClose?.close()
        wake()
    }

    fun wake(resetFailures: Boolean = false) {
        if (resetFailures) _failures.value = 0
        wakeup.trySend(Unit)
    }

    // ---- device ----

    private val adapter: BluetoothAdapter?
        get() = app.getSystemService(BluetoothManager::class.java)?.adapter

    fun hasPermission() =
        app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun hasScanPermission() =
        app.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    fun bondedDevices(): List<BluetoothDevice> {
        if (!hasPermission()) return emptyList()
        return adapter?.bondedDevices.orEmpty()
            .sortedWith(compareByDescending<BluetoothDevice> { looksLikeBudsPro(it) }.thenBy { it.name ?: "" })
    }

    fun deviceName(d: BluetoothDevice): String = (if (hasPermission()) d.name else null) ?: d.address

    private fun looksLikeBudsPro(d: BluetoothDevice) = d.name?.contains("Buds Pro", ignoreCase = true) == true

    fun targetDevice(): BluetoothDevice? {
        if (!hasPermission()) return null
        val bonded = adapter?.bondedDevices.orEmpty()
        val address = prefs.address.value
        bonded.firstOrNull { it.address == address }?.let { return it }
        return bonded.firstOrNull { looksLikeBudsPro(it) }?.also { prefs.setAddress(it.address) }
    }

    fun isTarget(d: BluetoothDevice?): Boolean {
        if (d == null) return false
        val address = prefs.address.value
        return if (address != null) d.address == address else hasPermission() && looksLikeBudsPro(d)
    }

    fun selectDevice(address: String) {
        if (address == prefs.address.value) return
        prefs.setAddress(address)
        sessionGen.incrementAndGet()
        sessionScope?.cancel()
        sessionScope = null
        _state.value = BudsState()
        _failures.value = 0
        session?.close()
        wake()
    }

    // ---- connection loop ----

    private suspend fun runLoop() {
        while (true) {
            synchronized(this) {
                if (holders.isEmpty()) {
                    loopRunning = false
                    _link.value = Link.DISCONNECTED
                    return
                }
            }
            val problem = when {
                !hasPermission() -> Link.NO_PERMISSION
                adapter?.isEnabled != true -> Link.BT_OFF
                targetDevice() == null -> Link.NO_DEVICE
                else -> null
            }
            if (problem != null) { _link.value = problem; waitWake(10_000); continue }

            val device = targetDevice() ?: continue
            _link.value = Link.CONNECTING
            val s = try {
                BudsSession.open(device)
            } catch (e: IOException) {
                Log.i(TAG, "connect failed: $e"); null
            } catch (e: SecurityException) {
                Log.w(TAG, "connect denied: $e"); null
            }
            if (s == null) {
                val failCount = _failures.value + 1
                _failures.value = failCount
                _link.value = Link.DISCONNECTED
                waitWake(nextBackoffMs(failCount))
                continue
            }
            _failures.value = 0
            val gen = sessionGen.incrementAndGet()
            val curSessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val keep = synchronized(this) {
                val stillValid = holders.isNotEmpty() && isTarget(device)
                if (stillValid) {
                    session = s
                    connectedAddress = device.address
                    sessionScope = curSessionScope
                }
                stillValid
            }
            if (!keep) {
                curSessionScope.cancel()
                s.close()
                continue
            }
            _link.value = Link.CONNECTED
            onConnected(device.address, curSessionScope, gen)
            try {
                s.readLoop { frame -> handle(frame, s, curSessionScope, gen) }
            } finally {
                sessionGen.incrementAndGet()
                curSessionScope.cancel()
                synchronized(this) {
                    if (session === s) session = null
                    if (sessionScope === curSessionScope) sessionScope = null
                    connectedAddress = null
                }
                synchronized(fotaActionLock) {
                    if (fotaEngine.isActive) {
                        fotaWatchdogGen.incrementAndGet()
                        fotaWatchdogJob?.cancel()
                        fotaWatchdogJob = null
                        handleFotaActionsLocked(fotaEngine.onDisconnected())
                    }
                }
                _state.update { it.copy(findingEarbuds = false) }
                _link.value = Link.DISCONNECTED
            }
            waitWake(1_500)
        }
    }

    private fun nextBackoffMs(failCount: Int): Long = 3_000L shl (failCount - 1).coerceIn(0, 3)

    private suspend fun waitWake(ms: Long) {
        withTimeoutOrNull(ms) { wakeup.receive() }
    }

    private fun onConnected(deviceAddress: String, curSessionScope: CoroutineScope, gen: Long) {
        if (prefs.lockTouch.value && !fotaEngine.isActive) {
            relock(force = true, expectedGen = gen)
            curSessionScope.launch {
                delay(2_500)
                if (sessionGen.get() == gen && !fotaEngine.isActive) relock(force = true, expectedGen = gen)
            }
        }
        val cachedBuild = prefs.getCachedBuild(deviceAddress)
        val cachedSw = prefs.getCachedSwVersion(deviceAddress)
        if (cachedBuild != null || cachedSw != null) {
            _state.update { it.copy(build = cachedBuild ?: it.build, swVersion = cachedSw ?: it.swVersion) }
        }
        if (cachedBuild == null) send(Msg.BUILD_INFO, expectedGen = gen)
        if (cachedSw == null) {
            send(Msg.FOTA_DEVICE_INFO_SW_VERSION, expectedGen = gen)
            send(Msg.DEBUG_GET_ALL_DATA, expectedGen = gen)
        }
    }

    private fun handle(f: Frame, expectedSession: BudsSession, curSessionScope: CoroutineScope, gen: Long) {
        if (session !== expectedSession || sessionGen.get() != gen) return
        val p = f.payload
        when (f.id) {
            Msg.FOTA_OPEN, Msg.FOTA_CONTROL, Msg.FOTA_UPDATE, Msg.FOTA_RESULT, Msg.FOTA_EMERGENCY -> {
                synchronized(fotaActionLock) {
                    if (fotaEngine.isActive) {
                        fotaWatchdogGen.incrementAndGet()
                        fotaWatchdogJob?.cancel()
                        fotaWatchdogJob = null
                        handleFotaActionsLocked(fotaEngine.onFrame(f))
                    }
                }
            }
            Msg.FOTA_DEVICE_INFO_SW_VERSION -> {
                SwVersionDecoder.decodeFromFotaInfo(p)?.let { sw ->
                    _state.update { it.copy(swVersion = sw) }
                    prefs.setCachedSwVersion(connectedAddress, sw)
                }
            }
            Msg.DEBUG_GET_ALL_DATA -> {
                if (_state.value.swVersion == null) {
                    SwVersionDecoder.decodeFromDebugAllData(p)?.let { sw ->
                        _state.update { it.copy(swVersion = sw) }
                        prefs.setCachedSwVersion(connectedAddress, sw)
                    }
                }
            }
            Msg.STATUS_UPDATED -> {
                var old = _state.value
                val new = _state.updateAndGet { cur ->
                    old = cur
                    cur.withStatus(p)
                }
                if (fotaEngine.isActive) return
                val caseOrCoupleChanged = old.coupled != new.coupled ||
                    old.placementL == Placement.IN_CASE || new.placementL == Placement.IN_CASE ||
                    old.placementR == Placement.IN_CASE || new.placementR == Placement.IN_CASE
                if (caseOrCoupleChanged &&
                    (old.placementL != new.placementL || old.placementR != new.placementR || old.coupled != new.coupled)
                ) {
                    relock(force = true, expectedGen = gen)
                    curSessionScope.launch {
                        delay(2_000)
                        if (sessionGen.get() == gen && !fotaEngine.isActive) relock(force = true, expectedGen = gen)
                    }
                }
            }
            Msg.EXTENDED_STATUS -> {
                val new = _state.updateAndGet { cur -> cur.withExtended(p) }
                new.noiseMode?.let { mode ->
                    prefs.setLastNoiseMode(mode)
                    requestTileRefresh(NoiseTileService::class.java)
                }
                if (!fotaEngine.isActive && new.touchLocked == false) {
                    relock(expectedGen = gen)
                }
            }
            Msg.NOISE_CONTROLS_UPDATE -> if (p.isNotEmpty()) {
                val mode = p[0].u
                _state.update { it.copy(noiseMode = mode) }
                prefs.setLastNoiseMode(mode)
                requestTileRefresh(NoiseTileService::class.java)
            }
            Msg.TOUCH_UPDATED -> if (p.isNotEmpty()) {
                _state.update { it.copy(touchLocked = p[0].u == 1) }
                if (p[0].u != 1 && !fotaEngine.isActive) relock()
            }
            Msg.TOUCH_ON_BUDS -> if (!fotaEngine.isActive) relock()
            Msg.ACK -> if (p.size >= 2 && p[0].u == Msg.LOCK_TOUCHPAD) {
                val locked = p[1].u == 1
                _state.update { it.copy(touchLocked = locked) }
                lockAcks.tryEmit(locked)
            }
            Msg.BUILD_INFO -> if (p.size > 2 && _state.value.build == null) {
                val text = String(p, 2, p.size - 2, Charsets.US_ASCII).trim { it <= ' ' }
                _state.update { it.copy(build = text) }
                prefs.setCachedBuild(connectedAddress, text)
            }
        }
    }

    private fun requestTileRefresh(serviceClass: Class<out TileService>) {
        try {
            TileService.requestListeningState(app, ComponentName(app, serviceClass))
        } catch (_: Exception) {
        }
    }

    private fun relock(force: Boolean = false, expectedGen: Long? = sessionGen.get()) {
        if (!prefs.lockTouch.value || fotaEngine.isActive) return
        val now = System.currentTimeMillis()
        if (!force && now - lastRelock < 700) return
        lastRelock = now
        send(Msg.LOCK_TOUCHPAD, 1, expectedGen = expectedGen)
    }

    private fun send(id: Int, vararg bytes: Int, expectedGen: Long? = sessionGen.get()) {
        enqueueSend(id, ByteArray(bytes.size) { bytes[it].toByte() }, expectedGen)
    }

    private fun enqueueSend(id: Int, payload: ByteArray, expectedGen: Long? = sessionGen.get()) {
        txScope.launch { sendRawOnTx(id, payload, expectedGen) }
    }

    private fun sendRawOnTx(id: Int, payload: ByteArray, expectedGen: Long? = null) {
        if (expectedGen != null && sessionGen.get() != expectedGen) return
        val s = session ?: return
        try {
            s.send(id, payload)
        } catch (e: IOException) {
            Log.i(TAG, "send failed: $e")
            s.close()
        }
    }

    private fun command(id: Int, vararg bytes: Int, update: BudsState.() -> BudsState) {
        _state.update(update)
        send(id, *bytes)
    }

    // ---- Software Update (FOTA) ----

    fun checkFirmwareUpdate() {
        if (fotaEngine.isActive) return
        fotaJob?.cancel()
        val opGen = fotaOpGen.incrementAndGet()
        _fotaState.value = FotaState.Checking
        fotaJob = scope.launch {
            val outcome = FotaRepository.checkLatestOfficial(_state.value.swVersion)
            if (!isActive || fotaOpGen.get() != opGen || fotaEngine.isActive) return@launch
            _fotaState.value = when (outcome) {
                is FotaCheckOutcome.Found -> FotaState.Idle(checkResult = outcome.result)
                is FotaCheckOutcome.Failed -> FotaState.Idle(error = FotaError.Network(outcome.detail))
            }
        }
    }

    fun downloadLatestFirmware() {
        if (fotaEngine.isActive) return
        val check = (_fotaState.value as? FotaState.Idle)?.checkResult ?: return
        fotaJob?.cancel()
        val opGen = fotaOpGen.incrementAndGet()
        _fotaState.value = FotaState.Downloading(0f, 0L, -1L)
        fotaJob = scope.launch {
            val outcome = FotaRepository.downloadAndVerify(
                url = check.downloadUrl,
                fallbackUrl = check.fallbackDownloadUrl,
                versionHint = check.latestVersion,
                onProgress = { progress, read, total ->
                    if (isActive && fotaOpGen.get() == opGen && !fotaEngine.isActive) {
                        _fotaState.value = FotaState.Downloading(progress, read, total)
                    }
                },
            )
            if (!isActive || fotaOpGen.get() != opGen || fotaEngine.isActive) return@launch
            _fotaState.value = when (outcome) {
                is FotaDownloadOutcome.Parsed -> when (val parsed = outcome.result) {
                    is FirmwareParseResult.Valid -> FotaState.ReadyToFlash(parsed.binary, check.latestVersion)
                    FirmwareParseResult.WrongModel -> FotaState.Failed(FotaError.WrongModel)
                    FirmwareParseResult.InvalidFormat, FirmwareParseResult.ChecksumMismatch ->
                        FotaState.Failed(FotaError.InvalidBinary)
                }
                is FotaDownloadOutcome.NetworkError -> FotaState.Failed(FotaError.Network(outcome.detail))
            }
        }
    }

    fun loadLocalFirmware(context: Context, uri: Uri) {
        if (fotaEngine.isActive) return
        fotaJob?.cancel()
        val opGen = fotaOpGen.incrementAndGet()
        fotaJob = scope.launch {
            val (name, parsed) = FotaRepository.loadLocalBinary(context.applicationContext, uri)
            if (!isActive || fotaOpGen.get() != opGen || fotaEngine.isActive) return@launch
            _fotaState.value = when (parsed) {
                is FirmwareParseResult.Valid -> FotaState.ReadyToFlash(
                    binary = parsed.binary,
                    sourceLabel = parsed.binary.detectedVersion ?: name,
                )
                FirmwareParseResult.WrongModel -> FotaState.Failed(FotaError.WrongModel)
                FirmwareParseResult.InvalidFormat, FirmwareParseResult.ChecksumMismatch ->
                    FotaState.Failed(FotaError.InvalidBinary)
            }
        }
    }

    fun startFirmwareFlash(context: Context) {
        val ready = _fotaState.value as? FotaState.ReadyToFlash ?: return
        val cur = _state.value
        if (session == null || !cur.hasStatus) {
            _fotaState.value = FotaState.Failed(FotaError.Disconnected)
            return
        }
        if (!cur.coupled || cur.batteryL == null || cur.batteryR == null) {
            _fotaState.value = FotaState.Failed(FotaError.NotCoupled)
            return
        }
        if (cur.batteryL < FOTA_MIN_BATTERY || cur.batteryR < FOTA_MIN_BATTERY) {
            _fotaState.value = FotaState.Failed(FotaError.LowBattery)
            return
        }

        fotaOpGen.incrementAndGet()
        fotaJob?.cancel()
        fotaJob = null
        fotaPreFlashVersion = cur.swVersion
        fotaTransferStartMs = SystemClock.elapsedRealtime()
        acquire(HOLD_FOTA)
        // Transition _fotaState to Transferring BEFORE starting FotaService so it never self-stops.
        synchronized(fotaActionLock) {
            handleFotaActionsLocked(fotaEngine.start(ready.binary))
        }
        FotaService.start(context.applicationContext)
    }

    fun cancelFirmwareFlash() {
        fotaOpGen.incrementAndGet()
        fotaJob?.cancel()
        fotaJob = null
        synchronized(fotaActionLock) {
            if (fotaEngine.isActive) {
                fotaWatchdogGen.incrementAndGet()
                fotaWatchdogJob?.cancel()
                fotaWatchdogJob = null
                handleFotaActionsLocked(fotaEngine.cancel())
            } else {
                _fotaState.value = FotaState.Idle()
            }
        }
    }

    fun dismissFotaErrorOrResult() {
        if (!fotaEngine.isActive) {
            val priorCheck = (_fotaState.value as? FotaState.Idle)?.checkResult
            _fotaState.value = FotaState.Idle(checkResult = priorCheck)
        }
    }

    private fun handleFotaActionsLocked(actions: List<FotaAction>) {
        val curGen = sessionGen.get()
        actions.forEach { action ->
            when (action) {
                is FotaAction.SendFrame -> {
                    armFotaWatchdogLocked()
                    enqueueSend(action.id, action.payload, expectedGen = curGen)
                }
                is FotaAction.Progress -> {
                    val snap = action.snapshot
                    val elapsedSec = ((SystemClock.elapsedRealtime() - fotaTransferStartMs) / 1000.0)
                        .coerceAtLeast(0.5)
                    val kbps = ((snap.bytesTransferred / 1024.0) / elapsedSec).toInt().coerceAtLeast(0)
                    _fotaState.value = FotaState.Transferring(
                        stage = snap.stage,
                        progress = snap.progress,
                        currentSegment = snap.currentSegmentIndex,
                        totalSegments = snap.totalSegments,
                        bytesPerSec = kbps,
                        canCancel = snap.canCancel,
                    )
                }
                FotaAction.Completed -> {
                    fotaWatchdogGen.incrementAndGet()
                    fotaWatchdogJob?.cancel()
                    fotaWatchdogJob = null
                    prefs.clearCachedVersions()
                    _state.update { it.copy(swVersion = null, build = null) }
                    _fotaState.value = FotaState.Succeeded(previousVersion = fotaPreFlashVersion)
                    release(HOLD_FOTA)
                }
                is FotaAction.Failed -> {
                    fotaWatchdogGen.incrementAndGet()
                    fotaWatchdogJob?.cancel()
                    fotaWatchdogJob = null
                    _fotaState.value = FotaState.Failed(action.error)
                    release(HOLD_FOTA)
                }
            }
        }
    }

    private fun armFotaWatchdogLocked() {
        val watchdogGen = fotaWatchdogGen.incrementAndGet()
        fotaWatchdogJob?.cancel()
        fotaWatchdogJob = scope.launch {
            delay(FOTA_PACKET_TIMEOUT_MS)
            synchronized(fotaActionLock) {
                if (fotaWatchdogGen.get() == watchdogGen && fotaEngine.isActive) {
                    handleFotaActionsLocked(fotaEngine.onTimeout())
                }
            }
        }
    }

    // ---- Samsung BLE Fast Pair ----

    fun startFastPairScan() {
        if (!hasScanPermission()) return
        stopFastPairScan()
        val gen = fastPairGen.incrementAndGet()
        val scanner = SamsungBleScanner(app)
        interactiveBleScanner = scanner
        _fastPairState.value = FastPairState.Scanning
        val started = scanner.start { nearby ->
            if (fastPairGen.get() != gen) return@start
            val current = _fastPairState.value
            if (current is FastPairState.Bonding || current is FastPairState.Paired) return@start
            // Prefer stronger signal or newly discovered Buds Pro.
            val existing = (current as? FastPairState.Discovered)?.device
            if (existing == null || existing.address == nearby.address || nearby.rssi > existing.rssi + 4) {
                _fastPairState.value = FastPairState.Discovered(nearby)
            }
        }
        if (!started && fastPairGen.get() == gen) {
            _fastPairState.value = FastPairState.Error("Bluetooth scanner unavailable")
        }
    }

    fun stopFastPairScan() {
        fastPairGen.incrementAndGet()
        bondTimeoutJob?.cancel()
        bondTimeoutJob = null
        interactiveBleScanner?.stop()
        interactiveBleScanner = null
        unregisterBondReceiver()
        if (_fastPairState.value !is FastPairState.Paired) {
            _fastPairState.value = FastPairState.Idle
        }
    }

    fun resetFastPairState() {
        stopFastPairScan()
        _fastPairState.value = FastPairState.Idle
    }

    fun pairDiscoveredDevice(device: NearbyBudsPro) {
        if (!hasPermission()) return
        val gen = fastPairGen.incrementAndGet()
        bondTimeoutJob?.cancel()
        bondTimeoutJob = null
        interactiveBleScanner?.stop()
        interactiveBleScanner = null
        val remote = try {
            adapter?.getRemoteDevice(device.address)
        } catch (_: IllegalArgumentException) {
            null
        }
        if (remote == null) {
            _fastPairState.value = FastPairState.Error("Invalid Bluetooth address")
            return
        }
        if (remote.bondState == BluetoothDevice.BOND_BONDED) {
            selectDevice(remote.address)
            _fastPairState.value = FastPairState.Paired(remote.address)
            return
        }
        _fastPairState.value = FastPairState.Bonding(device)
        registerBondReceiver(remote.address, gen)
        if (!remote.createBond()) {
            unregisterBondReceiver()
            _fastPairState.value = FastPairState.Error("Could not start Bluetooth pairing")
            return
        }
        bondTimeoutJob = scope.launch {
            delay(BOND_TIMEOUT_MS)
            if (fastPairGen.get() == gen && _fastPairState.value is FastPairState.Bonding) {
                unregisterBondReceiver()
                _fastPairState.value = FastPairState.Error("Pairing timed out")
            }
        }
    }

    private fun registerBondReceiver(targetAddress: String, gen: Long) {
        unregisterBondReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (fastPairGen.get() != gen) return
                if (intent.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
                val dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (dev == null || !dev.address.equals(targetAddress, ignoreCase = true)) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                    BluetoothDevice.BOND_BONDED -> {
                        bondTimeoutJob?.cancel()
                        bondTimeoutJob = null
                        unregisterBondReceiver()
                        selectDevice(dev.address)
                        _fastPairState.value = FastPairState.Paired(dev.address)
                    }
                    BluetoothDevice.BOND_NONE -> {
                        bondTimeoutJob?.cancel()
                        bondTimeoutJob = null
                        unregisterBondReceiver()
                        _fastPairState.value = FastPairState.Error("Pairing was cancelled or timed out")
                    }
                }
            }
        }
        bondReceiver = receiver
        app.registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), Context.RECEIVER_EXPORTED)
    }

    private fun unregisterBondReceiver() {
        val r = bondReceiver ?: return
        bondReceiver = null
        try {
            app.unregisterReceiver(r)
        } catch (_: Exception) {
        }
    }

    // ---- touch lock ----

    fun setLockTouch(enabled: Boolean) {
        prefs.setLockTouch(enabled)
        requestTileRefresh(LockTileService::class.java)
        synchronized(oneshotLock) {
            oneshotLockJob?.cancel()
            oneshotLockJob = null
            if (session != null) {
                send(Msg.LOCK_TOUCHPAD, if (enabled) 1 else 0)
            } else {
                oneshotLockJob = scope.launch { syncLockOnce() }
            }
        }
    }

    suspend fun syncLockOnce(timeoutMs: Long = 25_000): Boolean {
        acquire(HOLD_ONESHOT)
        try {
            return withTimeoutOrNull(timeoutMs) {
                _link.first { it == Link.CONNECTED }
                var acked = false
                repeat(3) {
                    val want = prefs.lockTouch.value
                    if (acked) return@repeat
                    withContext(txDispatcher) {
                        sendRawOnTx(Msg.LOCK_TOUCHPAD, byteArrayOf(if (want) 1 else 0))
                    }
                    acked = withTimeoutOrNull(2_000) { lockAcks.first { it == want } } != null
                }
                delay(3_500)
                acked
            } ?: false
        } finally {
            release(HOLD_ONESHOT)
        }
    }

    // ---- hardware settings ----

    /** Unified setter for the 4-way Voice Detect selector (null = Off, 0 = 5s, 1 = 10s, 2 = 15s). */
    fun setVoiceDetectSelection(durationOrNull: Int?) {
        if (durationOrNull == null) {
            setDetectConversations(false)
        } else {
            if (!_state.value.detectConversations) {
                setDetectConversations(true)
            }
            setDetectConversationsDuration(durationOrNull)
        }
    }

    fun setNoiseMode(mode: Int) {
        prefs.setLastNoiseMode(mode)
        requestTileRefresh(NoiseTileService::class.java)
        synchronized(oneshotLock) {
            oneshotNoiseJob?.cancel()
            oneshotNoiseJob = null
            if (session != null) {
                command(Msg.NOISE_CONTROLS, mode) { copy(noiseMode = mode) }
            } else {
                _state.update { it.copy(noiseMode = mode) }
                oneshotNoiseJob = scope.launch { syncNoiseModeOnce(mode) }
            }
        }
    }

    fun cycleNoiseMode(): Int {
        val current = _state.value.noiseMode ?: prefs.lastNoiseMode.value
        val next = NoiseMode.next(current)
        setNoiseMode(next)
        return next
    }

    suspend fun syncNoiseModeOnce(mode: Int, timeoutMs: Long = 15_000): Boolean {
        acquire(HOLD_ONESHOT)
        try {
            return withTimeoutOrNull(timeoutMs) {
                _link.first { it == Link.CONNECTED }
                withContext(txDispatcher) {
                    sendRawOnTx(Msg.NOISE_CONTROLS, byteArrayOf(mode.toByte()))
                }
                delay(1_200)
                true
            } ?: false
        } finally {
            release(HOLD_ONESHOT)
        }
    }

    fun setAncLevel(level: Int) = command(Msg.NOISE_REDUCTION_LEVEL, level) { copy(ancLevel = level) }

    fun setAmbientVolume(v: Int) = command(Msg.AMBIENT_VOLUME, v) { copy(ambientVolume = v) }
    fun setEqualizer(preset: Int) = command(Msg.EQUALIZER, preset) { copy(equalizer = preset) }
    fun setGamingMode(on: Boolean) = command(Msg.GAMING_MODE, on.bit) { copy(gamingMode = on) }

    /** 0xAF payload is inverted on Buds Pro firmware: 0 = enabled, 1 = disabled. */
    fun setSeamlessConnection(on: Boolean) =
        command(Msg.SET_SEAMLESS_CONNECTION, (!on).bit) { copy(seamlessConnection = on) }

    /** 0x79 touch-and-hold noise cycle; requires at least 2 active modes. */
    fun setNoiseControlCycle(anc: Boolean, ambient: Boolean, off: Boolean) {
        val count = anc.bit + ambient.bit + off.bit
        if (count < 2) return
        command(
            Msg.SET_NOISE_CONTROLS_CYCLE,
            anc.bit, ambient.bit, off.bit,
            anc.bit, ambient.bit, off.bit,
        ) {
            copy(noiseCycleAnc = anc, noiseCycleAmbient = ambient, noiseCycleOff = off)
        }
    }

    private fun setDetectConversations(on: Boolean) =
        command(Msg.SET_DETECT_CONVERSATIONS, on.bit) { copy(detectConversations = on) }
    private fun setDetectConversationsDuration(d: Int) =
        command(Msg.SET_DETECT_CONVERSATIONS_DURATION, d) { copy(detectConversationsDuration = d) }
    fun setOutsideDoubleTap(on: Boolean) = command(Msg.OUTSIDE_DOUBLE_TAP, on.bit) { copy(outsideDoubleTap = on) }
    fun setTouchOptions(left: Int, right: Int) =
        command(Msg.SET_TOUCHPAD_OPTION, left, right) { copy(touchOptionL = left, touchOptionR = right) }

    fun findEarbuds(start: Boolean) =
        command(if (start) Msg.FIND_MY_EARBUDS_START else Msg.FIND_MY_EARBUDS_STOP) { copy(findingEarbuds = start) }

    private val Boolean.bit get() = if (this) 1 else 0
}
