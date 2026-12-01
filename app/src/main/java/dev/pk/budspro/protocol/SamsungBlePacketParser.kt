package dev.pk.budspro.protocol

enum class BudsProColor { PHANTOM_BLACK, PHANTOM_SILVER, PHANTOM_VIOLET, UNKNOWN }

/** Nearby Galaxy Buds Pro discovered via Samsung 0x0075 BLE Nearby Device Scanning beacon. */
data class NearbyBudsPro(
    val address: String,
    val name: String?,
    val color: BudsProColor,
    val rssi: Int,
    val pairingMode: Boolean,
    val alreadyBonded: Boolean = false,
) {
    val isVeryClose: Boolean get() = rssi >= VERY_CLOSE_RSSI

    companion object {
        const val VERY_CLOSE_RSSI = -52
    }
}

/**
 * Pure parser for Samsung Electronics BLE manufacturer-specific advertisements (Company ID 0x0075).
 *
 * Samsung Galaxy Buds Pro (SM-R190) broadcast a 0x0075 beacon whenever the charging case lid
 * opens or the earbuds enter pairing mode. Typical Samsung Nearby Device payload prefix:
 *   [0x42, 0x09, 0x81, 0x02, ..., modelIdHi, modelIdLo, ...]
 * where Buds Pro device IDs are 0x0142 (Phantom Black), 0x0143 (Phantom Silver), 0x0144 (Phantom Violet),
 * followed by the Classic Bluetooth MAC address in the beacon frame.
 */
object SamsungBlePacketParser {
    const val SAMSUNG_COMPANY_ID = 0x0075
    const val DEFAULT_MIN_RSSI = -65

    private val BUDS_PRO_IDS = mapOf(
        0x0142 to BudsProColor.PHANTOM_BLACK,
        0x0143 to BudsProColor.PHANTOM_SILVER,
        0x0144 to BudsProColor.PHANTOM_VIOLET,
    )

    fun parse(
        manufacturerData: ByteArray?,
        bleAddress: String,
        deviceName: String?,
        rssi: Int,
        minRssi: Int = DEFAULT_MIN_RSSI,
    ): NearbyBudsPro? {
        if (rssi < minRssi) return null

        val nameMatchesBudsPro = deviceName?.contains("Buds Pro", ignoreCase = true) == true
        if (manufacturerData == null || manufacturerData.size < 6) {
            return if (nameMatchesBudsPro) {
                NearbyBudsPro(
                    address = bleAddress,
                    name = deviceName,
                    color = BudsProColor.UNKNOWN,
                    rssi = rssi,
                    pairingMode = true,
                )
            } else {
                null
            }
        }

        // Standard Samsung Nearby Device Scanning packet begins with 0x42 0x09 (Buds/Wearables).
        val isSamsungNearby = manufacturerData[0].u == 0x42 && manufacturerData[1].u == 0x09
        var matchedColor: BudsProColor? = null
        var pairingMode = false
        var classicMac: String? = null

        if (isSamsungNearby) {
            // Search for Buds Pro 16-bit model/color ID (0x0142 / 0x0143 / 0x0144) in known header window.
            for (i in 2 until minOf(manufacturerData.size - 1, 16)) {
                val id = (manufacturerData[i].u shl 8) or manufacturerData[i + 1].u
                val color = BUDS_PRO_IDS[id]
                if (color != null) {
                    matchedColor = color
                    // Pairing/discoverable bit is set in the nearby state flags byte (offset 2 or 3).
                    pairingMode = (manufacturerData[2].u and 0x01) != 0 || manufacturerData[3].u == 0x02
                    // When the full 24+ byte Samsung Nearby frame is present, Classic BT MAC sits at [15..20].
                    if (manufacturerData.size >= 21) {
                        classicMac = formatMac(manufacturerData, 15)
                    }
                    break
                }
            }
        }

        if (matchedColor == null && !nameMatchesBudsPro) return null

        return NearbyBudsPro(
            address = classicMac ?: bleAddress,
            name = deviceName,
            color = matchedColor ?: BudsProColor.UNKNOWN,
            rssi = rssi,
            pairingMode = pairingMode || nameMatchesBudsPro,
        )
    }

    private fun formatMac(bytes: ByteArray, offset: Int): String? {
        if (offset + 6 > bytes.size) return null
        var allZero = true
        val sb = StringBuilder(17)
        for (i in 0 until 6) {
            val b = bytes[offset + i].u
            if (b != 0) allZero = false
            if (i > 0) sb.append(':')
            sb.append(String.format("%02X", b))
        }
        return if (allZero) null else sb.toString()
    }
}
