package dev.pk.budspro

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import dev.pk.budspro.protocol.NearbyBudsPro
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates interactive foreground Samsung BLE Fast Pair discovery and Classic Bluetooth bonding.
 */
@SuppressLint("MissingPermission")
internal class FastPairController(
    private val app: Context,
    private val scope: CoroutineScope,
    private val hasScanPermission: () -> Boolean,
    private val hasConnectPermission: () -> Boolean,
    private val remoteDevice: (String) -> BluetoothDevice?,
    private val onBonded: (String) -> Unit,
) {
    private val _state = MutableStateFlow<FastPairState>(FastPairState.Idle)
    val state: StateFlow<FastPairState> = _state

    private val gen = AtomicLong(0L)
    private var scanner: SamsungBleScanner? = null
    private var bondReceiver: BroadcastReceiver? = null
    private var bondTimeoutJob: Job? = null

    fun startScan() {
        if (!hasScanPermission()) return
        stopScan()
        val curGen = gen.incrementAndGet()
        val bleScanner = SamsungBleScanner(app)
        scanner = bleScanner
        _state.value = FastPairState.Scanning
        val started = bleScanner.start { nearby ->
            if (gen.get() != curGen) return@start
            val current = _state.value
            if (current is FastPairState.Bonding || current is FastPairState.Paired) return@start
            // Prefer stronger signal or newly discovered Buds Pro.
            val existing = (current as? FastPairState.Discovered)?.device
            if (existing == null || existing.address == nearby.address || nearby.rssi > existing.rssi + 4) {
                _state.value = FastPairState.Discovered(nearby)
            }
        }
        if (!started && gen.get() == curGen) {
            _state.value = FastPairState.Error("Bluetooth scanner unavailable")
        }
    }

    fun stopScan() {
        gen.incrementAndGet()
        bondTimeoutJob?.cancel()
        bondTimeoutJob = null
        scanner?.stop()
        scanner = null
        unregisterBondReceiver()
        if (_state.value !is FastPairState.Paired) {
            _state.value = FastPairState.Idle
        }
    }

    fun reset() {
        stopScan()
        _state.value = FastPairState.Idle
    }

    fun pair(device: NearbyBudsPro) {
        if (!hasConnectPermission()) return
        val curGen = gen.incrementAndGet()
        bondTimeoutJob?.cancel()
        bondTimeoutJob = null
        scanner?.stop()
        scanner = null
        val remote = remoteDevice(device.address)
        if (remote == null) {
            _state.value = FastPairState.Error("Invalid Bluetooth address")
            return
        }
        if (remote.bondState == BluetoothDevice.BOND_BONDED) {
            onBonded(remote.address)
            _state.value = FastPairState.Paired(remote.address)
            return
        }
        _state.value = FastPairState.Bonding(device)
        registerBondReceiver(remote.address, curGen)
        if (!remote.createBond()) {
            unregisterBondReceiver()
            _state.value = FastPairState.Error("Could not start Bluetooth pairing")
            return
        }
        bondTimeoutJob = scope.launch {
            delay(BOND_TIMEOUT_MS)
            if (gen.get() == curGen && _state.value is FastPairState.Bonding) {
                unregisterBondReceiver()
                _state.value = FastPairState.Error("Pairing timed out")
            }
        }
    }

    private fun registerBondReceiver(targetAddress: String, curGen: Long) {
        unregisterBondReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (gen.get() != curGen) return
                if (intent.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
                val dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (dev == null || !dev.address.equals(targetAddress, ignoreCase = true)) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                    BluetoothDevice.BOND_BONDED -> {
                        bondTimeoutJob?.cancel()
                        bondTimeoutJob = null
                        unregisterBondReceiver()
                        onBonded(dev.address)
                        _state.value = FastPairState.Paired(dev.address)
                    }
                    BluetoothDevice.BOND_NONE -> {
                        bondTimeoutJob?.cancel()
                        bondTimeoutJob = null
                        unregisterBondReceiver()
                        _state.value = FastPairState.Error("Pairing was cancelled or timed out")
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

    private companion object {
        const val BOND_TIMEOUT_MS = 30_000L
    }
}
