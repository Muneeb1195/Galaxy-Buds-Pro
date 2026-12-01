package dev.pk.budspro.protocol

/**
 * Pure decoder for Samsung Galaxy Buds Pro (SM-R190) canonical firmware version strings
 * (e.g., R190XXU0AVF1) from either:
 * - 0xB4 FOTA_DEVICE_INFO_SW_VERSION (ASCII version payload)
 * - 0x26 DEBUG_GET_ALL_DATA (compact 3-byte Samsung SW version bitfield)
 */
object SwVersionDecoder {
    private val VERSION_REGEX = Regex("""R190[A-Z0-9]{7,9}""")
    private val YEAR_CODES = arrayOf("O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z")
    private val MONTH_CODES = arrayOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L")
    private val REV_CODES = arrayOf(
        "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
        "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N", "O", "P",
    )

    /** Decodes ASCII response from 0xB4 FOTA_DEVICE_INFO_SW_VERSION. */
    fun decodeFromFotaInfo(payload: ByteArray): String? {
        if (payload.isEmpty()) return null
        val ascii = payload.map { b ->
            val c = b.toInt() and 0xFF
            if (c in 0x20..0x7E) c.toChar() else ' '
        }.joinToString("")
        return VERSION_REGEX.find(ascii)?.value
    }

    /**
     * Decodes Samsung SM-R190 SW version from 0x26 DEBUG_GET_ALL_DATA payload.
     * Bytes [1..3] on Buds Pro encode [swVar/binaryType, (year << 4) | month, revision],
     * matching GalaxyBudsClient's DebugGetAllDataParser layout.
     */
    fun decodeFromDebugAllData(payload: ByteArray): String? {
        // First check if an ASCII R190... string is already embedded directly.
        decodeFromFotaInfo(payload)?.let { return it }

        if (payload.size < 4) return null
        val swVarByte = payload[1].u
        val yearMonthByte = payload[2].u
        val revByte = payload[3].u

        val swType = if ((swVarByte and 0x0F) == 0) "E" else "U"
        val yearIdx = (yearMonthByte shr 4) and 0x0F
        val monthIdx = (yearMonthByte and 0x0F) - 1
        val year = YEAR_CODES.getOrNull(yearIdx) ?: return null
        val month = MONTH_CODES.getOrNull(monthIdx) ?: return null
        val rev = REV_CODES.getOrNull(revByte) ?: return null

        return "R190XX${swType}0A$year$month$rev"
    }

    /**
     * Compares two Samsung SM-R190 firmware strings (e.g., R190XXU0AVF1 vs R190XXU0AXB1).
     * Returns > 0 if [latest] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareVersions(current: String?, latest: String?): Int {
        val c = current?.trim()?.uppercase()
        val l = latest?.trim()?.uppercase()
        if (c.isNullOrEmpty() || l.isNullOrEmpty()) return 0
        if (c == l) return 0
        // Compare trailing 4-char Samsung release suffix (e.g., AVF1 vs AXB1) when prefixes match.
        val cSuffix = c.takeLast(4)
        val lSuffix = l.takeLast(4)
        return lSuffix.compareTo(cSuffix)
    }

    /** Standard ascending comparator: returns > 0 if [a] is newer than [b], < 0 if older, 0 if equal. */
    fun compareAscending(a: String?, b: String?): Int = compareVersions(current = b, latest = a)

    fun isNewer(current: String?, latest: String?): Boolean = compareVersions(current, latest) > 0
}
