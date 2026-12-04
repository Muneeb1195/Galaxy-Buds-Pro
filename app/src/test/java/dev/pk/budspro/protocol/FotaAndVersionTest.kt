package dev.pk.budspro.protocol

import dev.pk.budspro.FirmwareUpdateStatus
import dev.pk.budspro.FotaRepository
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

class FotaAndVersionTest {
    @Test
    fun parsesSamsungVersionXmlTripletAndAttributes() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <versioninfo>
              <firmware>
                <model>SM-R190</model>
                <version>
                  <latest o="10">R190XXU0AXB1/R190XXU0AXB1/R190XXU0AXB1</latest>
                </version>
              </firmware>
            </versioninfo>
        """.trimIndent()
        assertEquals("R190XXU0AXB1", FotaRepository.parseSamsungVersionXml(xml))
        assertNull(FotaRepository.parseSamsungVersionXml("<versioninfo><latest>R510XXU0AXA1</latest></versioninfo>"))
    }

    @Test
    fun parsesLatestSmR190BuildFromGitHubTreeJson() {
        val treeJson = """
            {
              "sha": "abc123",
              "tree": [
                {"path": "SM-R510/R510XXU0AXA1.bin", "type": "blob", "sha": "sha510"},
                {"path": "blobs/SM-R190/R190XXU0AUK1.bin", "type": "blob", "sha": "shaold"},
                {"path": "SM-R190/R190XXU0AVF1.bin", "type": "blob", "sha": "shamid"},
                {"path": "SM-R190/R190XXU0AXB1.bin", "type": "blob", "sha": "shanew"},
                {"path": "SM-R190", "type": "tree", "sha": "shadir"}
              ]
            }
        """.trimIndent()

        val entries = FotaRepository.parseArchiveEntriesFromTreeJson(treeJson)
        assertEquals(3, entries.size)
        val latest = entries.maxWithOrNull { a, b -> SwVersionDecoder.compareAscending(a.version, b.version) }
        assertNotNull(latest)
        assertEquals("R190XXU0AXB1", latest!!.version)
        assertEquals("SM-R190/R190XXU0AXB1.bin", latest.repoPath)
        assertEquals("shanew", latest.blobSha)
        assertTrue(FotaRepository.rawDownloadUrl(latest).endsWith("/HEAD/SM-R190/R190XXU0AXB1.bin"))
        assertTrue(FotaRepository.blobApiDownloadUrl(latest).endsWith("/git/blobs/shanew"))
    }

    @Test
    fun decodesSwVersionFromFotaInfoAscii() {
        val payload = "\u0000R190XXU0AVF1\u0000".toByteArray(Charsets.US_ASCII)
        assertEquals("R190XXU0AVF1", SwVersionDecoder.decodeFromFotaInfo(payload))
    }

    @Test
    fun decodesSwVersionFromDebugAllDataTriplet() {
        // swVar = 0x01 ('U'), yearIdx = 7 ('V' = 2022), month = 6 ('F'), rev = 1 ('1')
        val payload = byteArrayOf(0x00, 0x01, ((7 shl 4) or 6).toByte(), 0x01, 0x00)
        assertEquals("R190XXU0AVF1", SwVersionDecoder.decodeFromDebugAllData(payload))
    }

    @Test
    fun comparesFirmwareVersionsAccurately() {
        assertTrue(SwVersionDecoder.isNewer("R190XXU0AVF1", "R190XXU0AXB1"))
        assertTrue(SwVersionDecoder.isNewer("R190XXU0AVF1", "R190XXU1AUK1"))
        assertFalse(SwVersionDecoder.isNewer("R190XXU0AXB1", "R190XXU0AVF1"))
        assertFalse(SwVersionDecoder.isNewer("R190XXU0AXB1", "R190XXU0AXB1"))

        assertEquals(
            "R190XXU0AXB1",
            SwVersionDecoder.normalizeVersion(" r190xxu0axb1/R190XXU0AXB1/R190XXU0AXB1 "),
        )
        assertNull(SwVersionDecoder.normalizeVersion("R510XXU0AXA1"))

        assertEquals(
            FirmwareVersionRelation.NEWER,
            SwVersionDecoder.compareRelation("R190XXU0AVF1", "R190XXU0AXB1"),
        )
        assertEquals(
            FirmwareVersionRelation.SAME,
            SwVersionDecoder.compareRelation("r190xxu0axb1", "R190XXU0AXB1"),
        )
        assertEquals(
            FirmwareVersionRelation.OLDER,
            SwVersionDecoder.compareRelation("R190XXU0AXB1", "R190XXU0AVF1"),
        )
        assertEquals(
            FirmwareVersionRelation.UNKNOWN,
            SwVersionDecoder.compareRelation(null, "R190XXU0AXB1"),
        )
    }

    @Test
    fun evaluatesTriStateUpdateStatusWithoutFalsePositives() {
        assertEquals(
            "R190XXU0AVF1" to FirmwareUpdateStatus.UPDATE_AVAILABLE,
            FotaRepository.evaluateUpdateStatus("R190XXU0AVF1", "R190XXU0AXB1"),
        )
        assertEquals(
            "R190XXU0AXB1" to FirmwareUpdateStatus.UP_TO_DATE,
            FotaRepository.evaluateUpdateStatus("R190XXU0AXB1", "R190XXU0AXB1"),
        )
        assertEquals(
            "R190XXU0AXB2" to FirmwareUpdateStatus.UP_TO_DATE,
            FotaRepository.evaluateUpdateStatus("R190XXU0AXB2", "R190XXU0AXB1"),
        )
        assertEquals(
            null to FirmwareUpdateStatus.CURRENT_VERSION_UNKNOWN,
            FotaRepository.evaluateUpdateStatus(null, "R190XXU0AXB1"),
        )
        assertEquals(
            null to FirmwareUpdateStatus.CURRENT_VERSION_UNKNOWN,
            FotaRepository.evaluateUpdateStatus("   ", "R190XXU0AXB1"),
        )
    }

    @Test
    fun parsesAndValidatesAuthenticStyleFirmwareBinary() {
        val seg0 = ByteArray(256) { (it and 0xFF).toByte() }
        val seg1 = "R190XXU0AXB1_SEGMENT_PAYLOAD".toByteArray(Charsets.US_ASCII)
        val raw = buildTestBinary(listOf(0 to seg0, 1 to seg1))

        val parsed = FirmwareBinary.parseAndValidate(raw, filenameHint = "R190XXU0AXB1.bin")
        assertTrue(parsed is FirmwareParseResult.Valid)
        val bin = (parsed as FirmwareParseResult.Valid).binary
        assertEquals(2, bin.segments.size)
        assertEquals("R190XXU0AXB1", bin.detectedVersion)
        assertEquals((seg0.size + seg1.size).toLong(), bin.totalSegmentBytes)
        assertArrayEquals(seg0.copyOfRange(0, 64), bin.readChunk(0, 0, 64))
    }

    @Test
    fun rejectsCorruptedCrcAndWrongModelBinaries() {
        val seg0 = ByteArray(128) { 0x5A }
        val raw = buildTestBinary(listOf(0 to seg0))

        // Corrupt a payload byte
        val corrupted = raw.copyOf()
        corrupted[corrupted.lastIndex] = (corrupted[corrupted.lastIndex].toInt() xor 0xFF).toByte()
        assertEquals(FirmwareParseResult.ChecksumMismatch, FirmwareBinary.parseAndValidate(corrupted))

        // Wrong model filename hint
        assertEquals(FirmwareParseResult.WrongModel, FirmwareBinary.parseAndValidate(raw, "R510XXU0AXA1.bin"))
    }

    @Test
    fun fotaEngineCompletesFullTransferHandshakeAndReboot() {
        val seg0 = ByteArray(300) { (it % 251).toByte() }
        val raw = buildTestBinary(listOf(0 to seg0))
        val bin = (FirmwareBinary.parseAndValidate(raw, "R190XXU0AXB1.bin") as FirmwareParseResult.Valid).binary
        val engine = FotaTransferEngine()

        val startActions = engine.start(bin)
        assertTrue(startActions.any { it is FotaAction.SendFrame && it.id == Msg.FOTA_OPEN })
        assertTrue(engine.canCancel)

        // Earbuds accept FOTA_OPEN
        engine.onFrame(Frame(Msg.FOTA_OPEN, byteArrayOf(0x00)))

        // Earbuds negotiate MTU = 205 (200 data bytes + 5B header)
        val mtuReply = engine.onFrame(
            Frame(Msg.FOTA_CONTROL, byteArrayOf(FotaTransferEngine.CONTROL_SEND_MTU.toByte(), 205.toByte(), 0)),
        )
        assertTrue(mtuReply.any { it is FotaAction.SendFrame && it.id == Msg.FOTA_CONTROL })

        // Earbuds request offset 0
        val req0 = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
            .put(FotaTransferEngine.CONTROL_READY_TO_DOWNLOAD.toByte())
            .put(0)
            .putInt(0)
            .array()
        val chunk0 = engine.onFrame(Frame(Msg.FOTA_CONTROL, req0))
        val frame0 = chunk0.filterIsInstance<FotaAction.SendFrame>().firstOrNull()
        assertNotNull(frame0)
        assertEquals(Msg.FOTA_DOWNLOAD_DATA, frame0!!.id)
        assertEquals(205, frame0.payload.size) // 5B header + 200B data

        // Earbuds request offset 200
        val req1 = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
            .put(FotaTransferEngine.CONTROL_READY_TO_DOWNLOAD.toByte())
            .put(0)
            .putInt(200)
            .array()
        val chunk1 = engine.onFrame(Frame(Msg.FOTA_CONTROL, req1))
        val frame1 = chunk1.filterIsInstance<FotaAction.SendFrame>().first()
        assertEquals(105, frame1.payload.size) // 5B header + remaining 100B

        // Earbuds signal CONTROL_COMPLETE -> engine sends FOTA_UPDATE and disables cancel
        val completeActions = engine.onFrame(Frame(Msg.FOTA_CONTROL, byteArrayOf(FotaTransferEngine.CONTROL_COMPLETE.toByte())))
        assertTrue(completeActions.any { it is FotaAction.SendFrame && it.id == Msg.FOTA_UPDATE })
        assertFalse(engine.canCancel)

        // Earbuds confirm update -> REBOOTING -> disconnect completes cleanly
        engine.onFrame(Frame(Msg.FOTA_UPDATE, byteArrayOf(0x00)))
        val done = engine.onDisconnected()
        assertEquals(listOf(FotaAction.Completed), done)
        assertFalse(engine.isActive)
    }

    @Test
    fun fotaEngineRetriesOnTimeoutAndCancelsSafelyBeforeCommit() {
        val raw = buildTestBinary(listOf(0 to ByteArray(64) { 1 }))
        val bin = (FirmwareBinary.parseAndValidate(raw) as FirmwareParseResult.Valid).binary
        val engine = FotaTransferEngine()
        engine.start(bin)

        // Retries up to MAX_RETRIES before failing with Timeout
        repeat(FotaTransferEngine.MAX_RETRIES) {
            val retry = engine.onTimeout()
            assertTrue(retry.any { it is FotaAction.SendFrame })
        }
        val timedOut = engine.onTimeout()
        assertEquals(listOf(FotaAction.Failed(FotaError.Timeout)), timedOut)

        // Fresh session cancel sends FOTA_EMERGENCY and marks Cancelled
        engine.start(bin)
        val cancelActions = engine.cancel()
        assertTrue(cancelActions.any { it is FotaAction.SendFrame && it.id == Msg.FOTA_EMERGENCY })
        assertTrue(cancelActions.any { it is FotaAction.Failed && it.error == FotaError.Cancelled })
    }

    private fun buildTestBinary(segments: List<Pair<Int, ByteArray>>): ByteArray {
        val headerSize = 12 + segments.size * 16
        val totalPayload = segments.sumOf { it.second.size }
        val totalSize = headerSize + totalPayload
        val bb = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(FirmwareBinary.MAGIC)
        bb.putInt(totalSize)
        bb.putInt(segments.size)

        var cursor = headerSize
        val crc = CRC32()
        segments.forEach { (id, data) ->
            crc.reset()
            crc.update(data)
            bb.putInt(id)
            bb.putInt(crc.value.toInt())
            bb.putInt(cursor)
            bb.putInt(data.size)
            cursor += data.size
        }
        segments.forEach { (_, data) -> bb.put(data) }
        return bb.array()
    }
}
