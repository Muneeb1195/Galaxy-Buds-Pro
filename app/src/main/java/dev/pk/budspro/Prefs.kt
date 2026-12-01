package dev.pk.budspro

import android.content.Context
import androidx.core.content.edit
import dev.pk.budspro.protocol.NoiseMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** SharedPreferences-backed reactive settings store for touch lock, device selection, and cached metadata. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    private val _lockTouch = MutableStateFlow(sp.getBoolean(KEY_LOCK, true))
    val lockTouch: StateFlow<Boolean> = _lockTouch

    private val _address = MutableStateFlow(sp.getString(KEY_ADDRESS, null))
    val address: StateFlow<String?> = _address

    private val _lastNoiseMode = MutableStateFlow(sp.getInt(KEY_LAST_NOISE_MODE, NoiseMode.OFF))
    val lastNoiseMode: StateFlow<Int> = _lastNoiseMode

    fun setLockTouch(v: Boolean) = putBool(KEY_LOCK, v, _lockTouch)
    fun setAddress(v: String?) = putString(KEY_ADDRESS, v, _address)
    fun setLastNoiseMode(v: Int) = putInt(KEY_LAST_NOISE_MODE, v, _lastNoiseMode)

    fun getCachedBuild(deviceAddress: String?): String? = getCachedForAddress(deviceAddress, KEY_CACHED_BUILD_VAL)

    fun setCachedBuild(deviceAddress: String?, build: String) =
        setCachedForAddress(deviceAddress, KEY_CACHED_BUILD_VAL, build)

    fun getCachedSwVersion(deviceAddress: String?): String? = getCachedForAddress(deviceAddress, KEY_CACHED_SW_VAL)

    fun setCachedSwVersion(deviceAddress: String?, swVersion: String) =
        setCachedForAddress(deviceAddress, KEY_CACHED_SW_VAL, swVersion)

    /** Clears cached firmware version & build strings after a successful FOTA flash. */
    fun clearCachedVersions() {
        sp.edit {
            remove(KEY_CACHED_BUILD_VAL)
            remove(KEY_CACHED_SW_VAL)
        }
    }

    private fun getCachedForAddress(deviceAddress: String?, valueKey: String): String? {
        if (deviceAddress.isNullOrBlank()) return null
        return if (sp.getString(KEY_CACHED_BUILD_ADDR, null) == deviceAddress) {
            sp.getString(valueKey, null)
        } else {
            null
        }
    }

    private fun setCachedForAddress(deviceAddress: String?, valueKey: String, value: String) {
        if (deviceAddress.isNullOrBlank()) return
        sp.edit {
            if (sp.getString(KEY_CACHED_BUILD_ADDR, null) != deviceAddress) {
                remove(KEY_CACHED_BUILD_VAL)
                remove(KEY_CACHED_SW_VAL)
                putString(KEY_CACHED_BUILD_ADDR, deviceAddress)
            }
            putString(valueKey, value)
        }
    }

    private fun putBool(key: String, value: Boolean, flow: MutableStateFlow<Boolean>) {
        sp.edit { putBoolean(key, value) }
        flow.value = value
    }

    private fun putInt(key: String, value: Int, flow: MutableStateFlow<Int>) {
        sp.edit { putInt(key, value) }
        flow.value = value
    }

    private fun putString(key: String, value: String?, flow: MutableStateFlow<String?>) {
        sp.edit { putString(key, value) }
        flow.value = value
    }

    private companion object {
        const val KEY_LOCK = "lock_touch"
        const val KEY_ADDRESS = "address"
        const val KEY_LAST_NOISE_MODE = "last_noise_mode"
        const val KEY_CACHED_BUILD_ADDR = "cached_build_addr"
        const val KEY_CACHED_BUILD_VAL = "cached_build_val"
        const val KEY_CACHED_SW_VAL = "cached_sw_val"
    }
}
