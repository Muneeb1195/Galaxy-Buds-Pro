package dev.pk.budspro.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class FotaStage { OPENING_SESSION, STREAMING_DATA, VERIFYING_COPY, REBOOTING }

sealed interface FotaError {
    data object LowBattery : FotaError
    data object NotCoupled : FotaError
    data object Disconnected : FotaError
    data object InvalidBinary : FotaError
    data object WrongModel : FotaError
    data class Network(val detail: String? = null) : FotaError
    data object Timeout : FotaError
    data object Cancelled : FotaError
    data class SessionRejected(val code: Int) : FotaError
    data class TransferRejected(val code: Int) : FotaError
}

data class FotaProgressSnapshot(
    val stage: FotaStage,
    val progress: Float,
    val currentSegmentIndex: Int,
    val totalSegments: Int,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val canCancel: Boolean,
)

sealed interface FotaAction {
    data class SendFrame(val id: Int, val payload: ByteArray) : FotaAction
    data class Progress(val snapshot: FotaProgressSnapshot) : FotaAction
    data object Completed : FotaAction
    data class Failed(val error: FotaError) : FotaAction
}

/**
 * Pure, unit-testable RFCOMM FOTA transfer state machine for Samsung Galaxy Buds Pro (SM-R190).
 *
 * Protocol flow:
 * 1. Host sends 0xBC FOTA_OPEN with validated segment table.
 * 2. Earbuds reply 0xBC [0x00] (OK) and 0xBD FOTA_CONTROL [CONTROL_SEND_MTU, mtuLo, mtuHi].
 * 3. Earbuds send 0xBD [CONTROL_READY_TO_DOWNLOAD, segId, offset(4B LE)] for each chunk;
 *    host streams 0xBE FOTA_DOWNLOAD_DATA [segId, offset(4B LE), chunkBytes...].
 * 4. Once all segments are acknowledged, earbuds send 0xBD [CONTROL_COMPLETE] (or host sends
 *    0xBF FOTA_UPDATE [UPDATE_COPY]) and earbuds commit flash & reply 0xBA FOTA_RESULT [0x00].
 */
class FotaTransferEngine {
    private var binary: FirmwareBinary? = null
    private var stage: FotaStage? = null
    private var negotiatedMtu: Int = DEFAULT_MTU
    private var activeSegmentId: Int = -1
    private var bytesSent: Long = 0L
    private var lastFrameId: Int = -1
    private var lastFramePayload: ByteArray = ByteArray(0)
    private var retryCount: Int = 0

    val isActive: Boolean
        @Synchronized get() = stage != null

    val canCancel: Boolean
        @Synchronized get() = stage == FotaStage.OPENING_SESSION || stage == FotaStage.STREAMING_DATA

    @Synchronized
    fun start(pkg: FirmwareBinary): List<FotaAction> {
        binary = pkg
        stage = FotaStage.OPENING_SESSION
        negotiatedMtu = DEFAULT_MTU
        activeSegmentId = pkg.segments.first().id
        bytesSent = 0L
        retryCount = 0

        val openPayload = pkg.encodeOpenSessionPayload()
        rememberTx(Msg.FOTA_OPEN, openPayload)
        return listOf(
            FotaAction.Progress(currentSnapshot()),
            FotaAction.SendFrame(Msg.FOTA_OPEN, openPayload),
        )
    }

    @Synchronized
    fun onFrame(frame: Frame): List<FotaAction> {
        val pkg = binary ?: return emptyList()
        if (stage == null) return emptyList()
        val p = frame.payload

        return when (frame.id) {
            Msg.FOTA_OPEN -> {
                if (p.isEmpty()) return emptyList()
                val status = p[0].u
                if (status != 0) {
                    reset()
                    listOf(FotaAction.Failed(FotaError.SessionRejected(status)))
                } else {
                    retryCount = 0
                    stage = FotaStage.STREAMING_DATA
                    listOf(FotaAction.Progress(currentSnapshot()))
                }
            }
            Msg.FOTA_CONTROL -> handleControl(pkg, p)
            Msg.FOTA_UPDATE -> {
                val status = if (p.isNotEmpty()) p[0].u else 0
                if (status != 0) {
                    reset()
                    listOf(FotaAction.Failed(FotaError.TransferRejected(status)))
                } else {
                    stage = FotaStage.REBOOTING
                    retryCount = 0
                    listOf(FotaAction.Progress(currentSnapshot()))
                }
            }
            Msg.FOTA_RESULT -> {
                val code = if (p.isNotEmpty()) p[0].u else 0
                reset()
                if (code == 0) {
                    listOf(FotaAction.Completed)
                } else {
                    listOf(FotaAction.Failed(FotaError.TransferRejected(code)))
                }
            }
            Msg.FOTA_EMERGENCY -> {
                val code = if (p.isNotEmpty()) p[0].u else 0xFF
                reset()
                listOf(FotaAction.Failed(FotaError.TransferRejected(code)))
            }
            else -> emptyList()
        }
    }

    @Synchronized
    fun onTimeout(): List<FotaAction> {
        val curStage = stage ?: return emptyList()
        if (curStage == FotaStage.REBOOTING) {
            // Earbuds often drop Bluetooth without a trailing frame right as they reboot.
            reset()
            return listOf(FotaAction.Completed)
        }
        if (retryCount < MAX_RETRIES && lastFrameId >= 0) {
            retryCount++
            return listOf(FotaAction.SendFrame(lastFrameId, lastFramePayload))
        }
        reset()
        return listOf(FotaAction.Failed(FotaError.Timeout))
    }

    @Synchronized
    fun onDisconnected(): List<FotaAction> {
        val curStage = stage ?: return emptyList()
        reset()
        return if (curStage == FotaStage.REBOOTING) {
            listOf(FotaAction.Completed)
        } else {
            listOf(FotaAction.Failed(FotaError.Disconnected))
        }
    }

    @Synchronized
    fun cancel(): List<FotaAction> {
        if (!canCancel) return emptyList()
        reset()
        return listOf(
            FotaAction.SendFrame(Msg.FOTA_EMERGENCY, byteArrayOf(0x01)),
            FotaAction.Failed(FotaError.Cancelled),
        )
    }

    private fun handleControl(pkg: FirmwareBinary, p: ByteArray): List<FotaAction> {
        if (p.isEmpty()) return emptyList()
        return when (p[0].u) {
            CONTROL_SEND_MTU -> {
                if (p.size >= 3) {
                    val requestedMtu = p[1].u or (p[2].u shl 8)
                    negotiatedMtu = requestedMtu.coerceIn(MIN_MTU, MAX_MTU)
                }
                retryCount = 0
                val ack = byteArrayOf(
                    CONTROL_SEND_MTU.toByte(),
                    (negotiatedMtu and 0xFF).toByte(),
                    ((negotiatedMtu shr 8) and 0xFF).toByte(),
                )
                rememberTx(Msg.FOTA_CONTROL, ack)
                listOf(FotaAction.SendFrame(Msg.FOTA_CONTROL, ack))
            }
            CONTROL_READY_TO_DOWNLOAD -> {
                if (p.size < 6) return emptyList()
                val segId = p[1].u
                val offset = ByteBuffer.wrap(p, 2, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val seg = pkg.segmentById(segId)
                if (seg == null) {
                    reset()
                    return listOf(FotaAction.Failed(FotaError.TransferRejected(0xFE)))
                }
                activeSegmentId = segId
                stage = FotaStage.STREAMING_DATA
                retryCount = 0

                val chunkSize = (negotiatedMtu - DATA_HEADER_SIZE).coerceAtLeast(64)
                val chunk = pkg.readChunk(segId, offset, chunkSize)
                if (chunk == null) {
                    // Segment finished; notify control complete or wait for next segment.
                    val done = byteArrayOf(CONTROL_COMPLETE.toByte())
                    rememberTx(Msg.FOTA_CONTROL, done)
                    return listOf(FotaAction.SendFrame(Msg.FOTA_CONTROL, done))
                }

                // Compute cumulative progress across completed segments + current offset.
                val priorSegmentsBytes = pkg.segments.takeWhile { it.id != segId }.sumOf { it.size.toLong() }
                bytesSent = (priorSegmentsBytes + offset + chunk.size).coerceAtMost(pkg.totalSegmentBytes)

                val dataPayload = ByteBuffer.allocate(DATA_HEADER_SIZE + chunk.size)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .put(segId.toByte())
                    .putInt(offset)
                    .put(chunk)
                    .array()
                rememberTx(Msg.FOTA_DOWNLOAD_DATA, dataPayload)
                listOf(
                    FotaAction.Progress(currentSnapshot()),
                    FotaAction.SendFrame(Msg.FOTA_DOWNLOAD_DATA, dataPayload),
                )
            }
            CONTROL_COMPLETE -> {
                stage = FotaStage.VERIFYING_COPY
                bytesSent = pkg.totalSegmentBytes
                retryCount = 0
                val commitPayload = byteArrayOf(UPDATE_COPY.toByte())
                rememberTx(Msg.FOTA_UPDATE, commitPayload)
                listOf(
                    FotaAction.Progress(currentSnapshot()),
                    FotaAction.SendFrame(Msg.FOTA_UPDATE, commitPayload),
                )
            }
            else -> emptyList()
        }
    }

    private fun currentSnapshot(): FotaProgressSnapshot {
        val pkg = binary
        val curStage = stage ?: FotaStage.OPENING_SESSION
        val total = pkg?.totalSegmentBytes?.coerceAtLeast(1L) ?: 1L
        val segIndex = pkg?.segments?.indexOfFirst { it.id == activeSegmentId }?.takeIf { it >= 0 } ?: 0
        return FotaProgressSnapshot(
            stage = curStage,
            progress = (bytesSent.toFloat() / total.toFloat()).coerceIn(0f, 1f),
            currentSegmentIndex = segIndex + 1,
            totalSegments = pkg?.segments?.size ?: 1,
            bytesTransferred = bytesSent,
            totalBytes = total,
            canCancel = curStage == FotaStage.OPENING_SESSION || curStage == FotaStage.STREAMING_DATA,
        )
    }

    private fun rememberTx(id: Int, payload: ByteArray) {
        lastFrameId = id
        lastFramePayload = payload
    }

    private fun reset() {
        binary = null
        stage = null
        activeSegmentId = -1
        bytesSent = 0L
        lastFrameId = -1
        lastFramePayload = ByteArray(0)
        retryCount = 0
    }

    companion object {
        const val CONTROL_SEND_MTU = 0x00
        const val CONTROL_READY_TO_DOWNLOAD = 0x01
        const val CONTROL_COMPLETE = 0x02
        const val UPDATE_COPY = 0x00

        const val DEFAULT_MTU = 512
        const val MIN_MTU = 128
        const val MAX_MTU = 650
        const val DATA_HEADER_SIZE = 5 // 1B segmentId + 4B LE offset
        const val MAX_RETRIES = 3
    }
}
