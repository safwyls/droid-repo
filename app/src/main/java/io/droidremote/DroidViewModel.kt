package io.droidremote

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.droidremote.ble.DroidLink
import io.droidremote.ble.DroidRadio
import io.droidremote.ble.FoundDroid
import io.droidremote.ble.LinkState
import io.droidremote.protocol.Beacons
import io.droidremote.protocol.CommandId
import io.droidremote.protocol.Direction
import io.droidremote.protocol.DroidNotification
import io.droidremote.protocol.Frames
import io.droidremote.protocol.Motor
import io.droidremote.protocol.PRESET_ROUTINES
import io.droidremote.protocol.RoutineParser
import io.droidremote.protocol.SpeedCurve
import io.droidremote.protocol.Step
import io.droidremote.protocol.hexToBytesOrNull
import io.droidremote.protocol.toHex
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

enum class MixMode { ARCADE, TANK }

data class Settings(
    val maxPower: Float = 0.8f,
    val domePower: Float = 0.8f,
    /** Lowest speed (0-255) that actually turns the wheels / dome. Set by calibration. */
    val driveStart: Int = 120,
    val domeStart: Int = 110,
    val driveRampMs: Int = 150,
    val domeRampMs: Int = 150,
    /** Fraction of stick travel ignored around centre. */
    val deadzone: Float = 0.08f,
    /** Stick response: 0 linear, 1 squared. */
    val expo: Float = 0.4f,
    val mix: MixMode = MixMode.ARCADE,
    val chirpOnConnect: Boolean = true,
    val logWrites: Boolean = false,
    val domeViaMotor2: Boolean = false,
    val swapWheels: Boolean = false,
    val invertDome: Boolean = false,
)

class DroidViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("droidremote", Context.MODE_PRIVATE)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log

    fun log(msg: String) {
        val line = "${timeFmt.format(Date())}  $msg"
        _log.update { (it + line).takeLast(400) }
    }

    val radio = DroidRadio(app, ::log)
    val link = DroidLink(app, viewModelScope, ::log, ::onNotification)
    val linkState: StateFlow<LinkState> = link.state

    private val _found = MutableStateFlow<List<FoundDroid>>(emptyList())
    val found: StateFlow<List<FoundDroid>> = _found
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<Settings> = _settings

    private val _volume = MutableStateFlow(prefs.getInt("volume", 24))
    val volume: StateFlow<Int> = _volume

    private val _connectedName = MutableStateFlow<String?>(null)
    val connectedName: StateFlow<String?> = _connectedName

    val lastAddress: String? get() = prefs.getString("last_address", null)

    // ---- drive targets, -1..1 ----
    @Volatile private var manualLeft = 0f
    @Volatile private var manualRight = 0f
    @Volatile private var manualDome = 0f
    @Volatile private var routineLeft = 0
    @Volatile private var routineRight = 0
    @Volatile private var routineDome = 0
    private val sent = IntArray(3)          // last sent signed speed per motor (left, right, head)
    private val lastDir = IntArray(3)       // last non-zero sign per motor

    private val _routineRunning = MutableStateFlow<String?>(null)
    val routineRunning: StateFlow<String?> = _routineRunning
    private var routineJob: Job? = null

    private val _routineText = MutableStateFlow(prefs.getString("routine_text", null) ?: PRESET_ROUTINES.values.first())
    val routineText: StateFlow<String> = _routineText

    private val _beaconActive = MutableStateFlow<String?>(null)
    val beaconActive: StateFlow<String?> = _beaconActive

    private val _ledsOn = MutableStateFlow(0)
    val ledsOn: StateFlow<Int> = _ledsOn

    init {
        applyLinkSettings(_settings.value)
        link.onReady = {
            link.send(Frames.volume(_volume.value))
            sent.fill(0); lastDir.fill(0)
        }
        viewModelScope.launch { driveLoop() }
    }

    // ---------------- connection ----------------

    fun startScan() {
        _found.value = emptyList()
        val ok = radio.startScan { d ->
            _found.update { list ->
                (list.filterNot { it.address == d.address } + d).sortedByDescending { it.rssi }
            }
        }
        _scanning.value = ok
        if (ok) viewModelScope.launch { delay(12_000); stopScan() }
    }

    fun stopScan() {
        radio.stopScan()
        _scanning.value = false
    }

    fun connect(d: FoundDroid) {
        stopScan()
        prefs.edit { putString("last_address", d.address) }
        _connectedName.value = d.advert?.let { "${it.personalityName} · ${it.affiliationName}" } ?: d.address
        link.connect(d.device)
    }

    fun reconnectLast() {
        val addr = lastAddress ?: return
        val dev = radio.device(addr) ?: return
        _connectedName.value = addr
        link.connect(dev)
    }

    fun disconnect() {
        viewModelScope.launch {
            stopAllNow()
            link.disconnect()
        }
    }

    private fun onNotification(n: DroidNotification) {
        if (n.commandId == CommandId.R_HEAD_EVENT) log("Dome: ${n.headEventName()}") else log("← $n")
    }

    // ---------------- settings ----------------

    fun updateSettings(f: (Settings) -> Settings) {
        val s = f(_settings.value)
        _settings.value = s
        applyLinkSettings(s)
        prefs.edit {
            putFloat("max_power", s.maxPower); putFloat("dome_power", s.domePower)
            putInt("drive_start", s.driveStart); putInt("dome_start", s.domeStart)
            putInt("ramp", s.driveRampMs); putInt("dome_ramp", s.domeRampMs)
            putFloat("deadzone", s.deadzone); putFloat("expo", s.expo); putString("mix", s.mix.name)
            putBoolean("chirp", s.chirpOnConnect); putBoolean("log_writes", s.logWrites)
            putBoolean("dome_motor2", s.domeViaMotor2); putBoolean("swap_wheels", s.swapWheels)
            putBoolean("invert_dome", s.invertDome)
        }
    }

    private fun applyLinkSettings(s: Settings) {
        link.chirpOnConnect = s.chirpOnConnect
        link.logWrites = s.logWrites
    }

    private fun loadSettings() = Settings(
        maxPower = prefs.getFloat("max_power", 0.8f),
        domePower = prefs.getFloat("dome_power", 0.8f),
        driveStart = prefs.getInt("drive_start", 120),
        domeStart = prefs.getInt("dome_start", 110),
        driveRampMs = prefs.getInt("ramp", 150),
        domeRampMs = prefs.getInt("dome_ramp", prefs.getInt("ramp", 150)),
        deadzone = prefs.getFloat("deadzone", 0.08f),
        expo = prefs.getFloat("expo", 0.4f),
        mix = runCatching { MixMode.valueOf(prefs.getString("mix", "ARCADE")!!) }.getOrDefault(MixMode.ARCADE),
        chirpOnConnect = prefs.getBoolean("chirp", true),
        logWrites = prefs.getBoolean("log_writes", false),
        domeViaMotor2 = prefs.getBoolean("dome_motor2", false),
        swapWheels = prefs.getBoolean("swap_wheels", false),
        invertDome = prefs.getBoolean("invert_dome", false),
    )

    // ---------------- driving ----------------

    /** Arcade input: x = turn (right +), y = throttle (forward +), both -1..1. */
    fun setArcade(x: Float, y: Float) {
        val l = (y + x).coerceIn(-1f, 1f)
        val r = (y - x).coerceIn(-1f, 1f)
        manualLeft = l; manualRight = r
    }

    /** Tank input; null leaves that side unchanged (each touch stick drives one wheel). */
    fun setTank(left: Float?, right: Float?) {
        if (left != null) manualLeft = left.coerceIn(-1f, 1f)
        if (right != null) manualRight = right.coerceIn(-1f, 1f)
    }

    fun setDome(x: Float) { manualDome = x.coerceIn(-1f, 1f) }

    // ---- start-power calibration: ramp up slowly while the user holds a button ----
    enum class CalTarget { DRIVE, DOME }
    private val _calibration = MutableStateFlow<Pair<CalTarget, Int>?>(null)
    val calibration: StateFlow<Pair<CalTarget, Int>?> = _calibration
    private var calJob: Job? = null

    fun startCalibration(target: CalTarget) {
        if (link.state.value != LinkState.READY) { log("Connect to a droid first"); return }
        routineJob?.cancel(); _routineRunning.value = null
        calJob?.cancel()
        calJob = viewModelScope.launch {
            var v = 40
            while (isActive && v <= 255) {
                _calibration.value = target to v
                delay(90)
                v += 3
            }
        }
    }

    /** Called when the hold button is released: the speed just before release becomes the start power. */
    fun finishCalibration() {
        calJob?.cancel()
        val cal = _calibration.value ?: return
        _calibration.value = null
        // Back off a little for reaction time (~3 steps), never below 40.
        val start = (cal.second - 9).coerceIn(40, 255)
        when (cal.first) {
            CalTarget.DRIVE -> updateSettings { it.copy(driveStart = start) }
            CalTarget.DOME -> updateSettings { it.copy(domeStart = start) }
        }
        log("${cal.first.name.lowercase()} start power set to $start")
    }

    fun cancelCalibration() {
        calJob?.cancel()
        _calibration.value = null
    }

    private suspend fun driveLoop() {
        while (viewModelScope.isActive) {
            delay(40)
            if (link.state.value != LinkState.READY) continue
            val s = _settings.value
            val cal = _calibration.value
            val driveTop = (255 * s.maxPower).roundToInt()
            val domeTop = (255 * s.domePower).roundToInt()
            val targets = when {
                // Drive calibration spins in place so the droid stays where it is.
                cal?.first == CalTarget.DRIVE -> intArrayOf(cal.second, -cal.second, 0)
                cal?.first == CalTarget.DOME -> intArrayOf(0, 0, cal.second)
                _routineRunning.value != null -> intArrayOf(
                    SpeedCurve.floor(routineLeft, s.driveStart),
                    SpeedCurve.floor(routineRight, s.driveStart),
                    SpeedCurve.floor(routineDome, s.domeStart),
                )
                else -> intArrayOf(
                    SpeedCurve.map(manualLeft, s.driveStart, driveTop, s.deadzone, s.expo),
                    SpeedCurve.map(manualRight, s.driveStart, driveTop, s.deadzone, s.expo),
                    SpeedCurve.map(manualDome, s.domeStart, domeTop, s.deadzone, s.expo),
                )
            }
            if (s.swapWheels) { val t = targets[0]; targets[0] = targets[1]; targets[1] = t }
            if (s.invertDome) targets[2] = -targets[2]
            for (i in 0..2) {
                val t = targets[i]
                val changed = (t == 0 && sent[i] != 0) || (t != 0 && abs(t - sent[i]) >= 8) ||
                    (t != 0 && sign(t.toFloat()) != sign(sent[i].toFloat()))
                if (changed) applyMotor(i, t, s)
            }
        }
    }

    private suspend fun applyMotor(i: Int, target: Int, s: Settings) {
        val prev = sent[i]
        // A zero only stops a motor running in the direction it was sent with (pyDroidDepot, real R2),
        // so stop the old direction explicitly before reversing or stopping.
        if (prev != 0 && (target == 0 || sign(target.toFloat()) != sign(prev.toFloat()))) {
            sendMotorRaw(i, if (prev > 0) 1 else -1, 0, 0, s)
        }
        if (target != 0) {
            sendMotorRaw(i, if (target > 0) 1 else -1, abs(target), if (i == 2) s.domeRampMs else s.driveRampMs, s)
            lastDir[i] = if (target > 0) 1 else -1
        }
        sent[i] = target
    }

    private suspend fun sendMotorRaw(i: Int, dir: Int, speed: Int, ramp: Int, s: Settings) {
        val frame = if (i == 2 && !s.domeViaMotor2) {
            Frames.rotateHead(left = dir < 0, speed = speed, rampMs = ramp)
        } else {
            val motor = when (i) { 0 -> Motor.LEFT; 1 -> Motor.RIGHT; else -> Motor.HEAD }
            Frames.motor(if (dir > 0) Direction.FORWARD else Direction.BACKWARD, motor, speed, ramp)
        }
        link.send(frame)
    }

    /** Zero every motor in both directions, no ramp. */
    private suspend fun stopAllNow() {
        manualLeft = 0f; manualRight = 0f; manualDome = 0f
        routineLeft = 0; routineRight = 0; routineDome = 0
        if (link.state.value != LinkState.READY) return
        for (m in listOf(Motor.LEFT, Motor.RIGHT, Motor.HEAD)) for (d in Direction.entries) {
            link.send(Frames.motor(d, m, 0, 0))
        }
        link.send(Frames.rotateHead(true, 0, 0)); link.send(Frames.rotateHead(false, 0, 0))
        sent.fill(0)
    }

    fun emergencyStop() {
        cancelCalibration()
        routineJob?.cancel()
        _routineRunning.value = null
        viewModelScope.launch { stopAllNow() }
    }

    fun centerDome() = fire(Frames.centerHead())

    // ---------------- audio / lights / scripts ----------------

    private fun fire(vararg frames: ByteArray) {
        viewModelScope.launch { frames.forEach { link.send(it) } }
    }

    fun playRandom(group: Int) = fire(Frames.playRandom(group))
    fun playTrack(group: Int, track: Int) = fire(*Frames.playTrack(group, track).toTypedArray())
    fun cycleTrack() = fire(Frames.cycleTrack())

    fun setVolume(v: Int) {
        val c = v.coerceIn(0, 31)
        _volume.value = c
        prefs.edit { putInt("volume", c) }
        fire(Frames.volume(c))
    }

    fun toggleLed(mask: Int) {
        val on = _ledsOn.value and mask == 0
        _ledsOn.update { if (on) it or mask else it and mask.inv() }
        fire(Frames.disableHeadLeds(mask), if (on) Frames.ledOn(mask) else Frames.ledOff(mask))
    }

    /** Take every head LED out of the droid's animation without changing what's lit. */
    fun allLedsManual() = fire(Frames.disableHeadLeds(0xFF))

    fun ledsAuto() {
        _ledsOn.value = 0
        fire(Frames.enableHeadLeds(0xFF))
    }

    fun runScript(id: Int) = fire(Frames.script(id))

    fun requestFirmware() = fire(Frames.firmwareInfo())

    fun sendRaw(hex: String): Boolean {
        val bytes = hex.hexToBytesOrNull() ?: return false
        log("raw → ${bytes.toHex(" ")}")
        fire(bytes)
        return true
    }

    // ---------------- routines ----------------

    fun setRoutineText(t: String) {
        _routineText.value = t
        prefs.edit { putString("routine_text", t) }
    }

    fun runRoutine(name: String = "Routine") {
        val result = RoutineParser.parse(_routineText.value)
        if (!result.ok) { result.errors.forEach { log("Routine: $it") }; return }
        if (link.state.value != LinkState.READY) { log("Connect to a droid first"); return }
        routineJob?.cancel()
        _routineRunning.value = name
        routineJob = viewModelScope.launch {
            try {
                log("Running $name (~${RoutineParser.duration(result.steps) / 1000.0}s)")
                execute(result.steps)
            } finally {
                routineLeft = 0; routineRight = 0; routineDome = 0
                delay(120) // let the drive loop send the stops
                _routineRunning.value = null
            }
        }
    }

    private suspend fun execute(steps: List<Step>) {
        for (step in steps) when (step) {
            is Step.Drive -> {
                routineLeft = step.left; routineRight = step.right
                delay(step.ms.toLong())
                routineLeft = 0; routineRight = 0; delay(60)
            }
            is Step.Dome -> {
                routineDome = step.speed
                delay(step.ms.toLong())
                routineDome = 0; delay(60)
            }
            Step.DomeCenter -> { link.send(Frames.centerHead()); delay(800) }
            is Step.Sound -> if (step.track == null) link.send(Frames.playRandom(step.group))
                else Frames.playTrack(step.group, step.track).forEach { link.send(it) }
            is Step.Volume -> { _volume.value = step.level; link.send(Frames.volume(step.level)) }
            is Step.Led -> {
                link.send(Frames.disableHeadLeds(step.mask))
                link.send(if (step.on) Frames.ledOn(step.mask) else Frames.ledOff(step.mask))
            }
            is Step.LedAuto -> link.send(if (step.auto) Frames.enableHeadLeds(step.mask) else Frames.disableHeadLeds(step.mask))
            is Step.Script -> link.send(Frames.script(step.id))
            is Step.Wait -> delay(step.ms.toLong())
            Step.Stop -> { routineLeft = 0; routineRight = 0; routineDome = 0; delay(100) }
            is Step.Raw -> link.send(step.bytes)
            is Step.Loop -> repeat(step.count) { execute(step.steps) }
        }
    }

    fun stopRoutine() = emergencyStop()

    // ---------------- beacons ----------------

    fun startLocationBeacon(location: Int, reactMinutes: Int, minRssi: Int) {
        radio.startBeacon(Beacons.location(location, reactMinutes, minRssi)) { ok ->
            _beaconActive.value = if (ok) "Location $location" else null
            if (ok) log("Beaconing location $location (react every ${reactMinutes}m, -${minRssi}dBm)")
        }
    }

    fun startDroidBeacon(personality: Int, affiliation: Int) {
        radio.startBeacon(Beacons.droid(personality, affiliation)) { ok ->
            _beaconActive.value = if (ok) "Droid 0x%02x".format(personality) else null
            if (ok) log("Beaconing as droid personality 0x%02x".format(personality))
        }
    }

    fun stopBeacon() {
        radio.stopBeacon()
        _beaconActive.value = null
    }

    // ---------------- gamepad ----------------

    fun onGamepadSticks(lx: Float, ly: Float, rx: Float, ry: Float) {
        if (_settings.value.mix == MixMode.TANK) setTank(-ly, -ry) else setArcade(lx, -ly)
        if (_settings.value.mix == MixMode.ARCADE) setDome(rx)
    }

    fun onGamepadTriggers(l2: Float, r2: Float) {
        if (_settings.value.mix == MixMode.TANK) setDome(r2 - l2)
    }

    override fun onCleared() {
        radio.stopScan(); radio.stopBeacon(); link.disconnect()
    }
}
