package dev.pk.budspro.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/** One flashable segment inside an official Samsung Galaxy Buds FOTA binary. */
data class FirmwareSegment(
    val id: Int,
    val crc32: Long,
    val offset: Int,
    val size: Int,
)

sealed interface FirmwareParseResult {
    data class Valid(val binary: FirmwareBinary) : FirmwareParseResult
    data object InvalidFormat : FirmwareParseResult
    data object ChecksumMismatch : FirmwareParseResult
    data object WrongModel : FirmwareParseResult
}

/**
 * Validated Samsung Galaxy Buds Pro (SM-R190) FOTA binary package.
 *
 * Official Samsung Buds `.bin` layout:
 * - [0..3]  uint32 LE magic = 0xCAFECAFE
 * - [4..7]  uint32 LE total data size
 * - [8..11] uint32 LE segment count (1..32)
 * - [12..]  segment table entries, each 16 bytes:
 *           id (uint32 LE), crc32 (uint32 LE), offset (uint32 LE), size (uint32 LE)
 * - Followed by raw segment payloads at their declared offsets.
 */
class FirmwareBinary(
    val segments: List<FirmwareSegment>,
    val totalSize: Int,
    val detectedVersion: String?,
    private val rawBytes: ByteArray,
) {
    /** Total payload bytes across all segments to be streamed to earbuds. */
    val totalSegmentBytes: Long = segments.sumOf { it.size.toLong() }

    /** Serializes the FOTA_OPEN (0xBC) segment table header expected by Buds Pro bootloader. */
    fun encodeOpenSessionPayload(): ByteArray {
        val buf = ByteBuffer.allocate(1 + segments.size * 9).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(segments.size.toByte())
        segments.forEach { seg ->
            buf.put(seg.id.toByte())
            buf.putInt(seg.crc32.toInt())
            buf.putInt(seg.size)
        }
        return buf.array()
    }

    /** Reads up to [maxLen] bytes of [segmentId] starting at [relativeOffset]. */
    fun readChunk(segmentId: Int, relativeOffset: Int, maxLen: Int): ByteArray? {
        val seg = segments.firstOrNull { it.id == segmentId } ?: return null
        if (relativeOffset < 0 || relativeOffset >= seg.size || maxLen <= 0) return null
        val count = minOf(maxLen, seg.size - relativeOffset)
        val start = seg.offset + relativeOffset
        return rawBytes.copyOfRange(start, start + count)
    }

    fun segmentById(segmentId: Int): FirmwareSegment? = segments.firstOrNull { it.id == segmentId }

    companion object {
        const val MAGIC: Int = 0xCAFECAFE.toInt()
        private const val HEADER_SIZE = 12
        private const val ENTRY_SIZE = 16
        private const val MAX_SEGMENTS = 32
        private val OTHER_MODELS = listOf("R170", "R175", "R177", "R180", "R400", "R510", "R530", "R630")
        private val R190_VERSION_REGEX = Regex("""R190[A-Z0-9]{7,9}""")

        /** Parses and strictly verifies magic, bounds, model compatibility, and per-segment CRC32. */
        fun parseAndValidate(bytes: ByteArray, filenameHint: String? = null): FirmwareParseResult {
            val hintUpper = filenameHint?.uppercase().orEmpty()
            if (OTHER_MODELS.any { hintUpper.contains(it) } && !hintUpper.contains("R190")) {
                return FirmwareParseResult.WrongModel
            }
            if (bytes.size < HEADER_SIZE + ENTRY_SIZE) return FirmwareParseResult.InvalidFormat

            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = bb.int
            if (magic != MAGIC) return FirmwareParseResult.InvalidFormat

            val declaredTotal = bb.int
            val segmentCount = bb.int
            if (segmentCount !in 1..MAX_SEGMENTS) return FirmwareParseResult.InvalidFormat
            if (declaredTotal <= 0 || declaredTotal > bytes.size) return FirmwareParseResult.InvalidFormat

            val tableEnd = HEADER_SIZE + segmentCount * ENTRY_SIZE
            if (tableEnd > bytes.size) return FirmwareParseResult.InvalidFormat

            val segments = ArrayList<FirmwareSegment>(segmentCount)
            val crc = CRC32()
            repeat(segmentCount) {
                val id = bb.int
                val expectedCrc = bb.int.toLong() and 0xFFFFFFFFL
                val offset = bb.int
                val size = bb.int
                if (id < 0 || id > 0xFF || offset < tableEnd || size <= 0 || offset.toLong() + size.toLong() > bytes.size) {
                    return FirmwareParseResult.InvalidFormat
                }
                crc.reset()
                crc.update(bytes, offset, size)
                if (crc.value != expectedCrc) {
                    return FirmwareParseResult.ChecksumMismatch
                }
                segments += FirmwareSegment(id = id, crc32 = expectedCrc, offset = offset, size = size)
            }

            // Scan header/ascii strings for model safety check and version extraction.
            val sampleLen = minOf(bytes.size, 64 * 1024)
            val asciiSample = buildString(sampleLen) {
                for (i in 0 until sampleLen) {
                    val c = bytes[i].toInt() and 0xFF
                    append(if (c in 0x20..0x7E) c.toChar() else ' ')
                }
            }
            val detectedR190 = R190_VERSION_REGEX.find(asciiSample)?.value
                ?: R190_VERSION_REGEX.find(hintUpper)?.value
            if (detectedR190 == null && OTHER_MODELS.any { asciiSample.contains("${it}XX") }) {
                return FirmwareParseResult.WrongModel
            }

            return FirmwareParseResult.Valid(
                FirmwareBinary(
                    segments = segments,
                    totalSize = bytes.size,
                    detectedVersion = detectedR190,
                    rawBytes = bytes,
                ),
            )
        }
    }
}
