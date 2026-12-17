package io.droidremote.ble

import android.bluetooth.BluetoothDevice
import android.content.Context
import io.droidremote.protocol.DroidNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** The connection to one droid, as the view model sees it. [DroidLink] is the Bluetooth one. */
interface Link {
    val state: StateFlow<LinkState>
    /** Every frame passes through this first; false holds it back. */
    var gate: (ByteArray) -> Boolean
    var logWrites: Boolean
    var chirpOnConnect: Boolean
    /** Called once the handshake has completed. */
    var onReady: (suspend () -> Unit)?
    fun connect(device: BluetoothDevice)
    fun disconnect()
    suspend fun send(frame: ByteArray, quiet: Boolean = false): Boolean
}

/** Scanning for droids and broadcasting beacons. [DroidRadio] is the Bluetooth one. */
interface Radio {
    val bluetoothOn: Boolean
    fun startScan(onFound: (FoundDroid) -> Unit): Boolean
    fun stopScan()
    fun device(address: String): BluetoothDevice?
    /** [flags] adds the standard flags field to the broadcast, which Android otherwise leaves out of a beacon. */
    fun startBeacon(payload: ByteArray, flags: Boolean = false, onResult: (Boolean) -> Unit)
    fun stopBeacon()
}

/** Makes the radio and link; tests swap in fakes here. */
interface Hardware {
    fun radio(context: Context, log: (String) -> Unit): Radio
    fun link(context: Context, scope: CoroutineScope, log: (String) -> Unit, onNotification: (DroidNotification) -> Unit): Link

    object Bluetooth : Hardware {
        override fun radio(context: Context, log: (String) -> Unit): Radio = DroidRadio(context, log)
        override fun link(context: Context, scope: CoroutineScope, log: (String) -> Unit, onNotification: (DroidNotification) -> Unit): Link =
            DroidLink(context, scope, log, onNotification)
    }
}
