package io.droidremote.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import io.droidremote.protocol.DroidNotification
import io.droidremote.protocol.DroidUuids
import io.droidremote.protocol.Frames
import io.droidremote.protocol.toHex
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

enum class LinkState { DISCONNECTED, CONNECTING, HANDSHAKING, READY }

/**
 * One GATT connection to a droid. All writes go through [send], which serializes them and waits for
 * the stack to accept each one, so the drive loop paces itself to what the link can carry.
 */
@SuppressLint("MissingPermission")
class DroidLink(
    private val context: Context,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
    private val onNotification: (DroidNotification) -> Unit,
) {
    private val _state = MutableStateFlow(LinkState.DISCONNECTED)
    val state: StateFlow<LinkState> = _state

    private var gatt: BluetoothGatt? = null
    private var cmdChar: BluetoothGattCharacteristic? = null
    private val writeMutex = Mutex()
    private var pendingWrite: CompletableDeferred<Boolean>? = null
    private var pendingDescriptor: CompletableDeferred<Boolean>? = null
    private var heartbeatJob: Job? = null
    @Volatile private var lastWriteAt = 0L
    var logWrites = false

    /** Called once the handshake has completed. */
    var onReady: (suspend () -> Unit)? = null
    var chirpOnConnect = true

    fun connect(device: BluetoothDevice) {
        disconnect()
        _state.value = LinkState.CONNECTING
        log("Connecting to ${device.address}...")
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        heartbeatJob?.cancel()
        gatt?.let {
            it.disconnect()
            it.close()
        }
        gatt = null
        cmdChar = null
        pendingWrite?.complete(false)
        pendingDescriptor?.complete(false)
        if (_state.value != LinkState.DISCONNECTED) log("Disconnected")
        _state.value = LinkState.DISCONNECTED
    }

    /** Every frame passes through this first; false holds it back (the view model uses it for parking). */
    @Volatile var gate: (ByteArray) -> Boolean = { true }

    suspend fun send(frame: ByteArray, quiet: Boolean = false): Boolean = writeMutex.withLock {
        if (!gate(frame)) return false
        val g = gatt ?: return false
        val c = cmdChar ?: return false
        val writeType = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

        repeat(5) { attempt ->
            val done = CompletableDeferred<Boolean>()
            pendingWrite = done
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val rc = g.writeCharacteristic(c, frame, writeType)
                if (rc == BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY) {
                    delay(15L * (attempt + 1)); return@repeat
                }
                rc == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { c.writeType = writeType; c.value = frame; g.writeCharacteristic(c) }
            }
            if (!started) { delay(15L * (attempt + 1)); return@repeat }
            val ok = withTimeoutOrNull(1000) { done.await() } ?: false
            lastWriteAt = System.currentTimeMillis()
            if (logWrites && !quiet) log("→ ${frame.toHex(" ")}")
            return ok
        }
        log("Write failed: ${frame.toHex(" ")}")
        false
    }

    private suspend fun handshake() {
        _state.value = LinkState.HANDSHAKING
        repeat(2) { send(Frames.LOGIN, quiet = true); delay(100) }
        if (chirpOnConnect) send(Frames.script(0x11))
        _state.value = LinkState.READY
        log("Droid ready")
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(2_000)
                if (System.currentTimeMillis() - lastWriteAt > 8_000) send(Frames.heartbeat(), quiet = true)
            }
        }
        onReady?.invoke()
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("Connected (status $status), discovering services")
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("Link dropped (status $status)")
                scope.launch { disconnect() }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val service = g.getService(DroidUuids.SERVICE)
            if (service == null) {
                log("Droid service not found. Is this a Droid Depot droid?")
                scope.launch { disconnect() }
                return
            }
            cmdChar = service.getCharacteristic(DroidUuids.COMMAND)
            val notifyChar = service.getCharacteristic(DroidUuids.NOTIFY)
            scope.launch {
                if (notifyChar != null) enableNotify(g, notifyChar)
                handshake()
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            pendingDescriptor?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handleNotify(value)
        }

        @Deprecated("Pre-33 callback")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) handleNotify(c.value ?: return)
        }
    }

    private fun handleNotify(value: ByteArray) {
        val n = DroidNotification.parse(value)
        if (n != null) onNotification(n) else log("← ${value.toHex(" ")} (unparsed)")
    }

    private suspend fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(DroidUuids.CCCD) ?: return
        val done = CompletableDeferred<Boolean>()
        pendingDescriptor = done
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(d, value)
        } else {
            @Suppress("DEPRECATION")
            run { d.value = value; g.writeDescriptor(d) }
        }
        if (withTimeoutOrNull(2000) { done.await() } != true) log("Notifications may not be enabled")
    }
}
