package dev.pk.budspro.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SamsungBlePacketParserTest {
    @Test
    fun parsesBudsProColorAndClassicMacFromSamsung0x0075Beacon() {
        // Synthetic Samsung 0x0075 Nearby Device Scanning payload with Buds Pro Silver (0x0143)
        // and embedded Classic Bluetooth MAC AA:BB:CC:DD:EE:FF at offset 15..20.
        val mfg = byteArrayOf(
            0x42, 0x09, 0x81.toByte(), 0x02, 0x14, 0x15, 0x03, 0x21,
            0x01, 0x43, // Galaxy Buds Pro Phantom Silver
            0x00, 0x00, 0x00, 0x00, 0x00,
            0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte(),
        )
        val parsed = SamsungBlePacketParser.parse(
            manufacturerData = mfg,
            bleAddress = "11:22:33:44:55:66",
            deviceName = "Galaxy Buds Pro",
            rssi = -48,
        )
        assertNotNull(parsed)
        assertEquals(BudsProColor.PHANTOM_SILVER, parsed!!.color)
        assertEquals("AA:BB:CC:DD:EE:FF", parsed.address)
        assertTrue(parsed.isVeryClose)
        assertTrue(parsed.pairingMode)
    }

    @Test
    fun ignoresDistantAndNonBudsProAdvertisements() {
        val mfg = byteArrayOf(0x42, 0x09, 0x81.toByte(), 0x02, 0x01, 0x42, 0x00)
        // Too far away (-82 dBm < -65 dBm threshold)
        assertNull(
            SamsungBlePacketParser.parse(
                manufacturerData = mfg,
                bleAddress = "11:22:33:44:55:66",
                deviceName = null,
                rssi = -82,
            ),
        )
        // Unrelated Samsung device ID (0x0299)
        val otherSamsung = byteArrayOf(0x42, 0x09, 0x81.toByte(), 0x02, 0x02, 0x99.toByte(), 0x00)
        assertNull(
            SamsungBlePacketParser.parse(
                manufacturerData = otherSamsung,
                bleAddress = "11:22:33:44:55:66",
                deviceName = "Galaxy Watch",
                rssi = -45,
            ),
        )
    }
}
