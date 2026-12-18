package io.droidremote

import kotlinx.coroutines.flow.updateAndGet
import io.droidremote.roster.Accessory
import io.droidremote.art.BackdropStore
import io.droidremote.art.Backdrops
import android.app.Application
import android.content.Context
import android.net.Uri
import io.droidremote.art.PartArt
import io.droidremote.art.PartArtStore
import io.droidremote.art.loadBundledArt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.droidremote.ble.Hardware
import io.droidremote.ble.Link
import io.droidremote.ble.Radio
import io.droidremote.ble.FoundDroid
import io.droidremote.ble.LinkState
import io.droidremote.protocol.Beacons
import io.droidremote.protocol.CommandId
import io.droidremote.protocol.Direction
import io.droidremote.protocol.DroidNotification
import io.droidremote.protocol.Frames
import io.droidremote.protocol.Motor
import io.droidremote.protocol.Parking
import io.droidremote.protocol.PRESET_ROUTINES
import io.droidremote.protocol.RoutineBook
import io.droidremote.protocol.RoutineDraft
import io.droidremote.protocol.RoutineParser
import io.droidremote.protocol.Calibrate
import io.droidremote.protocol.DriveMix
import io.droidremote.protocol.SpeedCurve
import io.droidremote.protocol.Step
import io.droidremote.protocol.hexToBytesOrNull
import io.droidremote.protocol.toHex
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Calibration
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DOME_LIGHT_BITS
import io.droidremote.roster.DomeLights
import io.droidremote.roster.DomeStyle
import io.droidremote.roster.LightSpot
import io.droidremote.roster.Designations
import io.droidremote.roster.Roster
import io.droidremote.roster.SilentTracks
import io.droidremote.roster.RosterCodec
import io.droidremote.roster.SavedDroid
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

/**
 * How the wheels are driven. ARCADE: one stick drives and steers. SPLIT: one stick for forward and back,
 * another for steering. The dome is never on a stick: it has its own left, center and right keys.
 */
enum class MixMode {
    ARCADE, SPLIT,

    /** Four direction keys like the droid's own remote, at its fixed speeds. */
    BUTTONS,
}

/** A direction key in button mode. */
enum class Pad { FORWARD, BACK, LEFT, RIGHT }

/** The routines on the Droid screen until the owner picks their own; none of them drives the droid off. */
private val DEFAULT_DROID_ROUTINES = listOf("Look around", "Shelf chatter", "Happy wiggle", "Alarm")

data class Settings(
    val maxPower: Float = 0.8f,
    val domePower: Float = 0.8f,
    /** Lowest speed (0-255) that actually turns the wheels / dome. Set by calibration. */
    val driveStart: Int = 120,
    val domeStart: Int = 110,
    val driveRampMs: Int = 150,
    /** How long a wheel rests after stopping before the sticks may start it the other way. */
    val reversePauseMs: Int = 120,
    val domeRampMs: Int = 150,
    /** Fraction of stick travel ignored around centre. */
    val deadzone: Float = 0.08f,
    /** Stick response: 0 linear, 1 squared. */
    val expo: Float = 0.4f,
    /** How hard the wheels turn, as a share of driving straight; spinning on the spot uses it too. */
    val turnPower: Float = DriveMix.TURN,
    /** How much of its speed the inside wheel gives up when steering hard while driving. */
    val arcTurn: Float = DriveMix.ARC,
    /** Drive stick works like the remote's buttons: fixed speeds instead of following the stick. */
    val digitalDrive: Boolean = true,
    val mix: MixMode = MixMode.ARCADE,
    val chirpOnConnect: Boolean = true,
    val logWrites: Boolean = false,
    val domeViaMotor2: Boolean = false,
    val swapWheels: Boolean = false,
    val invertDome: Boolean = false,
) {
    fun withCalibration(c: Calibration) = copy(
        driveStart = c.driveStart, domeStart = c.domeStart, swapWheels = c.swapWheels,
        invertDome = c.invertDome, domeViaMotor2 = c.domeViaMotor2,
    )

    fun calibration(volume: Int) = Calibration(driveStart, domeStart, swapWheels, invertDome, domeViaMotor2, volume)
}

enum class ClaimStep { SCAN, IDENTIFY, BOLT, BUILD, TAG }

/** State of the claim-a-droid flow; null in the view model means it isn't open. */
data class ClaimUi(
    val step: ClaimStep = ClaimStep.SCAN,
    val target: FoundDroid? = null,
    val name: String = "",
    val boltSeated: Boolean = false,
    val build: DroidBuild = DroidBuild(),
    /** Skipped the build sheet: save the droid without one. */
    val buildSkipped: Boolean = false,
    /** The unclaimed droid this claim is for, if any: the real droid takes over its name and build. */
    val planFor: String? = null,
)

/** The dome light check in progress: which light is blinking, and what the owner said about the earlier ones. */
data class LightCheck(val dome: DomeStyle, val step: Int = 0, val answers: Map<Int, LightSpot> = emptyMap()) {
    val bit: Int? get() = DOME_LIGHT_BITS.getOrNull(step)
    val done: Boolean get() = step >= DOME_LIGHT_BITS.size
}

/** The backdrop behind the droid; [version] changes when the owner's photo is replaced, so it's reloaded. */
data class BackdropChoice(val id: String, val version: Int = 0)

/** Editing the build sheet of a droid that's already claimed. */
data class BuildEdit(val address: String, val name: String, val build: DroidBuild, val inPlace: Boolean = false)

/** How long the accessory key lights the jets or blasters. */
const val ACCESSORY_FLASH_MS = 1500L

class DroidViewModel(app: Application, hardware: Hardware) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, Hardware.Bluetooth)

    private val prefs = app.getSharedPreferences("droidremote", Context.MODE_PRIVATE)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log

    fun log(msg: String) {
        val line = "${timeFmt.format(Date())}  $msg"
        _log.update { (it + line).takeLast(400) }
    }

    val radio: Radio = hardware.radio(app, ::log)
    val link: Link = hardware.link(app, viewModelScope, ::log, ::onNotification)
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

    private val _roster = MutableStateFlow(loadRoster())
    val roster: StateFlow<Roster> = _roster

    private val _claim = MutableStateFlow<ClaimUi?>(null)
    val claim: StateFlow<ClaimUi?> = _claim

    private val _buildEdit = MutableStateFlow<BuildEdit?>(null)
    val buildEdit: StateFlow<BuildEdit?> = _buildEdit

    /** Address of the droid the link is (or was last) connecting to. */
    private var connectingAddress: String? = null

    // ---- drive targets, -1..1 ----
    @Volatile private var manualDome = 0f
    @Volatile private var routineLeft = 0
    @Volatile private var routineRight = 0
    @Volatile private var routineDome = 0
    private val sent = IntArray(3)          // last sent signed speed per motor (left, right, head)
    private val lastDir = IntArray(3)       // last non-zero sign per motor
    private var tick = 0L                   // drive loop passes, 40 ms each
    private val restUntil = LongArray(3)    // the tick a stopped motor may start the other way

    private val _routineRunning = MutableStateFlow<String?>(null)
    val routineRunning: StateFlow<String?> = _routineRunning
    private var routineJob: Job? = null

    // ---- routines: the presets and the owner's own, and the one open in the editor ----
    private val _routines = MutableStateFlow(loadRoutines())
    val routines: StateFlow<RoutineBook> = _routines
    private val _draft = MutableStateFlow(
        prefs.getString("routine_open", null)?.let { RoutineDraft.open(_routines.value, it) }
            ?: _routines.value.saved.firstOrNull()?.let { RoutineDraft.open(_routines.value, it.name) }
            ?: RoutineDraft.open(_routines.value, PRESET_ROUTINES.keys.first())!!,
    )
    val draft: StateFlow<RoutineDraft> = _draft

    // ---- the routines given a key on the Droid screen, by name, in the order they were picked ----
    private val _droidRoutines = MutableStateFlow(
        prefs.getString("droid_routines", null)?.let { s -> s.split('\n').filter { it.isNotBlank() } } ?: DEFAULT_DROID_ROUTINES,
    )
    val droidRoutines: StateFlow<List<String>> = _droidRoutines

    private val _beaconActive = MutableStateFlow<String?>(null)
    val beaconActive: StateFlow<String?> = _beaconActive

    private val _ledsOn = MutableStateFlow(0)
    val ledsOn: StateFlow<Int> = _ledsOn

    // ---- part art: the bundled drawings, and any the owner loaded over them ----
    private val artStore = PartArtStore(app)
    private val _bundledArt = MutableStateFlow(PartArt(emptyMap()))
    private val _partArt = MutableStateFlow(PartArt(emptyMap()))
    /** The owner's own drawings. */
    val partArt: StateFlow<PartArt> = _partArt
    private val _useArt = MutableStateFlow(prefs.getBoolean("use_part_art", true))
    val useArt: StateFlow<Boolean> = _useArt
    /** What the droid is drawn with. */
    val drawingArt: StateFlow<PartArt> = combine(_bundledArt, _partArt, _useArt) { bundled, own, use -> if (use) bundled + own else bundled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PartArt(emptyMap()))
    private val _artReport = MutableStateFlow<String?>(null)
    val artReport: StateFlow<String?> = _artReport

    // ---- which lights each dome shape shows, from the owner's checks ----
    private val _domeLights = MutableStateFlow(DomeLights.decode(prefs.getString("dome_lights", null)))
    val domeLights: StateFlow<Map<DomeStyle, Map<Int, LightSpot>>> = _domeLights
    private val _lightCheck = MutableStateFlow<LightCheck?>(null)
    val lightCheck: StateFlow<LightCheck?> = _lightCheck
    private var blinkJob: Job? = null

    init {
        _roster.value.active?.let { applyCalibration(it.calibration) }
        link.gate = { f ->
            val held = isParked() && Parking.blocks(f, _roster.value.active?.stillScripts.orEmpty())
            if (held) log("Held: ${_roster.value.active?.name ?: "the droid"} is parked")
            !held
        }
        if (!prefs.contains("top_from_start")) {
            // 0.6 and earlier measured top speed from zero; keep the same absolute speed on the new scale.
            val s = _settings.value
            if (prefs.contains("max_power") || prefs.contains("dome_power")) updateSettings {
                it.copy(maxPower = SpeedCurve.migrateTop(s.maxPower, s.driveStart), domePower = SpeedCurve.migrateTop(s.domePower, s.domeStart))
            }
            prefs.edit { putBoolean("top_from_start", true) }
        }
        applyLinkSettings(_settings.value)
        link.onReady = {
            link.send(Frames.volume(_volume.value))
            sent.fill(0); lastDir.fill(0)
            connectingAddress?.let { addr ->
                if (_roster.value.find(addr) != null) {
                    saveRoster(_roster.value.update(addr) { it.copy(lastConnectedAt = System.currentTimeMillis()) })
                }
            }
        }
        viewModelScope.launch { driveLoop() }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { loadBundledArt(app) }.onSuccess { _bundledArt.value = it }
            runCatching { artStore.load() }.onSuccess { _partArt.value = it }
        }
    }

    // ---------------- part art ----------------

    fun importArt(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching { artStore.import(uris) }.getOrElse {
                _artReport.value = "Couldn't read those files: ${it.message}"; return@launch
            }
            _partArt.value = artStore.load()
            _artReport.value = buildString {
                append(if (r.added.isEmpty()) "No part drawings added." else "Added ${r.added.size}: ${r.added.joinToString(", ")}.")
                if (r.skipped.isNotEmpty()) append(" Skipped ${r.skipped.size}: ${r.skipped.joinToString(", ")}.")
            }
            log(_artReport.value!!)
        }
    }

    fun clearArt() {
        viewModelScope.launch(Dispatchers.IO) {
            artStore.clear()
            _partArt.value = PartArt(emptyMap())
            _artReport.value = "Your part drawings are removed. The bundled ones are back."
        }
    }

    fun setUseArt(on: Boolean) {
        _useArt.value = on
        prefs.edit { putBoolean("use_part_art", on) }
    }

    // ---------------- backdrop ----------------

    private val backdrops = BackdropStore(app)
    private val _backdrop = MutableStateFlow(BackdropChoice(loadBackdropId()))
    val backdrop: StateFlow<BackdropChoice> = _backdrop
    private val _hasOwnBackdrop = MutableStateFlow(backdrops.hasOwn)
    val hasOwnBackdrop: StateFlow<Boolean> = _hasOwnBackdrop
    private val _backdropNote = MutableStateFlow<String?>(null)
    val backdropNote: StateFlow<String?> = _backdropNote

    private fun loadBackdropId(): String {
        val id = prefs.getString("backdrop", null) ?: return Backdrops.DEFAULT
        return if (id == Backdrops.NONE || Backdrops.isBundled(id) || (id == Backdrops.OWN && backdrops.hasOwn)) id else Backdrops.DEFAULT
    }

    fun setBackdrop(id: String) {
        if (id == Backdrops.OWN && !backdrops.hasOwn) return
        if (id != Backdrops.NONE && id != Backdrops.OWN && !Backdrops.isBundled(id)) return
        _backdrop.value = _backdrop.value.copy(id = id)
        _backdropNote.value = null
        prefs.edit { putString("backdrop", id) }
    }

    /** Use a photo the owner picked; null (the picker was closed) does nothing. */
    fun importBackdrop(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch(Dispatchers.IO) {
            if (!backdrops.import(uri)) { _backdropNote.value = "Couldn't read that image. Try a JPEG or PNG."; return@launch }
            _hasOwnBackdrop.value = true
            _backdrop.value = BackdropChoice(Backdrops.OWN, _backdrop.value.version + 1)
            _backdropNote.value = null
            prefs.edit { putString("backdrop", Backdrops.OWN) }
        }
    }

    fun removeOwnBackdrop() {
        backdrops.clearOwn()
        _hasOwnBackdrop.value = false
        if (_backdrop.value.id == Backdrops.OWN) setBackdrop(Backdrops.DEFAULT)
    }

    // ---------------- connection ----------------

    private var scanStopJob: Job? = null

    /** Short scan by default; the claim scanner keeps listening until a droid is picked. */
    fun startScan(continuous: Boolean = false) {
        scanStopJob?.cancel()
        _found.value = emptyList()
        val ok = radio.startScan { d ->
            _found.update { list ->
                (list.filterNot { it.address == d.address } + d).sortedByDescending { it.rssi }
            }
        }
        _scanning.value = ok
        if (ok && !continuous) scanStopJob = viewModelScope.launch { delay(12_000); stopScan() }
    }

    fun stopScan() {
        scanStopJob?.cancel()
        radio.stopScan()
        _scanning.value = false
    }

    /** Connect to the active droid from the roster. */
    fun connectActive() {
        val a = _roster.value.active ?: return
        if (!a.claimed) { log("${a.name} hasn't been claimed yet"); return }
        val dev = radio.device(a.address) ?: run { log("Bluetooth is off"); return }
        stopScan()
        connectingAddress = a.address
        _connectedName.value = a.name
        link.connect(dev)
    }

    fun disconnect() {
        viewModelScope.launch {
            stopAllNow()
            link.disconnect()
        }
    }

    // ---------------- roster ----------------

    private fun loadRoster(): Roster {
        prefs.getString("roster", null)?.let { return RosterCodec.decode(it) }
        // First run after updating from a single-droid version: carry the old calibration over.
        val legacy = Calibration(
            driveStart = prefs.getInt("drive_start", 120),
            domeStart = prefs.getInt("dome_start", 110),
            swapWheels = prefs.getBoolean("swap_wheels", false),
            invertDome = prefs.getBoolean("invert_dome", false),
            domeViaMotor2 = prefs.getBoolean("dome_motor2", false),
            volume = prefs.getInt("volume", 24),
        )
        val r = RosterCodec.migrate(prefs.getString("last_address", null), legacy, System.currentTimeMillis())
        prefs.edit { putString("roster", RosterCodec.encode(r)) }
        return r
    }

    private fun saveRoster(r: Roster) {
        _roster.value = r
        prefs.edit { putString("roster", RosterCodec.encode(r)) }
    }

    private fun applyCalibration(c: Calibration) {
        _settings.update { it.withCalibration(c) }
        _volume.value = c.volume
    }

    /** Make a saved droid the one the controls and calibration apply to. */
    fun selectDroid(address: String) {
        val r = _roster.value
        if (r.activeAddress.equals(address, true)) return
        if (link.state.value != LinkState.DISCONNECTED) disconnect()
        val next = r.setActive(address)
        saveRoster(next)
        next.active?.let { applyCalibration(it.calibration) }
    }

    fun renameDroid(address: String, name: String) {
        val n = name.trim().take(24)
        if (n.isEmpty()) return
        saveRoster(_roster.value.update(address) { it.copy(name = n) })
        if (_roster.value.activeAddress.equals(address, true) && link.state.value != LinkState.DISCONNECTED) {
            _connectedName.value = n
        }
    }

    /** Remove a droid and its calibration. */
    fun releaseDroid(address: String) {
        if (connectingAddress.equals(address, true) && link.state.value != LinkState.DISCONNECTED) disconnect()
        val next = _roster.value.remove(address)
        saveRoster(next)
        next.active?.let { applyCalibration(it.calibration) }
    }

    // ---------------- claim flow ----------------

    /** Opens the claim flow. With [planFor], the droid found takes over that unclaimed droid's name and build. */
    fun beginClaim(planFor: String? = null) {
        emergencyStop()
        if (link.state.value != LinkState.DISCONNECTED) disconnect()
        _claim.value = ClaimUi(planFor = _roster.value.find(planFor ?: "")?.takeUnless { it.claimed }?.address)
        startScan(continuous = true)
    }

    /**
     * Start a droid from its build sheet, before there's a real one to claim: it joins the roster under a
     * stand-in id with a suggested name, and its build sheet opens. Claiming later fills in the real droid.
     */
    fun planDroid() {
        if (link.state.value != LinkState.DISCONNECTED) disconnect()
        val d = SavedDroid(
            address = SavedDroid.PLAN_PREFIX + java.util.UUID.randomUUID().toString().take(8),
            name = Designations.suggest(1),
            build = DroidBuild(),
        )
        saveRoster(_roster.value.upsert(d))
        applyCalibration(d.calibration)
        log("Started a build for ${d.name}")
        editBuild(d.address)
    }

    fun claimPick(d: FoundDroid) {
        stopScan()
        val existing = _roster.value.find(d.address)
        if (existing != null) {
            // Already claimed: just switch to it and connect.
            _claim.value = null
            selectDroid(existing.address)
            connectActive()
            return
        }
        connectingAddress = d.address
        _connectedName.value = d.advert?.personalityName ?: "New droid"
        link.connect(d.device)
        val p = d.advert?.personality ?: 1
        // claiming for a droid built beforehand: its name and build are already chosen
        val plan = _claim.value?.planFor?.let { _roster.value.find(it) }
        _claim.value = ClaimUi(
            ClaimStep.IDENTIFY, d, plan?.name ?: Designations.suggest(p),
            build = plan?.build ?: DroidBuild.forPersonality(p), planFor = plan?.address,
        )
    }

    fun claimRetryLink() {
        val t = _claim.value?.target ?: return
        connectingAddress = t.address
        link.connect(t.device)
    }

    fun claimChirp() = playRandom(2)

    fun claimFlash() {
        viewModelScope.launch {
            link.send(Frames.disableHeadLeds(RUnitLed.ALL))
            repeat(4) {
                link.send(Frames.ledOn(RUnitLed.ALL)); delay(160)
                link.send(Frames.ledOff(RUnitLed.ALL)); delay(160)
            }
            link.send(Frames.enableHeadLeds(0xFF))
        }
    }

    /** A bolt seats once, so with it already seated the build step is next. */
    fun claimConfirm() = _claim.update { it?.copy(step = if (it.boltSeated) ClaimStep.BUILD else ClaimStep.BOLT) }

    fun claimReject() {
        if (link.state.value != LinkState.DISCONNECTED) disconnect()
        _claim.value = ClaimUi(planFor = _claim.value?.planFor)
        startScan(continuous = true)
    }

    /** The bolt is seated: the droid plays its activation reaction, then the tag step opens. */
    fun claimBoltSeated() {
        val c = _claim.value ?: return
        if (c.boltSeated) return
        _claim.value = c.copy(boltSeated = true)
        fire(Frames.script(8))
        viewModelScope.launch {
            delay(2400)
            _claim.update { if (it?.step == ClaimStep.BOLT) it.copy(step = ClaimStep.BUILD) else it }
        }
    }

    fun claimSetBuild(b: DroidBuild) = _claim.update { it?.copy(build = b) }
    fun claimBuildDone() = _claim.update { it?.copy(step = ClaimStep.TAG, buildSkipped = false) }
    fun claimSkipBuild() = _claim.update { it?.copy(step = ClaimStep.TAG, buildSkipped = true) }

    fun claimSetName(n: String) = _claim.update { it?.copy(name = n.take(24)) }

    fun claimSuggestName() = _claim.update {
        it?.copy(name = Designations.suggest(it.target?.advert?.personality ?: 1))
    }

    fun claimSave() {
        val c = _claim.value ?: return
        val t = c.target ?: return
        val now = System.currentTimeMillis()
        val d = SavedDroid(
            address = t.address,
            name = c.name.trim().ifBlank { Designations.suggest(t.advert?.personality ?: 1) },
            personality = t.advert?.personality ?: 0,
            affiliation = t.advert?.affiliation ?: -1,
            calibration = Calibration(volume = _volume.value),
            claimedAt = now,
            lastConnectedAt = now,
            build = if (c.buildSkipped) null else c.build,
        )
        // the droid built beforehand is this one now, so its stand-in leaves the roster
        val plan = c.planFor?.let { _roster.value.find(it) }?.takeUnless { it.claimed }
        val roster = plan?.let { _roster.value.remove(it.address) } ?: _roster.value
        // skipping the build step during the claim keeps the build it already had
        saveRoster(roster.upsert(if (plan != null) d.copy(build = d.build ?: plan.build, parked = plan.parked) else d))
        applyCalibration(d.calibration)
        _connectedName.value = d.name
        _claim.value = null
        log("Claimed ${d.name}")
    }

    /**
     * Step back through the flow; from the scanner this closes it. Back from the build step passes
     * over the seated bolt, which has nothing left to press and no way forward.
     */
    fun claimBack() {
        when (_claim.value?.step) {
            ClaimStep.SCAN, null -> claimCancel()
            ClaimStep.IDENTIFY -> claimReject()
            ClaimStep.BOLT -> _claim.update { it?.copy(step = ClaimStep.IDENTIFY) }
            ClaimStep.BUILD -> _claim.update { it?.copy(step = if (it.boltSeated) ClaimStep.IDENTIFY else ClaimStep.BOLT) }
            ClaimStep.TAG -> _claim.update { it?.copy(step = ClaimStep.BUILD) }
        }
    }

    fun claimCancel() {
        stopScan()
        val c = _claim.value
        _claim.value = null
        val t = c?.target
        if (t != null && _roster.value.find(t.address) == null && link.state.value != LinkState.DISCONNECTED) disconnect()
    }

    // ---------------- build sheet ----------------

    /** Opens a droid's build for editing: on its own sheet, or [inPlace] on the Droid screen under the drawing. */
    fun editBuild(address: String, inPlace: Boolean = false) {
        val d = _roster.value.find(address) ?: return
        _buildEdit.value = BuildEdit(d.address, d.name, d.buildOrGuess, inPlace)
    }

    fun editBuildChange(b: DroidBuild) = _buildEdit.update { it?.copy(build = b) }

    fun editBuildSave() {
        val e = _buildEdit.value ?: return
        saveRoster(_roster.value.update(e.address) { it.copy(build = e.build) })
        _buildEdit.value = null
    }

    fun editBuildCancel() { _buildEdit.value = null }

    private fun onNotification(n: DroidNotification) {
        if (n.commandId == CommandId.R_HEAD_EVENT) log("Dome: ${n.headEventName()}") else log("← $n")
    }

    // ---------------- settings ----------------

    fun updateSettings(f: (Settings) -> Settings) {
        val s = f(_settings.value)
        _settings.value = s
        applyLinkSettings(s)
        _roster.value.active?.let { a ->
            saveRoster(_roster.value.update(a.address) { it.copy(calibration = s.calibration(_volume.value)) })
        }
        prefs.edit {
            putFloat("max_power", s.maxPower); putFloat("dome_power", s.domePower)
            putInt("drive_start", s.driveStart); putInt("dome_start", s.domeStart)
            putInt("ramp", s.driveRampMs); putInt("dome_ramp", s.domeRampMs); putInt("reverse_pause", s.reversePauseMs)
            putFloat("deadzone", s.deadzone); putFloat("expo", s.expo); putString("mix", s.mix.name)
            putFloat("turn_power", s.turnPower); putFloat("arc_turn", s.arcTurn); putBoolean("digital_drive", s.digitalDrive)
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
        reversePauseMs = prefs.getInt("reverse_pause", 120),
        domeRampMs = prefs.getInt("dome_ramp", prefs.getInt("ramp", 150)),
        deadzone = prefs.getFloat("deadzone", 0.08f),
        turnPower = prefs.getFloat("turn_power", DriveMix.TURN),
        arcTurn = prefs.getFloat("arc_turn", DriveMix.ARC),
        digitalDrive = prefs.getBoolean("digital_drive", true),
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
    /** One-stick input; the drive loop mixes it into the wheels with the current settings. */
    fun setArcade(x: Float, y: Float) {
        stickX = x.coerceIn(-1f, 1f); stickY = y.coerceIn(-1f, 1f)
    }

    @Volatile private var stickX = 0f
    @Volatile private var stickY = 0f

    @Volatile private var splitThrottle = 0f
    @Volatile private var splitTurn = 0f

    /** Split input: throttle from one stick, turn from the other; null leaves that one unchanged. */
    fun setSplit(throttle: Float?, turn: Float?) {
        if (throttle != null) splitThrottle = throttle.coerceIn(-1f, 1f)
        if (turn != null) splitTurn = turn.coerceIn(-1f, 1f)
        setArcade(splitTurn, splitThrottle)
    }

    fun setDome(x: Float) { manualDome = x.coerceIn(-1f, 1f) }

    // ---- button mode: keys held like the remote's; they drive at its fixed speeds ----
    private val _pads = MutableStateFlow<Set<Pad>>(emptySet())
    val pads: StateFlow<Set<Pad>> = _pads
    private val domeKeys = mutableSetOf<Int>()

    @Volatile private var padStickX = 0f
    @Volatile private var padStickY = 0f

    /**
     * A direction key went down or up, on screen or on a gamepad's D-pad. Two at once arc (forward and left);
     * opposite keys cancel. While one's held it drives; with none, a gamepad's left stick does.
     */
    fun holdPad(pad: Pad, down: Boolean) {
        _pads.updateAndGet { if (down) it + pad else it - pad }
        buttonDrive()
    }

    private fun buttonDrive() {
        val now = _pads.value
        fun k(p: Pad) = if (p in now) 1f else 0f
        if (now.isEmpty()) setArcade(padStickX, padStickY) else setArcade(k(Pad.RIGHT) - k(Pad.LEFT), k(Pad.FORWARD) - k(Pad.BACK))
    }

    /** A dome key went down or up, on screen or on a gamepad: -1 turns it left, 1 right. */
    fun holdDome(dir: Int, down: Boolean) {
        if (down) domeKeys += dir.sign else domeKeys -= dir.sign
        _domeHeld.value = domeKeys.sum().sign
        domeFromKeysAndPad()
    }

    private val _domeHeld = MutableStateFlow(0)
    /** Which way the dome keys are turning it: -1, 0 or 1. */
    val domeHeld: StateFlow<Int> = _domeHeld

    @Volatile private var padDome = 0f
    @Volatile private var padTrigger = 0f

    /** The dome keys and a gamepad's stick and triggers add up, so one never wipes out another. */
    private fun domeFromKeysAndPad() = setDome(domeKeys.sum() + padDome + padTrigger)

    /**
     * The remote's accessory key: the jets' or blasters' sound from the chip, with their lights flashed.
     * Null when the build sheet says the droid has neither; with no build sheet it plays the jets'.
     */
    fun accessoryGroup(): Int? {
        val b = _roster.value.active?.build ?: return 12
        return when {
            Accessory.JETS in b.accessories -> 12
            Accessory.BLASTERS in b.accessories -> 11
            else -> null
        }
    }

    fun fireAccessory() {
        val group = accessoryGroup() ?: return
        val lights = RUnitLed.ACCESSORY_LEFT or RUnitLed.ACCESSORY_RIGHT
        val manual = _ledsOn.value and lights != 0
        fire(Frames.playRandom(group), *if (manual) emptyArray() else arrayOf(Frames.disableHeadLeds(lights), Frames.ledOn(lights)))
        if (!manual) viewModelScope.launch {
            delay(ACCESSORY_FLASH_MS)
            // hand them back unless the owner switched them on meanwhile
            if (_ledsOn.value and lights == 0) { link.send(Frames.ledOff(lights)); link.send(Frames.enableHeadLeds(lights)) }
        }
    }

    private fun isParked() = _roster.value.active?.parked == true

    /** Lock or free the active droid's wheels. Locking stops them at once. */
    fun setParked(on: Boolean) {
        val a = _roster.value.active ?: return
        if (on) {
            splitThrottle = 0f; splitTurn = 0f; stickX = 0f; stickY = 0f
            routineLeft = 0; routineRight = 0
            if (_calibration.value?.first == CalTarget.DRIVE) cancelCalibration()
        }
        saveRoster(_roster.value.update(a.address) { it.copy(parked = on) })
        log(if (on) "${a.name} parked: wheels locked" else "${a.name} unparked")
    }

    private var nudgeJob: Job? = null

    /** A short turn of the dome for a tap: [dir] -1 left, 1 right. */
    fun nudgeDome(dir: Int) {
        nudgeJob?.cancel()
        nudgeJob = viewModelScope.launch {
            manualDome = 0.7f * dir.coerceIn(-1, 1)
            try { delay(380) } finally { manualDome = 0f }
        }
    }

    // ---- start-power calibration: ramp up slowly while the user holds a button ----
    enum class CalTarget { DRIVE, DOME }
    private val _calibration = MutableStateFlow<Pair<CalTarget, Int>?>(null)
    val calibration: StateFlow<Pair<CalTarget, Int>?> = _calibration
    /** What the last calibration did, shown under its keys. */
    private val _calibrationNote = MutableStateFlow<String?>(null)
    val calibrationNote: StateFlow<String?> = _calibrationNote
    private var calJob: Job? = null

    fun startCalibration(target: CalTarget) {
        if (link.state.value != LinkState.READY) { note("Connect to a droid first."); return }
        if (target == CalTarget.DRIVE && isParked()) { note("Unpark the droid to set its drive start power."); return }
        routineJob?.cancel(); _routineRunning.value = null
        calJob?.cancel()
        _calibrationNote.value = null
        calJob = viewModelScope.launch {
            var v = Calibrate.FROM
            while (isActive && v <= 255) {
                _calibration.value = target to v
                delay(Calibrate.STEP_MS)
                v += Calibrate.STEP
            }
            // the motor never turned, even at full power: leave the old value
            _calibration.value = null
            note("The ${target.name.lowercase()} motor didn't turn even at full power. Check the droid is on and its batteries.")
        }
    }

    /** Called when the hold button is released: the speed just before release becomes the start power. */
    fun finishCalibration() {
        calJob?.cancel()
        val cal = _calibration.value ?: return
        _calibration.value = null
        val what = cal.first.name.lowercase()
        val start = Calibrate.result(cal.second) ?: run {
            note("Let go too soon to measure. Hold the key until the $what motor starts to turn, then let go."); return
        }
        when (cal.first) {
            CalTarget.DRIVE -> updateSettings { it.copy(driveStart = start) }
            CalTarget.DOME -> updateSettings { it.copy(domeStart = start) }
        }
        note("${what.replaceFirstChar { it.uppercase() }} start power set to $start.")
    }

    private fun note(text: String) {
        _calibrationNote.value = text
        log(text)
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
            val driveTop = SpeedCurve.top(s.driveStart, s.maxPower)
            val domeTop = SpeedCurve.top(s.domeStart, s.domePower)
            val targets = when {
                // Drive calibration spins in place so the droid stays where it is.
                cal?.first == CalTarget.DRIVE -> intArrayOf(cal.second, -cal.second, 0)
                cal?.first == CalTarget.DOME -> intArrayOf(0, 0, cal.second)
                _routineRunning.value != null -> intArrayOf(
                    SpeedCurve.cap(SpeedCurve.floor(routineLeft, s.driveStart), driveTop),
                    SpeedCurve.cap(SpeedCurve.floor(routineRight, s.driveStart), driveTop),
                    SpeedCurve.cap(SpeedCurve.floor(routineDome, s.domeStart), domeTop),
                )
                else -> {
                    // the keys of button mode always drive like the remote, whatever the stick setting
                    val digital = s.digitalDrive || s.mix == MixMode.BUTTONS
                    val w = DriveMix.arcade(stickX, stickY, s.turnPower, s.deadzone, digital, s.arcTurn)
                    // the mixer already applied the deadzone; button driving has no curve, it's one speed
                    val expo = if (digital) 0f else s.expo
                    val (left, right) = DriveMix.speeds(w, s.driveStart, driveTop, expo)
                    intArrayOf(
                        left,
                        right,
                        SpeedCurve.map(manualDome, s.domeStart, domeTop, s.deadzone, s.expo),
                    )
                }
            }
            if (isParked()) { targets[0] = 0; targets[1] = 0 }
            if (s.swapWheels) { val t = targets[0]; targets[0] = targets[1]; targets[1] = t }
            if (s.invertDome) targets[2] = -targets[2]
            tick++
            // Driven by hand, a wheel thrown from one direction straight into the other grinds: it is still
            // rolling when the motor pushes back. So it rests a moment at stop first. Routines and calibration
            // keep their own timing.
            val rest = if (cal == null && _routineRunning.value == null) (s.reversePauseMs.coerceIn(0, 1000) + 39) / 40 else 0
            for (i in 0..2) {
                val t = targets[i]
                val changed = (t == 0 && sent[i] != 0) || (t != 0 && abs(t - sent[i]) >= 8) ||
                    (t != 0 && sign(t.toFloat()) != sign(sent[i].toFloat()))
                if (changed) applyMotor(i, t, s, if (i < 2) rest else 0)
            }
        }
    }

    private suspend fun applyMotor(i: Int, target: Int, s: Settings, rest: Int = 0) {
        val prev = sent[i]
        // A zero only stops a motor running in the direction it was sent with (pyDroidDepot, real R2),
        // so stop the old direction explicitly before reversing or stopping.
        if (prev != 0 && (target == 0 || sign(target.toFloat()) != sign(prev.toFloat()))) {
            sendMotorRaw(i, if (prev > 0) 1 else -1, 0, 0, s)
            sent[i] = 0
            restUntil[i] = tick + rest
        }
        // still resting from the other direction: the loop comes back to it on a later tick
        if (target != 0 && rest > 0 && tick < restUntil[i] && lastDir[i] != (if (target > 0) 1 else -1)) return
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
        manualDome = 0f
        splitThrottle = 0f; splitTurn = 0f; stickX = 0f; stickY = 0f
        // forget held keys too: a key let go while the app was away never sends its release
        _pads.value = emptySet(); domeKeys.clear(); _domeHeld.value = 0; padStickX = 0f; padStickY = 0f; padDome = 0f; padTrigger = 0f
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

    // ---- tracks the owner found silent, per personality chip ----
    private val _silent = MutableStateFlow(SilentTracks.decode(prefs.getString("silent_tracks", null)))
    val silentTracks: StateFlow<SilentTracks> = _silent

    /** Mark or unmark a track as silent on the active droid's chip. */
    fun toggleSilent(group: Int, track: Int) {
        val chip = _roster.value.active?.personality ?: return
        _silent.value = _silent.value.toggle(chip, group, track)
        prefs.edit { putString("silent_tracks", _silent.value.encode()) }
    }
    fun cycleTrack() = fire(Frames.cycleTrack())

    fun setVolume(v: Int) {
        val c = v.coerceIn(0, 31)
        _volume.value = c
        prefs.edit { putInt("volume", c) }
        _roster.value.active?.let { a ->
            saveRoster(_roster.value.update(a.address) { it.copy(calibration = it.calibration.copy(volume = c)) })
        }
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

    /** A script that just played unparked, waiting for the owner to say whether the wheels moved. */
    private val _scriptAsk = MutableStateFlow<Int?>(null)
    val scriptAsk: StateFlow<Int?> = _scriptAsk

    fun runScript(id: Int) {
        val a = _roster.value.active
        if (isParked() && id !in a?.stillScripts.orEmpty()) {
            log("Held: ${a?.name ?: "the droid"} is parked. Run it unparked once and say whether the wheels move.")
            return
        }
        fire(Frames.script(id))
        // Learn from scripts played with the wheels free; one already known needs no question.
        if (!isParked() && link.state.value == LinkState.READY && a != null && id !in a.scriptMoves) _scriptAsk.value = id
    }

    /** The owner's answer for [id]: [moved] true if the wheels turned. Null forgets it. */
    fun markScript(id: Int, moved: Boolean?) {
        _scriptAsk.value = null
        val a = _roster.value.active ?: return
        saveRoster(_roster.value.update(a.address) { d ->
            d.copy(scriptMoves = if (moved == null) d.scriptMoves - id else d.scriptMoves + (id to moved))
        })
    }

    fun dismissScriptAsk() { _scriptAsk.value = null }

    // ---------------- dome light check ----------------

    /** Blink each dome light in turn and ask the owner where it shows. Saved per dome shape. */
    fun startLightCheck() {
        val b = _roster.value.active?.buildOrGuess ?: return
        if (!b.line.astromech) return
        if (link.state.value != LinkState.READY) { log("Connect to a droid first"); return }
        _lightCheck.value = LightCheck(b.domeStyle)
        blink(DOME_LIGHT_BITS.first())
    }

    fun answerLightCheck(spot: LightSpot) {
        val c = _lightCheck.value ?: return
        val bit = c.bit ?: return
        val next = c.copy(step = c.step + 1, answers = c.answers + (bit to spot))
        _lightCheck.value = next
        next.bit?.let(::blink) ?: stopBlink()
    }

    fun lightCheckBack() {
        val c = _lightCheck.value ?: return
        if (c.step == 0) return
        val prev = c.copy(step = c.step - 1)
        _lightCheck.value = prev
        prev.bit?.let(::blink)
    }

    fun saveLightCheck() {
        val c = _lightCheck.value?.takeIf { it.done } ?: return
        setDomeLights(_domeLights.value + (c.dome to c.answers))
        _lightCheck.value = null
        log("Dome lights saved for ${c.dome.label} domes: " + DOME_LIGHT_BITS.joinToString(", ") { "bit $it ${c.answers[it]?.label?.lowercase()}" })
    }

    fun cancelLightCheck() {
        _lightCheck.value = null
        stopBlink()
    }

    fun forgetDomeLights(s: DomeStyle) = setDomeLights(_domeLights.value - s)

    private fun setDomeLights(m: Map<DomeStyle, Map<Int, LightSpot>>) {
        _domeLights.value = m
        prefs.edit { putString("dome_lights", DomeLights.encode(m)) }
    }

    /** Only [bit] blinks; every other dome light is held off so there's no doubt which one it is. */
    private fun blink(bit: Int) {
        blinkJob?.cancel()
        _ledsOn.value = 0
        blinkJob = viewModelScope.launch {
            link.send(Frames.disableHeadLeds(RUnitLed.ALL))
            link.send(Frames.ledOff(RUnitLed.ALL))
            while (isActive) {
                link.send(Frames.ledOn(bit)); delay(350)
                link.send(Frames.ledOff(bit)); delay(350)
            }
        }
    }

    private fun stopBlink() {
        blinkJob?.cancel()
        blinkJob = null
        fire(Frames.ledOff(RUnitLed.ALL), Frames.enableHeadLeds(0xFF))
    }

    fun requestFirmware() = fire(Frames.firmwareInfo())

    fun sendRaw(hex: String): Boolean {
        val bytes = hex.hexToBytesOrNull() ?: return false
        log("raw → ${bytes.toHex(" ")}")
        fire(bytes)
        return true
    }

    // ---------------- routines ----------------

    /**
     * The owner's saved routines. Before routines could be saved there was one text box; if what was in it isn't
     * a preset, it becomes the owner's first routine.
     */
    private fun loadRoutines(): RoutineBook {
        prefs.getString("routines", null)?.let { return RoutineBook.decode(it) }
        val old = prefs.getString("routine_text", null)
        var book = RoutineBook()
        if (old != null && old.isNotBlank() && old !in PRESET_ROUTINES.values) book = book.save(book.freeName("My routine"), old)
        prefs.edit { putString("routines", book.encode()); remove("routine_text") }
        return book
    }

    private fun setDraft(d: RoutineDraft) {
        _draft.value = d
        prefs.edit { putString("routine_open", d.source) }
    }

    /** Open a preset (as a copy to save under a new name) or one of the owner's routines in the editor. */
    fun openRoutine(name: String) { RoutineDraft.open(_routines.value, name)?.let(::setDraft) }

    fun newRoutine() = setDraft(RoutineDraft.new(_routines.value))

    fun setDraftText(t: String) { _draft.value = _draft.value.copy(text = t) }

    fun setDraftName(n: String) { _draft.value = _draft.value.copy(name = n.take(RoutineBook.MAX_NAME)) }

    /** Save the editor's routine; false (with a log line) if its name won't do. */
    fun saveDraft(): Boolean {
        val d = _draft.value
        val book = _routines.value
        d.nameProblem(book)?.let { log("Can't save: $it"); return false }
        val saved = book.save(d.name, d.text, d.replacing(book))
        _routines.value = saved
        prefs.edit { putString("routines", saved.encode()) }
        // a renamed routine keeps its key on the Droid screen
        d.replacing(book)?.let { old -> setDroidRoutines(_droidRoutines.value.map { if (it.equals(old.trim(), ignoreCase = true)) d.name.trim() else it }) }
        setDraft(RoutineDraft(d.name.trim(), d.text, d.name.trim()))
        log("Saved routine ${d.name.trim()}")
        return true
    }

    /** Delete the owner's routine open in the editor; presets can't be deleted. */
    fun deleteDraft() {
        val book = _routines.value
        val name = _draft.value.replacing(book) ?: return
        val left = book.delete(name)
        _routines.value = left
        prefs.edit { putString("routines", left.encode()) }
        pinRoutine(name, false)
        setDraft(left.saved.firstOrNull()?.let { RoutineDraft.open(left, it.name) } ?: RoutineDraft.new(left))
        log("Deleted routine $name")
    }

    private fun setDroidRoutines(names: List<String>) {
        if (names == _droidRoutines.value) return
        _droidRoutines.value = names
        prefs.edit { putString("droid_routines", names.joinToString("\n")) }
    }

    /** Give a preset or one of the owner's routines a key on the Droid screen, or take it away. */
    fun pinRoutine(name: String, on: Boolean) {
        val n = _routines.value.find(name)?.name ?: name.trim()
        val rest = _droidRoutines.value.filterNot { it.equals(n, ignoreCase = true) }
        setDroidRoutines(if (on) rest + n else rest)
    }

    /** Run a preset or saved routine once. */
    fun runSaved(name: String) {
        val r = _routines.value.find(name) ?: return
        runRoutine(r.name, r.text)
    }

    /** Run the editor's routine as it stands, saved or not. Start on a gamepad does this too. */
    fun testDraft() = _draft.value.let { runRoutine(it.name.trim().ifEmpty { "Routine" }, it.text) }

    fun runRoutine(name: String, text: String) {
        val result = RoutineParser.parse(text)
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

    fun startLocationBeacon(location: Int, reactMinutes: Int, minRssi: Int, flags: Boolean = false) {
        radio.startBeacon(Beacons.location(location, reactMinutes, minRssi), flags) { ok ->
            _beaconActive.value = if (ok) "Location $location" else null
            if (ok) log("Beaconing location $location (react every ${reactMinutes}m, -${minRssi}dBm)")
        }
    }

    fun startDroidBeacon(personality: Int, affiliation: Int, flags: Boolean = false) {
        radio.startBeacon(Beacons.droid(personality, affiliation), flags) { ok ->
            _beaconActive.value = if (ok) "Droid 0x%02x".format(personality) else null
            if (ok) log("Beaconing as droid personality 0x%02x".format(personality))
        }
    }

    fun stopBeacon() {
        radio.stopBeacon()
        _beaconActive.value = null
    }

    // ---------------- gamepad ----------------

    /**
     * The left stick drives. The right stick turns the dome, except in split mode, where it steers. Held
     * direction keys win over the stick, and the stick mustn't wipe them out on every motion event.
     */
    fun onGamepadSticks(lx: Float, ly: Float, rx: Float, ry: Float) {
        val split = _settings.value.mix == MixMode.SPLIT
        padStickX = if (split) rx else lx
        padStickY = -ly
        buttonDrive()
        padDome = if (split) 0f else rx
        domeFromKeysAndPad()
    }

    /** The triggers turn the dome in every mode: left trigger left, right trigger right. */
    fun onGamepadTriggers(l2: Float, r2: Float) {
        padTrigger = r2 - l2
        domeFromKeysAndPad()
    }

    private val _padBindings = MutableStateFlow(PadBindings.decode(prefs.getString("pad_bindings", null)))
    val padBindings: StateFlow<Map<PadButton, PadAction>> = _padBindings

    private val _padPressed = MutableStateFlow<PadButton?>(null)
    /** The gamepad button pressed last, so the Gamepad page can show which row it is. */
    val padPressed: StateFlow<PadButton?> = _padPressed

    fun bindPad(button: PadButton, action: PadAction) = savePadBindings(_padBindings.value + (button to action))
    fun resetPadBindings() = savePadBindings(PadBindings.DEFAULT)

    private fun savePadBindings(m: Map<PadButton, PadAction>) {
        _padBindings.value = m
        prefs.edit { putString("pad_bindings", PadBindings.encode(m)) }
    }

    /** A gamepad button went down or up. In Buttons mode the D-pad is the remote's direction keys, whatever it's bound to. */
    fun padKey(button: PadButton, down: Boolean) {
        if (down) _padPressed.value = button
        val drives = button.drives?.takeIf { _settings.value.mix == MixMode.BUTTONS }
        if (drives != null) { holdPad(drives, down); return }
        val action = _padBindings.value[button] ?: PadAction.NONE
        when (action) {
            PadAction.DOME_LEFT -> holdDome(-1, down)
            PadAction.DOME_RIGHT -> holdDome(1, down)
            PadAction.FORWARD, PadAction.BACK, PadAction.TURN_LEFT, PadAction.TURN_RIGHT -> holdPad(action.pad!!, down)
            else -> if (down) when (action) {
                PadAction.STOP -> emergencyStop()
                PadAction.PARK -> setParked(!isParked())
                PadAction.ACCESSORY -> fireAccessory()
                PadAction.CENTER_DOME -> centerDome()
                PadAction.NEXT_TRACK -> cycleTrack()
                PadAction.VOLUME_UP -> setVolume(_volume.value + 2)
                PadAction.VOLUME_DOWN -> setVolume(_volume.value - 2)
                PadAction.RUN_ROUTINE -> testDraft()
                PadAction.STOP_ROUTINE -> stopRoutine()
                else -> action.soundGroup?.let(::playRandom)
            }
        }
    }

    override fun onCleared() {
        radio.stopScan(); radio.stopBeacon(); link.disconnect()
    }
}
