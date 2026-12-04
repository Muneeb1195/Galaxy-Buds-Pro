package dev.pk.budspro

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.service.quicksettings.TileService
import android.util.Log
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.Msg
import dev.pk.budspro.protocol.NearbyBudsPro
import dev.pk.budspro.protocol.NoiseMode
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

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

    private val _link = MutableStateFlow(Link.DISCONNECTED)
    val link: StateFlow<Link> = _link

    private val _state = MutableStateFlow(BudsState())
    val state: StateFlow<BudsState> = _state

    /** Consecutive failed connection attempts, used for exponential backoff and UI hint. */
    private val _failures = MutableStateFlow(0)
    val failures: StateFlow<Int> = _failures

    private val fota = FotaCoordinator(
        scope = scope,
        currentState = { _state.value },
        awaitLiveSwVersion = ::awaitLiveSwVersion,
        isSessionOpen = { session != null },
        currentSessionGen = { sessionGen.get() },
        sendFrame = { id, payload, expectedGen -> enqueueSend(id, payload, expectedGen) },
        acquireLease = { acquire(HOLD_FOTA) },
        releaseLease = { release(HOLD_FOTA) },
        onVersionsCleared = {
            prefs.clearCachedVersions()
            _state.update { it.copy(swVersion = null, build = null) }
        },
    )
    val fotaState: StateFlow<FotaState> = fota.state

    private val fastPair: FastPairController by lazy {
        FastPairController(
            app = app,
            scope = scope,
            hasScanPermission = ::hasScanPermission,
            hasConnectPermission = ::hasPermission,
            remoteDevice = { address ->
                try {
                    adapter?.getRemoteDevice(address)
                } catch (_: IllegalArgumentException) {
                    null
                }
            },
            onBonded = ::selectDevice,
        )
    }
    val fastPairState: StateFlow<FastPairState> get() = fastPair.state

    @Volatile private var session: BudsSession? = null
    @Volatile private var connectedAddress: String? = null
    @Volatile private var sessionScope: CoroutineScope? = null
    private val sessionGen = AtomicLong(0L)
    private val holders = HashMap<String, Int>()
    private var loopRunning = false
    private val wakeup = Channel<Unit>(Channel.CONFLATED)
    private val lockAcks = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
    private val swVersionUpdates = MutableSharedFlow<String>(extraBufferCapacity = 4)
    @Volatile private var lastRelock = 0L
    private val oneshotLock = Any()
    private var oneshotLockJob: Job? = null
    private var oneshotNoiseJob: Job? = null

    private val frameHandler by lazy {
        BudsFrameHandler(
            prefs = prefs,
            state = _state,
            fota = fota,
            lockAcks = lockAcks,
            isSessionValid = { expected, gen -> session === expected && sessionGen.get() == gen },
            isGenCurrent = { gen -> sessionGen.get() == gen },
            currentAddress = { connectedAddress },
            sendCommand = { id, gen -> send(id, expectedGen = gen) },
            relock = { force, gen -> relock(force = force, expectedGen = gen) },
            onNoiseModeUpdated = { requestTileRefresh(NoiseTileService::class.java) },
            onSwVersionUpdated = { swVersionUpdates.tryEmit(it) },
        )
    }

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
            frameHandler.onConnected(device.address, curSessionScope, gen)
            try {
                s.readLoop { frame -> frameHandler.handle(frame, s, curSessionScope, gen) }
            } finally {
                sessionGen.incrementAndGet()
                curSessionScope.cancel()
                synchronized(this) {
                    if (session === s) session = null
                    if (sessionScope === curSessionScope) sessionScope = null
                    connectedAddress = null
                }
                fota.onDisconnected()
                frameHandler.onDisconnected()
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

    private fun requestTileRefresh(serviceClass: Class<out TileService>) {
        try {
            TileService.requestListeningState(app, ComponentName(app, serviceClass))
        } catch (_: Exception) {
        }
    }

    private fun relock(force: Boolean = false, expectedGen: Long? = sessionGen.get()) {
        if (!prefs.lockTouch.value || fota.isActive) return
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

    private suspend fun awaitLiveSwVersion(): String? {
        if (frameHandler.hasLiveSwVersion) return _state.value.swVersion
        if (session == null) return _state.value.swVersion
        frameHandler.requestLiveSwVersion(sessionGen.get())
        withTimeoutOrNull(2_000) { swVersionUpdates.first() }
        return _state.value.swVersion
    }

    fun checkFirmwareUpdate() = fota.checkUpdate()
    fun downloadLatestFirmware() = fota.downloadLatest()
    fun loadLocalFirmware(context: Context, uri: Uri) = fota.loadLocal(context, uri)
    fun startFirmwareFlash(context: Context) = fota.startFlash(context)
    fun cancelFirmwareFlash() = fota.cancel()
    fun dismissFotaErrorOrResult() = fota.dismissErrorOrResult()

    // ---- Samsung BLE Fast Pair ----

    fun startFastPairScan() = fastPair.startScan()
    fun stopFastPairScan() = fastPair.stopScan()
    fun resetFastPairState() = fastPair.reset()
    fun pairDiscoveredDevice(device: NearbyBudsPro) = fastPair.pair(device)

    // ---- touch lock & one-shot sync ----

    private suspend fun runOneshotSync(timeoutMs: Long, block: suspend () -> Boolean): Boolean {
        acquire(HOLD_ONESHOT)
        return try {
            withTimeoutOrNull(timeoutMs) {
                _link.first { it == Link.CONNECTED }
                block()
            } ?: false
        } finally {
            release(HOLD_ONESHOT)
        }
    }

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

    suspend fun syncLockOnce(timeoutMs: Long = 25_000): Boolean = runOneshotSync(timeoutMs) {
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

    private suspend fun syncNoiseModeOnce(mode: Int, timeoutMs: Long = 15_000): Boolean = runOneshotSync(timeoutMs) {
        withContext(txDispatcher) {
            sendRawOnTx(Msg.NOISE_CONTROLS, byteArrayOf(mode.toByte()))
        }
        delay(1_200)
        true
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
