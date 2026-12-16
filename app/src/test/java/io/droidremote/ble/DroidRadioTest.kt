package io.droidremote.ble

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanRecord
import android.bluetooth.le.ScanResult
import android.content.Context
import io.droidremote.protocol.Beacons
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DroidRadioTest {
    private val logs = mutableListOf<String>()
    private val scanCb = slot<ScanCallback>()
    private val advCb = slot<AdvertiseCallback>()
    private val scanner = mockk<BluetoothLeScanner>(relaxed = true) {
        every { startScan(any(), any(), capture(scanCb)) } returns Unit
    }
    private val advertiser = mockk<BluetoothLeAdvertiser>(relaxed = true) {
        every { startAdvertising(any(), any(), capture(advCb)) } returns Unit
    }
    private val adapter = mockk<BluetoothAdapter>(relaxed = true) {
        every { isEnabled } returns true
        every { bluetoothLeScanner } returns scanner
        every { bluetoothLeAdvertiser } returns advertiser
    }

    private fun radio(adapter: BluetoothAdapter? = this.adapter): DroidRadio {
        val manager = mockk<BluetoothManager> { every { this@mockk.adapter } returns adapter }
        val context = mockk<Context> { every { getSystemService(Context.BLUETOOTH_SERVICE) } returns manager }
        return DroidRadio(context, { logs += it })
    }

    private fun result(data: ByteArray?, name: String? = "DROID", address: String = "C2:B1:05:2B:1F:91"): ScanResult {
        val dev = mockk<BluetoothDevice> { every { this@mockk.address } returns address; every { this@mockk.name } returns name }
        val record = mockk<ScanRecord> {
            every { getManufacturerSpecificData(any()) } returns data
            every { deviceName } returns name
        }
        return mockk { every { scanRecord } returns record; every { device } returns dev; every { rssi } returns -50 }
    }

    @Test fun findsDroids() {
        val r = radio()
        assertTrue(r.bluetoothOn)
        val found = mutableListOf<FoundDroid>()
        assertTrue(r.startScan { found += it })
        val advert = byteArrayOf(0x03, 0x04, 0x44, 0x81.toByte(), 0x82.toByte(), 0x01)
        scanCb.captured.onScanResult(0, result(advert))
        scanCb.captured.onScanResult(0, result(byteArrayOf(0x09), name = "Speaker"))
        scanCb.captured.onScanResult(0, mockk { every { scanRecord } returns null })
        scanCb.captured.onScanFailed(2)
        assertEquals(1, found.size)
        assertTrue(logs.any { it.contains("2") })
        r.stopScan(); r.stopScan()
        verify(exactly = 1) { scanner.stopScan(any<ScanCallback>()) }
    }

    @Test fun bluetoothOff() {
        val r = radio(null)
        assertFalse(r.bluetoothOn)
        assertFalse(r.startScan { })
        var ok: Boolean? = null
        r.startBeacon(Beacons.location(1)) { ok = it }
        assertEquals(false, ok)
        assertNull(r.device("C2:B1:05:2B:1F:91"))
    }

    @Test fun beacons() {
        val r = radio()
        var ok: Boolean? = null
        r.startBeacon(Beacons.location(2)) { ok = it }
        advCb.captured.onStartSuccess(mockk<AdvertiseSettings>())
        assertEquals(true, ok)
        r.startBeacon(Beacons.droid(1, 1)) { ok = it }
        advCb.captured.onStartFailure(AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS)
        assertEquals(false, ok)
        r.stopBeacon(); r.stopBeacon()
    }

    @Test fun lookUpADevice() {
        val dev = mockk<BluetoothDevice>()
        every { adapter.getRemoteLeDevice("C2:B1:05:2B:1F:91", BluetoothDevice.ADDRESS_TYPE_RANDOM) } returns dev
        assertEquals(dev, radio().device("C2:B1:05:2B:1F:91"))
        every { adapter.getRemoteLeDevice("bad", any()) } throws IllegalArgumentException()
        assertNull(radio().device("bad"))
    }

    @Test fun realHardwareFactory() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        assertTrue(Hardware.Bluetooth.radio(app) {} is DroidRadio)
        assertTrue(Hardware.Bluetooth.link(app, kotlinx.coroutines.MainScope(), {}, {}) is DroidLink)
    }
}
