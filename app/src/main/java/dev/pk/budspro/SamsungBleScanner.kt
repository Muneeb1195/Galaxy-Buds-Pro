package dev.pk.budspro

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import dev.pk.budspro.protocol.NearbyBudsPro
import dev.pk.budspro.protocol.SamsungBlePacketParser

/**
 * Hardware-filtered BLE scanner for Samsung 0x0075 Nearby Device Scanning beacons.
 * Uses BLUETOOTH_SCAN (neverForLocation), requiring zero location permissions.
 */
@SuppressLint("MissingPermission")
class SamsungBleScanner(private val context: Context) {
    private var scanner: BluetoothLeScanner? = null
    @Volatile private var activeCallback: ScanCallback? = null

    fun hasScanPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun start(
        minRssi: Int = SamsungBlePacketParser.DEFAULT_MIN_RSSI,
        onFound: (NearbyBudsPro) -> Unit,
    ): Boolean {
        if (!hasScanPermission()) return false
        if (activeCallback != null) return true
        stop()

        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        if (!adapter.isEnabled) return false
        val leScanner = adapter.bluetoothLeScanner ?: return false

        val filter = ScanFilter.Builder()
            .setManufacturerData(SamsungBlePacketParser.SAMSUNG_COMPANY_ID, byteArrayOf())
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (activeCallback !== this) return
                val record = result.scanRecord ?: return
                val mfgData = record.getManufacturerSpecificData(SamsungBlePacketParser.SAMSUNG_COMPANY_ID)
                val device = result.device ?: return
                val name = record.deviceName ?: runCatching {
                    if (Buds.hasPermission()) device.name else null
                }.getOrNull()
                val parsed = SamsungBlePacketParser.parse(
                    manufacturerData = mfgData,
                    bleAddress = device.address,
                    deviceName = name,
                    rssi = result.rssi,
                    minRssi = minRssi,
                ) ?: return
                val bonded = Buds.bondedDevices().any { it.address.equals(parsed.address, ignoreCase = true) }
                onFound(parsed.copy(alreadyBonded = bonded))
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "BLE scan failed: $errorCode")
            }
        }

        return try {
            leScanner.startScan(listOf(filter), settings, callback)
            scanner = leScanner
            activeCallback = callback
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start BLE scan: $e")
            false
        }
    }

    @Synchronized
    fun stop() {
        val cb = activeCallback ?: return
        try {
            scanner?.stopScan(cb)
        } catch (_: Exception) {
        }
        activeCallback = null
        scanner = null
    }

    private companion object {
        const val TAG = "SamsungBleScanner"
    }
}
