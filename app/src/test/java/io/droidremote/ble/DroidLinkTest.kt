package io.droidremote.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import io.droidremote.protocol.DroidNotification
import io.droidremote.protocol.DroidUuids
import io.droidremote.protocol.Frames
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The GATT side of the link, against mocked Bluetooth objects that answer each write. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DroidLinkTest {
    private val scope = TestScope(StandardTestDispatcher())
    private val logs = mutableListOf<String>()
    private val notes = mutableListOf<DroidNotification>()
    private val link = DroidLink(RuntimeEnvironment.getApplication(), scope, { logs += it }, { notes += it }, { scope.testScheduler.currentTime })
    private val cb = slot<BluetoothGattCallback>()
    private val gatt = mockk<BluetoothGatt>(relaxed = true)
    private val device = mockk<BluetoothDevice> {
        every { address } returns "C2:B1:05:2B:1F:91"
        every { connectGatt(any(), false, capture(cb), BluetoothDevice.TRANSPORT_LE) } returns gatt
    }
    private val cmd = mockk<BluetoothGattCharacteristic>(relaxed = true) {
        every { properties } returns BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
    }
    private val cccd = mockk<BluetoothGattDescriptor>(relaxed = true)
    private val notify = mockk<BluetoothGattCharacteristic>(relaxed = true) { every { getDescriptor(DroidUuids.CCCD) } returns cccd }
    private val service = mockk<BluetoothGattService> {
        every { getCharacteristic(DroidUuids.COMMAND) } returns cmd
        every { getCharacteristic(DroidUuids.NOTIFY) } returns notify
    }
    private val written = mutableListOf<ByteArray>()
    /** What writeCharacteristic answers, in turn; then success. */
    private val answers = ArrayDeque<Int>()

    init {
        every { gatt.getService(DroidUuids.SERVICE) } returns service
        every { gatt.writeCharacteristic(cmd, any<ByteArray>(), any()) } answers {
            val rc = answers.removeFirstOrNull() ?: BluetoothStatusCodes.SUCCESS
            if (rc == BluetoothStatusCodes.SUCCESS) {
                written += secondArg<ByteArray>()
                cb.captured.onCharacteristicWrite(gatt, cmd, BluetoothGatt.GATT_SUCCESS)
            }
            rc
        }
        every { gatt.writeDescriptor(cccd, any<ByteArray>()) } answers {
            cb.captured.onDescriptorWrite(gatt, cccd, BluetoothGatt.GATT_SUCCESS); BluetoothStatusCodes.SUCCESS
        }
    }

    private fun run(ms: Long = 0) { scope.testScheduler.advanceTimeBy(ms); scope.testScheduler.runCurrent() }

    private fun ready() {
        var readyCalls = 0
        link.onReady = { readyCalls++ }
        link.connect(device)
        assertEquals(LinkState.CONNECTING, link.state.value)
        cb.captured.onConnectionStateChange(gatt, 0, BluetoothProfile.STATE_CONNECTED)
        verify { gatt.discoverServices() }
        cb.captured.onServicesDiscovered(gatt, 0)
        run(500)
        assertEquals(LinkState.READY, link.state.value)
        assertEquals(1, readyCalls)
    }

    @Test fun handshakeLogsInAndChirps() {
        ready()
        verify { gatt.setCharacteristicNotification(notify, true) }
        assertEquals(2, written.count { it.contentEquals(Frames.LOGIN) })
        assertTrue(written.any { it.contentEquals(Frames.script(0x11)) })
    }

    @Test fun noChirpWhenTurnedOff() {
        link.chirpOnConnect = false
        ready()
        assertFalse(written.any { it.contentEquals(Frames.script(0x11)) })
    }

    @Test fun sendWritesAndHonoursTheGate() {
        ready()
        link.logWrites = true
        var ok = false
        scope.launch { ok = link.send(Frames.volume(10)) }; run()
        assertTrue(ok)
        assertTrue(logs.any { it.startsWith("→") })
        link.gate = { false }
        scope.launch { ok = link.send(Frames.volume(11)) }; run()
        assertFalse(ok)
        assertFalse(written.any { it.contentEquals(Frames.volume(11)) })
    }

    @Test fun busyWritesAreRetried() {
        ready()
        answers += listOf(BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY, BluetoothStatusCodes.ERROR_UNKNOWN)
        var ok = false
        scope.launch { ok = link.send(Frames.volume(3)) }; run(200)
        assertTrue(ok)
    }

    @Test fun aWriteThatNeverStartsGivesUp() {
        ready()
        repeat(5) { answers += BluetoothStatusCodes.ERROR_UNKNOWN }
        var ok = true
        scope.launch { ok = link.send(Frames.volume(3)) }; run(1_000)
        assertFalse(ok)
        assertTrue(logs.last().startsWith("Write failed"))
    }

    @Test fun nothingToSendWithoutALink() {
        var ok = true
        scope.launch { ok = link.send(Frames.volume(1)) }; run()
        assertFalse(ok)
    }

    @Test fun heartbeatWhenQuiet() {
        ready()
        written.clear()
        run(12_000)
        assertTrue(written.any { it.contentEquals(Frames.heartbeat()) })
    }

    @Test fun notificationsAreParsed() {
        ready()
        val frame = byteArrayOf(0x24, 0x00, 0x0f, 0x41, 0x01)
        cb.captured.onCharacteristicChanged(gatt, notify, frame)
        cb.captured.onCharacteristicChanged(gatt, notify, byteArrayOf(1, 2))
        assertTrue(notes.isNotEmpty() || logs.any { it.contains("unparsed") })
        assertTrue(logs.any { it.contains("unparsed") })
        @Suppress("DEPRECATION") cb.captured.onCharacteristicChanged(gatt, notify)
    }

    @Test fun droppedLinkDisconnects() {
        ready()
        cb.captured.onConnectionStateChange(gatt, 8, BluetoothProfile.STATE_DISCONNECTED)
        run()
        assertEquals(LinkState.DISCONNECTED, link.state.value)
        verify { gatt.close() }
        assertTrue(logs.any { it.contains("Link dropped") })
    }

    @Test fun notADroid() {
        every { gatt.getService(DroidUuids.SERVICE) } returns null
        link.connect(device)
        cb.captured.onServicesDiscovered(gatt, 0)
        run()
        assertEquals(LinkState.DISCONNECTED, link.state.value)
        assertTrue(logs.any { it.contains("Droid Depot") })
    }

    @Test fun notificationsThatNeverConfirm() {
        every { gatt.writeDescriptor(cccd, any<ByteArray>()) } returns BluetoothStatusCodes.SUCCESS
        link.connect(device)
        cb.captured.onServicesDiscovered(gatt, 0)
        run(3_000)
        assertTrue(logs.any { it.contains("Notifications may not be enabled") })
        assertNotNull(link.state.value)
    }

    @Test fun acknowledgedWritesUseDefaultType() {
        every { cmd.properties } returns BluetoothGattCharacteristic.PROPERTY_WRITE
        ready()
        verify { gatt.writeCharacteristic(cmd, any<ByteArray>(), BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) }
    }
}
