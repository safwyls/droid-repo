package io.droidremote

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.SharedPreferences
import io.droidremote.ble.FoundDroid
import io.droidremote.ble.Hardware
import io.droidremote.ble.Link
import io.droidremote.ble.LinkState
import io.droidremote.ble.Radio
import io.droidremote.protocol.CommandId
import io.droidremote.protocol.DroidAdvert
import io.droidremote.protocol.DroidNotification
import io.droidremote.roster.Roster
import io.droidremote.roster.RosterCodec
import io.droidremote.roster.SavedDroid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.robolectric.RuntimeEnvironment

/** A droid that answers at once and records every frame the app sends it. */
class FakeLink(private val scope: CoroutineScope) : Link {
    val stateFlow = MutableStateFlow(LinkState.DISCONNECTED)
    override val state = stateFlow
    override var gate: (ByteArray) -> Boolean = { true }
    override var logWrites = false
    override var chirpOnConnect = true
    override var onReady: (suspend () -> Unit)? = null

    val sent = mutableListOf<ByteArray>()
    val held = mutableListOf<ByteArray>()
    var connects = 0
    var device: BluetoothDevice? = null
    /** Set false to leave the link connecting, as when a droid is out of range. */
    var answers = true

    override fun connect(device: BluetoothDevice) {
        connects++
        this.device = device
        stateFlow.value = LinkState.CONNECTING
        if (answers) {
            stateFlow.value = LinkState.READY
            scope.launch { onReady?.invoke() }
        }
    }

    override fun disconnect() { stateFlow.value = LinkState.DISCONNECTED }

    override suspend fun send(frame: ByteArray, quiet: Boolean): Boolean {
        if (!gate(frame)) { held += frame; return false }
        if (stateFlow.value != LinkState.READY) return false
        sent += frame
        return true
    }

    fun has(frame: ByteArray) = sent.any { it.contentEquals(frame) }
    fun count(frame: ByteArray) = sent.count { it.contentEquals(frame) }

    /** Motor frames as (motor id, forward, speed). */
    fun motors() = sent.filter { it.size >= 6 && it[1].toInt() == 0 && (it[2].toInt() and 0xFF) == CommandId.MOTOR }
        .map { Triple(it[4].toInt() and 0x0F, (it[4].toInt() and 0x80) == 0, it[5].toInt() and 0xFF) }
}

class FakeRadio(private val context: Context) : Radio {
    var on = true
    override val bluetoothOn get() = on
    var onFound: ((FoundDroid) -> Unit)? = null
    var scanning = false
    var beaconOk = true
    var beaconOn = false
    val beacons = mutableListOf<ByteArray>()

    override fun startScan(onFound: (FoundDroid) -> Unit): Boolean {
        if (!on) return false
        this.onFound = onFound; scanning = true; return true
    }
    override fun stopScan() { scanning = false }
    override fun device(address: String): BluetoothDevice? = if (!on) null else bt(context, address)
    var beaconFlags = false
    override fun startBeacon(payload: ByteArray, flags: Boolean, onResult: (Boolean) -> Unit) {
        beacons += payload; beaconFlags = flags; beaconOn = beaconOk; onResult(beaconOk)
    }
    override fun stopBeacon() { beaconOn = false }

    fun find(address: String, personality: Int? = 1, rssi: Int = -50) =
        FoundDroid(bt(context, address), personality?.let { DroidAdvert(it, 1, false) }, rssi).also { onFound?.invoke(it) }

    companion object {
        fun bt(context: Context, address: String): BluetoothDevice =
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter.getRemoteDevice(address)
    }
}

class FakeHardware : Hardware {
    lateinit var link: FakeLink
    lateinit var radio: FakeRadio
    lateinit var notify: (DroidNotification) -> Unit
    override fun radio(context: Context, log: (String) -> Unit) = FakeRadio(context).also { radio = it }
    override fun link(context: Context, scope: CoroutineScope, log: (String) -> Unit, onNotification: (DroidNotification) -> Unit): Link =
        FakeLink(scope).also { link = it; notify = onNotification }
}

const val R5 = "C2:B1:05:2B:1F:91"
const val BB = "D4:00:11:22:33:44"

/** Base for tests that run the view model on Robolectric with virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class VmHarness {
    val dispatcher = StandardTestDispatcher()
    lateinit var hw: FakeHardware
    lateinit var vm: DroidViewModel
    val link get() = hw.link
    val radio get() = hw.radio

    @Before fun mainDispatcher() = Dispatchers.setMain(dispatcher)
    @After fun resetDispatcher() = Dispatchers.resetMain()

    val app get() = RuntimeEnvironment.getApplication()
    val prefs: SharedPreferences get() = app.getSharedPreferences("droidremote", Context.MODE_PRIVATE)

    fun twoDroids(parked: Boolean = false, moves: Map<Int, Boolean> = emptyMap()) = Roster(
        listOf(
            SavedDroid(R5, "R5-K7", 0x01, 1, lastConnectedAt = 2, parked = parked, scriptMoves = moves),
            SavedDroid(BB, "BB-3X", 0x02, 5, lastConnectedAt = 1),
        ),
        R5,
    )

    fun make(roster: Roster? = twoDroids(), seed: SharedPreferences.Editor.() -> Unit = {}): DroidViewModel {
        prefs.edit().apply { if (roster != null) putString("roster", RosterCodec.encode(roster)); seed() }.commit()
        hw = FakeHardware()
        vm = DroidViewModel(app, hw)
        settle()
        return vm
    }

    fun advance(ms: Long) { dispatcher.scheduler.advanceTimeBy(ms); dispatcher.scheduler.runCurrent() }
    fun settle() = dispatcher.scheduler.runCurrent()

    fun connected(): DroidViewModel { vm.connectActive(); advance(10); link.sent.clear(); return vm }
}
