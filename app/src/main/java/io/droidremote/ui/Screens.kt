package io.droidremote.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import io.droidremote.Pad
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.droidremote.DroidViewModel
import io.droidremote.MixMode
import io.droidremote.ClaimUi
import io.droidremote.BuildEdit
import io.droidremote.LightCheck
import io.droidremote.roster.DOME_LIGHT_BITS
import io.droidremote.roster.DomeLights
import io.droidremote.roster.LightSpot
import io.droidremote.roster.Accessory
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import io.droidremote.roster.SavedDroid
import androidx.activity.compose.BackHandler
import io.droidremote.ble.LinkState
import io.droidremote.protocol.DriveMix
import io.droidremote.protocol.AUDIO_GROUPS
import io.droidremote.protocol.Beacons
import io.droidremote.protocol.PERSONALITIES
import io.droidremote.protocol.PRESET_ROUTINES
import io.droidremote.protocol.RUnitLed
import io.droidremote.protocol.RoutineParser
import io.droidremote.protocol.SAFE_SCRIPTS
import kotlin.math.roundToInt
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import io.droidremote.art.ArtKey

private val TABS = listOf("Droids", "Drive", "Sounds", "Lights", "Routines", "Beacons", "Console", "Setup")

@Composable
fun App(vm: DroidViewModel, permissionsOk: Boolean, initialTab: Int = -1, requestPermissions: () -> Unit) {
    val roster by vm.roster.collectAsState()
    val claim by vm.claim.collectAsState()
    val buildEdit by vm.buildEdit.collectAsState()
    // New installs land on Droids to claim one; everyone else lands on Drive.
    var tab by rememberSaveable { mutableIntStateOf(if (initialTab >= 0) initialTab else if (roster.droids.isEmpty()) 0 else 1) }

    BackHandler(enabled = claim != null) { vm.claimBack() }
    val partArt by vm.drawingArt.collectAsState()
    val backdrop by vm.backdrop.collectAsState()
    BackHandler(enabled = claim == null && buildEdit != null) { vm.editBuildCancel() }

    CompositionLocalProvider(LocalPartArt provides partArt.takeIf { !it.isEmpty }, LocalBackdrop provides backdrop) {
    Box(Modifier.fillMaxSize().background(Batuu.Stone).grit()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val c = claim
            if (c != null) {
                ClaimRoute(vm, c)
                return@Column
            }
            val e = buildEdit
            if (e != null) {
                BuildEditRoute(vm, e)
                return@Column
            }
            TopBar(vm, onConnect = {
                when {
                    !permissionsOk -> requestPermissions()
                    roster.active != null -> vm.connectActive()
                    else -> vm.beginClaim()
                }
            })
            if (!permissionsOk) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).plate(Batuu.Panel).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Bluetooth and location access are needed to find the droid and drive it.",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Batuu.Canvas,
                    )
                    Spacer(Modifier.width(8.dp))
                    PlateButton("Allow", requestPermissions, tone = Tone.Ochre)
                }
            }
            TabRail(tab) { tab = it }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> DroidsTab(vm, permissionsOk, requestPermissions)
                    1 -> DriveTab(vm)
                    2 -> SoundTab(vm)
                    3 -> LightsTab(vm)
                    4 -> RoutinesTab(vm)
                    5 -> BeaconsTab(vm)
                    6 -> ConsoleTab(vm)
                    7 -> SetupTab(vm)
                }
            }
        }
    }
    }
}

@Composable
private fun ClaimRoute(vm: DroidViewModel, c: ClaimUi) {
    val found by vm.found.collectAsState()
    val scanning by vm.scanning.collectAsState()
    val link by vm.linkState.collectAsState()
    val roster by vm.roster.collectAsState()
    val blips = found.map { f ->
        Blip(
            address = f.address,
            label = f.advert?.personalityName ?: "Droid",
            detail = f.advert?.let { a -> if (a.pairedWithRemote) "${a.affiliationName}, paired to its remote" else a.affiliationName } ?: "",
            rssi = f.rssi,
            claimedName = roster.find(f.address)?.name,
        )
    }
    val view = ClaimView(
        step = c.step,
        title = c.target?.advert?.personalityName ?: "Droid",
        detail = c.target?.advert?.affiliationName ?: "",
        name = c.name,
        boltSeated = c.boltSeated,
        build = c.build,
        buildSkipped = c.buildSkipped,
        personality = c.target?.advert?.personality ?: 0,
    )
    ClaimScreen(
        view, blips, scanning, link,
        ClaimActions(
            pick = { addr -> found.firstOrNull { it.address == addr }?.let(vm::claimPick) },
            chirp = vm::claimChirp, flash = vm::claimFlash,
            confirm = vm::claimConfirm, reject = vm::claimReject, retryLink = vm::claimRetryLink,
            boltSeated = vm::claimBoltSeated, setName = vm::claimSetName, suggestName = vm::claimSuggestName,
            save = vm::claimSave, back = vm::claimBack, cancel = vm::claimCancel,
            rescan = { vm.startScan(continuous = true) },
            setBuild = vm::claimSetBuild, buildDone = vm::claimBuildDone, skipBuild = vm::claimSkipBuild,
        ),
    )
}

@Composable
private fun BuildEditRoute(vm: DroidViewModel, e: BuildEdit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Build sheet", style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas)
                Text(e.name, style = MaterialTheme.typography.bodyMedium, color = Batuu.Dust, maxLines = 1)
            }
            PlateButton("Cancel", vm::editBuildCancel)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Batuu.Edge.copy(alpha = 0.6f)))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            BuildStage(e.build, vm::editBuildChange, e.name) {
                PlateButton("Save build", vm::editBuildSave, Modifier.fillMaxWidth(), tone = Tone.Ochre, center = true)
            }
        }
    }
}

@Composable
private fun TopBar(vm: DroidViewModel, onConnect: () -> Unit) {
    val state by vm.linkState.collectAsState()
    val name by vm.connectedName.collectAsState()
    val roster by vm.roster.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Droid Repo", style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lamp(
                    lit = state != LinkState.DISCONNECTED,
                    color = if (state == LinkState.READY) Batuu.Verdigris else Batuu.Ochre,
                    size = 8.dp,
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    when (state) {
                        LinkState.DISCONNECTED -> roster.active?.let { "${it.name}, not connected${if (it.parked) ", parked" else ""}" } ?: "No droid claimed yet"
                        LinkState.CONNECTING -> "Connecting to ${name ?: "droid"}"
                        LinkState.HANDSHAKING -> "Pairing with ${name ?: "droid"}"
                        LinkState.READY -> (name ?: "Connected") + if (roster.active?.parked == true) ", parked" else ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state == LinkState.READY) Batuu.Verdigris else Batuu.Dust,
                    maxLines = 1,
                )
            }
        }
        when {
            state != LinkState.DISCONNECTED -> PlateButton("Disconnect", { vm.disconnect() })
            roster.active != null -> PlateButton("Connect", onConnect, tone = Tone.Ochre)
            else -> PlateButton("Claim a droid", onConnect, tone = Tone.Ochre)
        }
    }
}

@Composable
private fun TabRail(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TABS.forEachIndexed { i, t ->
            val on = i == selected
            KeyCap(
                { onSelect(i) },
                Modifier.semantics { stateDescription = if (on) "selected" else "" },
                tone = if (on) Tone.Bone else Tone.Metal, latched = on, role = Role.Tab,
                contentAlignment = Alignment.Center, minHeight = 40.dp,
                padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(t, style = MaterialTheme.typography.titleMedium, color = if (on) Tone.Bone.text else Batuu.Dust)
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Batuu.Edge.copy(alpha = 0.6f)))
}

// ---------------------------------------------------------------- Droids

@Composable
private fun DroidsTab(vm: DroidViewModel, permissionsOk: Boolean, requestPermissions: () -> Unit) {
    val roster by vm.roster.collectAsState()
    val found by vm.found.collectAsState()
    val scanning by vm.scanning.collectAsState()
    val state by vm.linkState.collectAsState()
    var renaming by remember { mutableStateOf<SavedDroid?>(null) }
    var releasing by remember { mutableStateOf<SavedDroid?>(null) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val nearby = found.map { it.address.uppercase() }.toSet()
    val claim = { if (permissionsOk) vm.beginClaim() else requestPermissions() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
        item {
            PlateButton("Claim a droid", claim, Modifier.fillMaxWidth(), tone = Tone.Ochre, style = MaterialTheme.typography.titleLarge, center = true)
            if (roster.droids.isEmpty()) {
                Spacer(Modifier.height(14.dp))
                Hint("No droids yet. Claim one to start driving: the scanner finds it, you fit a restraining bolt, and it joins your lot.")
            } else {
                Row(Modifier.padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Hint("Tap a droid to select it. Setup edits the selected droid's calibration.", Modifier.weight(1f))
                    PlateButton(if (scanning) "Listening" else "Who's nearby?", { if (permissionsOk) vm.startScan() else requestPermissions() }, enabled = !scanning)
                }
            }
        }
        items(roster.droids.sortedByDescending { it.lastConnectedAt }, key = { it.address }) { d ->
            val active = roster.activeAddress == d.address
            val connected = active && state == LinkState.READY
            val linking = active && (state == LinkState.CONNECTING || state == LinkState.HANDSHAKING)
            val inRange = d.address.uppercase() in nearby
            Column(
                Modifier.fillMaxWidth().padding(vertical = 5.dp)
                    .plate(if (active) Batuu.PanelHi else Batuu.Panel, 10.dp, outline = if (active) Batuu.Verdigris.copy(alpha = 0.7f) else null)
                    .clickable(role = Role.Button) {
                        // Switching the active droid while linked would drop the link, so only do it when idle.
                        if (state == LinkState.DISCONNECTED) vm.selectDroid(d.address)
                        expanded = if (expanded == d.address) null else d.address
                    }
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Lamp(connected || linking || inRange, if (connected) Batuu.Verdigris else Batuu.Ochre, 7.dp)
                    Spacer(Modifier.width(8.dp))
                    d.build?.let { b ->
                        DroidFigure(b, Modifier.height(58.dp), description = "Drawing of ${d.name}")
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(d.name, style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas)
                        val kind = droidKind(d)
                        val status = when {
                            connected -> "Connected"
                            linking -> "Connecting"
                            inRange -> "In range"
                            else -> null
                        }
                        Text(
                            listOfNotNull(kind.ifBlank { null }, status).joinToString(". "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (connected) Batuu.Verdigris else Batuu.Dust,
                        )
                    }
                    when {
                        connected || linking -> PlateButton("Disconnect", { vm.disconnect() })
                        else -> PlateButton("Connect", {
                            if (!permissionsOk) requestPermissions() else { vm.selectDroid(d.address); vm.connectActive() }
                        }, tone = if (active) Tone.Ochre else Tone.Metal)
                    }
                }
                if (expanded == d.address) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Start power ${d.calibration.driveStart} drive, ${d.calibration.domeStart} dome. Volume ${d.calibration.volume}.",
                        style = MaterialTheme.typography.bodySmall, color = Batuu.Dust,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlateButton("Rename", { renaming = d })
                        PlateButton(if (d.build == null) "Fill in its build" else "Edit build", { vm.editBuild(d.address) })
                        PlateButton("Release", { releasing = d }, tone = Tone.Oxide)
                    }
                }
            }
        }
    }

    renaming?.let { d ->
        var text by remember(d.address) { mutableStateOf(d.name) }
        Dialog(onDismissRequest = { renaming = null }) {
            Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 14.dp, rivets = true).padding(20.dp)) {
                Text("Rename ${d.name}", style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(24) }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Batuu.Canvas),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(), colors = fieldColors(), shape = MaterialTheme.shapes.small,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlateButton("Save name", { vm.renameDroid(d.address, text); renaming = null }, tone = Tone.Ochre, enabled = text.isNotBlank())
                    PlateButton("Cancel", { renaming = null })
                }
            }
        }
    }

    releasing?.let { d ->
        Dialog(onDismissRequest = { releasing = null }) {
            Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 14.dp, rivets = true).padding(20.dp)) {
                Text("Release ${d.name}?", style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas)
                Spacer(Modifier.height(6.dp))
                Hint("Its calibration is deleted. You can claim it again later.")
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlateButton("Release", { vm.releaseDroid(d.address); releasing = null; expanded = null }, tone = Tone.Oxide)
                    PlateButton("Keep it", { releasing = null })
                }
            }
        }
    }
}

/** "C-series, Blue chip, Resistance": the line from the build sheet, the chip only when it isn't the line's own. */
private fun droidKind(d: SavedDroid): String {
    val lineOfChip = DroidLine.fromPersonality(d.personality)
    val chip = PERSONALITIES[d.personality]
    return listOfNotNull(
        d.build?.line?.label ?: lineOfChip?.label,
        chip?.takeIf { lineOfChip == null }?.let { "$it chip" },
        d.affiliation.takeIf { it >= 0 }?.let { affiliationName(it) },
    ).joinToString(", ")
}

private fun affiliationName(a: Int) = when (a) {
    in 0..3 -> "Scoundrel"
    in 4..7 -> "Resistance"
    in 8..11 -> "First Order"
    else -> "Unaligned"
}

// ---------------------------------------------------------------- Drive

@Composable
private fun DriveTab(vm: DroidViewModel) {
    val settings by vm.settings.collectAsState()
    val mix = settings.mix
    val domeStick = mix.domeOnOwnStick
    val roster by vm.roster.collectAsState()
    val parked = roster.active?.parked == true
    // the rings on the drive sticks show where they start to drive; the dome stick keeps the plain deadzone
    val dz = DriveMix.shownDeadzone(settings.deadzone, settings.digitalDrive)
    val domeDz = settings.deadzone
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        val landscape = maxWidth > maxHeight
        val left: @Composable (Modifier) -> Unit = { m ->
            when (mix) {
                MixMode.ARCADE -> LabeledDial(m, "Drive", landscape) { dm -> Joystick(dm, StickAxes.BOTH, "Drive", dz, parked) { x, y -> vm.setArcade(x, y) } }
                MixMode.SPLIT -> LabeledDial(m, "Forward / back", landscape) { dm -> Joystick(dm, StickAxes.Y_ONLY, "Forward and back", dz, parked) { _, y -> vm.setSplit(y, null) } }
                MixMode.TANK -> LabeledDial(m, "Left wheel", landscape) { dm -> Joystick(dm, StickAxes.Y_ONLY, "Left wheel", dz, parked) { _, y -> vm.setTank(y, null) } }
                MixMode.BUTTONS -> LabeledDial(m, "Drive", landscape) { dm -> DirectionKeys(dm, vm, parked) }
            }
        }
        val right: @Composable (Modifier) -> Unit = { m ->
            when (mix) {
                MixMode.ARCADE -> LabeledDial(m, "Dome", landscape) { dm -> Joystick(dm, StickAxes.X_ONLY, "Dome", domeDz) { x, _ -> vm.setDome(x) } }
                MixMode.SPLIT -> LabeledDial(m, "Steer", landscape) { dm -> Joystick(dm, StickAxes.X_ONLY, "Steer", dz, parked) { x, _ -> vm.setSplit(null, x) } }
                MixMode.TANK -> LabeledDial(m, "Right wheel", landscape) { dm -> Joystick(dm, StickAxes.Y_ONLY, "Right wheel", dz, parked) { _, y -> vm.setTank(null, y) } }
                MixMode.BUTTONS -> LabeledDial(m, "Dome and accessory", landscape) { dm -> RemoteKeys(dm, vm) }
            }
        }
        if (landscape) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                left(Modifier.weight(1f))
                DriveControls(vm, Modifier.weight(1.1f).fillMaxHeight().padding(horizontal = 14.dp), domeStick)
                right(Modifier.weight(1f))
            }
        } else if (domeStick) {
            // Portrait, split or tank: the dome stick lives in the controls, so they fill the top and the drive sticks sit at the bottom.
            Column(Modifier.fillMaxSize()) {
                DriveControls(vm, Modifier.weight(1f).fillMaxWidth(), domeStick)
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    left(Modifier.weight(1f))
                    Spacer(Modifier.width(14.dp))
                    right(Modifier.weight(1f))
                }
            }
        } else {
            // Portrait, one stick: sticks right under the controls, spare room below. The sticks are measured
            // first, so on a short screen the controls scroll rather than push them off.
            Column(Modifier.fillMaxSize()) {
                DriveControls(vm, Modifier.weight(1f, fill = false).fillMaxWidth(), domeStick)
                Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    left(Modifier.weight(1f))
                    Spacer(Modifier.width(14.dp))
                    right(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Button mode's drive keys, a cross like the remote's: hold one to drive, two at once to arc (forward and
 * left). They drive at the remote's fixed speeds. Parked, they stay but the wheels don't turn.
 */
@Composable
internal fun DirectionKeys(modifier: Modifier, vm: DroidViewModel, parked: Boolean) {
    val pads by vm.pads.collectAsState()
    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val cell = minOf(maxWidth, maxHeight) / 3
        val gap = 4.dp
        @Composable
        fun key(p: Pad, symbol: String, name: String, col: Int, row: Int) = HoldPlate(
            symbol, p in pads,
            Modifier.offset(cell * col, cell * row).size(cell).padding(gap),
            keyHeight = cell - gap * 2,
            description = if (parked) "$name, locked while parked" else name,
            onPress = { vm.holdPad(p, true) }, onRelease = { vm.holdPad(p, false) },
        )
        key(Pad.FORWARD, "▲", "Forward", 1, 0)
        key(Pad.LEFT, "◀", "Turn left", 0, 1)
        key(Pad.RIGHT, "▶", "Turn right", 2, 1)
        key(Pad.BACK, "▼", "Back", 1, 2)
        Box(Modifier.offset(cell, cell).size(cell), contentAlignment = Alignment.Center) {
            if (parked) Text("Parked", style = MaterialTheme.typography.labelMedium, color = Batuu.OxideHi)
            else Lamp(pads.isNotEmpty(), Batuu.Ochre, 10.dp)
        }
    }
}

/** Button mode's other keys, like the remote's: turn the dome while held, play a sound, fire the accessory. */
@Composable
internal fun RemoteKeys(modifier: Modifier, vm: DroidViewModel) {
    val roster by vm.roster.collectAsState()
    val group = remember(roster) { vm.accessoryGroup() }
    var domeHeld by remember { mutableStateOf(0) }
    Column(modifier.aspectRatio(1f), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoldPlate(
                "◀ Dome", domeHeld < 0, Modifier.weight(1f), keyHeight = 64.dp, description = "Turn dome left",
                onPress = { domeHeld = -1; vm.holdDome(-1, true) }, onRelease = { domeHeld = 0; vm.holdDome(-1, false) },
            )
            HoldPlate(
                "Dome ▶", domeHeld > 0, Modifier.weight(1f), keyHeight = 64.dp, description = "Turn dome right",
                onPress = { domeHeld = 1; vm.holdDome(1, true) }, onRelease = { domeHeld = 0; vm.holdDome(1, false) },
            )
        }
        PlateButton("Sound", { vm.playRandom(1) }, Modifier.fillMaxWidth(), center = true)
        PlateButton(
            when (group) { 12 -> "Fire jets"; 11 -> "Fire blasters"; else -> "No accessory" },
            vm::fireAccessory, Modifier.fillMaxWidth(), tone = Tone.Ochre, enabled = group != null, center = true,
        )
    }
}

@Composable
private fun LabeledDial(modifier: Modifier, label: String, landscape: Boolean, dial: @Composable (Modifier) -> Unit) {
    if (landscape) {
        // Height is the scarce dimension sideways: size the dial to it.
        Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                dial(Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            dial(Modifier.fillMaxWidth())
            Text(label, style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriveControls(vm: DroidViewModel, modifier: Modifier, domeStick: Boolean) {
    val settings by vm.settings.collectAsState()
    val routine by vm.routineRunning.collectAsState()
    Column(modifier.verticalScroll(rememberScrollState())) {
        val roster by vm.roster.collectAsState()
        val active = roster.active
        val parked = active?.parked == true
        Row(verticalAlignment = Alignment.CenterVertically) {
            StopPlate(if (routine != null) "Stop $routine" else "Stop", { vm.emergencyStop() }, Modifier.weight(1f))
            if (active != null) {
                Spacer(Modifier.width(10.dp))
                Lamp(parked, Batuu.Ochre, 8.dp, Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.width(6.dp))
                KeyCap(
                    { vm.setParked(!parked) },
                    Modifier.semantics { stateDescription = if (parked) "on" else "off" },
                    tone = Tone.Metal, latched = parked, role = Role.Switch, contentAlignment = Alignment.Center, minHeight = 64.dp,
                ) {
                    Text("Parked", style = MaterialTheme.typography.labelLarge, color = if (parked) Batuu.Canvas else Batuu.Dust)
                }
            }
        }
        if (parked) Hint("Wheels locked so it stays put. The dome, sounds and lights still work.", Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(6.dp))
        if (domeStick) {
            Text("Dome", style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
            Joystick(Modifier.widthIn(max = 150.dp).align(Alignment.CenterHorizontally), StickAxes.X_ONLY, "Dome", settings.deadzone) { x, _ ->
                vm.setDome(x)
            }
        }
        Gauge(
            "Top speed", settings.maxPower, 0f..1f, "${(settings.maxPower * 100).roundToInt()}%",
            hint = "Applies to the sticks and to routines. 0% is start power, the slowest it will move.",
        ) { v ->
            vm.updateSettings { it.copy(maxPower = v) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Center dome", { vm.centerDome() })
            PlateButton("Chatter", { vm.playRandom(1) }, tone = Tone.Bone)
            PlateButton("Happy", { vm.playRandom(2) }, tone = Tone.Bone)
            PlateButton("Scared", { vm.playRandom(7) }, tone = Tone.Bone)
            PlateButton("Alert", { vm.playRandom(5) }, tone = Tone.Bone)
        }
        Spacer(Modifier.height(10.dp))
        // two by two: four names don't fit in one row on a phone
        ChoiceGrid(
            listOf(MixMode.ARCADE to "One stick", MixMode.SPLIT to "Split", MixMode.TANK to "Tank", MixMode.BUTTONS to "Buttons"),
            settings.mix, { m -> vm.updateSettings { it.copy(mix = m) } }, columns = 2, modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------- Sounds

@Composable
private fun SoundTab(vm: DroidViewModel) {
    val volume by vm.volume.collectAsState()
    val silent by vm.silentTracks.collectAsState()
    val roster by vm.roster.collectAsState()
    val chip = roster.active?.personality
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
        item {
            Hint(
                "How many tracks each group holds depends on the droid's personality chip, and a track the chip doesn't have " +
                    "plays nothing. Nobody has published the counts, so press and hold a track that stays silent to grey it out " +
                    "for this chip.",
                Modifier.padding(bottom = 8.dp),
            )
            Gauge(
                "Volume", volume.toFloat(), 0f..31f, "$volume", steps = 30,
                hint = "The droid can't report its volume, so this shows the last value you set.",
            ) { vm.setVolume(it.roundToInt()) }
            PlateButton("Next track in the last group played", { vm.cycleTrack() }, Modifier.fillMaxWidth(), center = true)
            Spacer(Modifier.height(8.dp))
        }
        items(AUDIO_GROUPS) { (group, label) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$group", Modifier.width(40.dp), style = MaterialTheme.typography.headlineSmall, color = Batuu.Ochre)
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
                    PlateButton("Random", { vm.playRandom(group) })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..6).forEach { t ->
                        val quiet = chip != null && silent.isSilent(chip, group, t)
                        PlateButton(
                            "$t", { vm.playTrack(group, t) },
                            Modifier.weight(1f).semantics { stateDescription = if (quiet) "silent on this chip" else "" },
                            tone = if (quiet) Tone.Metal else Tone.Bone, center = true, padding = PaddingValues(vertical = 8.dp),
                            textColor = if (quiet) Batuu.Dust.copy(alpha = 0.6f) else null,
                            onLongClick = if (chip != null) ({ vm.toggleSilent(group, t) }) else null,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Lights

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LightsTab(vm: DroidViewModel) {
    val on by vm.ledsOn.collectAsState()
    val roster by vm.roster.collectAsState()
    val active = roster.active
    val build = active?.buildOrGuess ?: DroidBuild()
    val checks by vm.domeLights.collectAsState()
    val check by vm.lightCheck.collectAsState()
    val link by vm.linkState.collectAsState()
    val acc = listOf(RUnitLed.ACCESSORY_LEFT to "Left", RUnitLed.ACCESSORY_RIGHT to "Right")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        DroidStage(
            build, Modifier.fillMaxWidth().height(324.dp).plate(Batuu.StoneDeep, 12.dp), figure = Modifier.padding(vertical = 12.dp).height(300.dp),
            description = "Drawing of ${active?.name ?: "the droid"}. Its parts are buttons; use the actions to turn the dome or play a sound.",
            lit = on,
        ) { z ->
            when (z) {
                DroidZone.DOME_LEFT -> vm.nudgeDome(-1)
                DroidZone.DOME_RIGHT -> vm.nudgeDome(1)
                DroidZone.BODY -> vm.playRandom(1)
                else -> z.ledMask?.let(vm::toggleLed)
            }
        }
        Hint(
            buildString {
                append("Tap either side of the dome to turn it, or the body for a sound.")
                if (Accessory.JETS in build.accessories || Accessory.BLASTERS in build.accessories) append(" Tap the jets or blasters to light them.")
            },
            Modifier.padding(top = 8.dp),
        )
        if (active != null && active.build == null) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Hint("This drawing is a guess from its personality chip.", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PlateButton("Fill in its build", { vm.editBuild(active.address) })
            }
        }
        Hint("Switching a light takes it out of the droid's own animation. Auto hands them all back.", Modifier.padding(top = 6.dp))
        Heading("Dome")
        val c = check
        if (c != null) {
            LightCheckPanel(c, vm)
        } else {
            val dome = build.domeStyle
            val checked = build.line.astromech && dome in checks
            // Each light where the check saw it, left to right; lights the dome doesn't show are left off.
            val spots = if (build.line.astromech) DomeLights.spots(dome, checks) else DOME_LIGHT_BITS.associateWith { LightSpot.MID }
            val shown = DOME_LIGHT_BITS.filter { spots[it] != LightSpot.NONE }.sortedBy { spots[it]!!.ordinal }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEach { bit ->
                    val spot = spots.getValue(bit)
                    // two lights the owner saw in the same spot get their bit number to tell them apart
                    val label = when {
                        !build.line.astromech -> "Bit $bit"
                        shown.count { spots[it] == spot } > 1 -> "${spot.label} ($bit)"
                        else -> spot.label
                    }
                    LampToggle(label, on and bit != 0, Modifier.weight(1f)) { vm.toggleLed(bit) }
                }
                repeat(3 - shown.size) { Spacer(Modifier.weight(1f)) }
            }
            if (build.line.astromech) {
                Hint(
                    if (checked) "Checked on ${dome.label} domes."
                    else "Not checked on ${dome.label} domes yet, so these are a guess. The check blinks each light and asks where you see it.",
                    Modifier.padding(top = 6.dp),
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlateButton(if (checked) "Check again" else "Check this dome's lights", vm::startLightCheck, enabled = link == LinkState.READY, tone = if (checked) Tone.Metal else Tone.Ochre)
                    if (checked) PlateButton("Forget", { vm.forgetDomeLights(dome) })
                }
                if (link != LinkState.READY) Hint("Connect to run the check.", Modifier.padding(top = 4.dp))
            } else {
                Hint("Which lights a BB's head shows isn't known, so all three bits are here.", Modifier.padding(top = 6.dp))
            }
        }
        Heading("Accessory port")
        Hint("Only lights with a blaster or thruster plugged in.")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            acc.forEach { (mask, label) -> LampToggle(label, on and mask != 0, Modifier.weight(1f)) { vm.toggleLed(mask) } }
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        SwitchRow("All lights", on and RUnitLed.ALL == RUnitLed.ALL, "Every dome and accessory light") { all ->
            if (all) vm.toggleLed(RUnitLed.ALL and on.inv()) else if (on != 0) vm.toggleLed(on)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Auto", { vm.ledsAuto() }, tone = Tone.Ochre)
            PlateButton("Freeze animation", { vm.allLedsManual() })
        }
        Heading("Unmapped bits")
        Hint("The light map comes from one community library, and not every dome has every light. If one does nothing, try these and watch the droid.")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(32, 64, 128).forEach { bit -> LampToggle("Bit $bit", on and bit != 0, Modifier.weight(1f)) { vm.toggleLed(bit) } }
        }
    }
}

/** One light at a time: it blinks on the droid, and the owner says where. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LightCheckPanel(c: LightCheck, vm: DroidViewModel) {
    Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 10.dp, outline = Batuu.Ochre.copy(alpha = 0.6f)).padding(12.dp)) {
        if (!c.done) {
            Text("Light ${c.step + 1} of ${DOME_LIGHT_BITS.size}", style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
            Text("Where is a light blinking on the dome?", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
            Hint("Only this one is blinking. Look from the front.")
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(LightSpot.LEFT, LightSpot.MID, LightSpot.RIGHT).forEach { s ->
                    PlateButton(s.label, { vm.answerLightCheck(s) }, tone = Tone.Bone)
                }
                PlateButton("Nothing", { vm.answerLightCheck(LightSpot.NONE) })
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c.step > 0) PlateButton("Back", vm::lightCheckBack)
                PlateButton("Cancel", vm::cancelLightCheck)
            }
        } else {
            Text("What the ${c.dome.label} dome shows", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
            Spacer(Modifier.height(6.dp))
            DOME_LIGHT_BITS.forEachIndexed { i, bit ->
                val spot = c.answers[bit] ?: LightSpot.NONE
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Lamp(spot != LightSpot.NONE, Batuu.Ochre, 6.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Light ${i + 1}", Modifier.width(70.dp), style = MaterialTheme.typography.bodyMedium, color = Batuu.Canvas)
                    Text(if (spot == LightSpot.NONE) "Not visible" else spot.label, style = MaterialTheme.typography.bodyMedium, color = Batuu.Dust)
                }
            }
            Hint("Saving applies to every ${c.dome.label} dome, on any droid.", Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlateButton("Save", vm::saveLightCheck, tone = Tone.Ochre)
                PlateButton("Start over", vm::startLightCheck)
                PlateButton("Cancel", vm::cancelLightCheck)
            }
        }
    }
}

@Composable
private fun LampToggle(label: String, lit: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // The lamp sits beside its key, as on every other latching key in the app.
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Lamp(lit, Batuu.Ochre, 8.dp, Modifier.padding(bottom = 6.dp))
        Spacer(Modifier.width(6.dp))
        KeyCap(
            onClick, Modifier.weight(1f).semantics { stateDescription = if (lit) "on" else "off" },
            tone = Tone.Metal, latched = lit, role = Role.Switch, contentAlignment = Alignment.Center,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (lit) Batuu.Canvas else Batuu.Dust, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- Routines

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutinesTab(vm: DroidViewModel) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Selector(listOf(false to "Run", true to "Edit"), editing, { editing = it })
        Spacer(Modifier.height(10.dp))
        if (editing) RoutineEditor(vm) else RoutineRunner(vm)
    }
}

/** Run view: every routine as a row; Run plays it once. The droid's own reactions follow. */
@Composable
internal fun RoutineRunner(vm: DroidViewModel) {
    val book by vm.routines.collectAsState()
    val running by vm.routineRunning.collectAsState()
    Hint("Tap Run to play a routine once. Write your own, or change a copy of a preset, in Edit.")
    Spacer(Modifier.height(8.dp))
    PlateButton("Stop", { vm.stopRoutine() }, Modifier.fillMaxWidth(), tone = Tone.Oxide, enabled = running != null, center = true)
    Spacer(Modifier.height(8.dp))
    Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 10.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
        book.all.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Batuu.Edge.copy(alpha = 0.5f)))
            val parsed = remember(r.text) { RoutineParser.parse(r.text) }
            val on = running == r.name
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Lamp(on, Batuu.Ochre, 7.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.bodyLarge, color = Batuu.Canvas)
                    Text(
                        buildString {
                            append(if (book.isPreset(r.name)) "Preset" else "Yours")
                            if (parsed.ok) append(", about ${"%.0f".format(RoutineParser.duration(parsed.steps) / 1000.0)} s")
                            else append(", has errors: fix it in Edit")
                        },
                        style = MaterialTheme.typography.bodySmall, color = if (parsed.ok) Batuu.Dust else Batuu.OxideHi,
                    )
                }
                Spacer(Modifier.width(8.dp))
                PlateButton(if (on) "Running" else "Run", { vm.runSaved(r.name) }, tone = Tone.Ochre, enabled = parsed.ok && running == null, center = true)
            }
        }
    }
    StoredScripts(vm)
}

/** Edit view: pick a routine, change it, test it as it stands, save it. Presets save as your own copy. */
@Composable
internal fun RoutineEditor(vm: DroidViewModel) {
    val book by vm.routines.collectAsState()
    val draft by vm.draft.collectAsState()
    val running by vm.routineRunning.collectAsState()
    val parsed = remember(draft.text) { RoutineParser.parse(draft.text) }
    val fromPreset = draft.source?.let(book::isPreset) == true
    val nameProblem = draft.nameProblem(book)
    val dirty = draft.dirty(book)
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember(draft.source) { mutableStateOf(false) }

    val NEW = "\u0000new"
    Dropdown(
        listOf(
            DropdownSection("Yours", book.saved.map { it.name to it.name } + (NEW to "New routine")),
            DropdownSection("Presets", PRESET_ROUTINES.keys.map { it to it }),
        ),
        selected = draft.source,
        onSelect = { if (it == NEW) vm.newRoutine() else vm.openRoutine(it) },
        label = "Routine",
        placeholder = "New routine",
    )
    if (fromPreset) Hint("Presets stay as they ship. Saving makes this your own copy.", Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = draft.name,
        onValueChange = vm::setDraftName,
        label = { Text("Name") },
        singleLine = true,
        isError = nameProblem != null && dirty,
        supportingText = if (nameProblem != null && dirty) ({ Text(nameProblem) }) else null,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Batuu.Canvas),
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors(),
        shape = MaterialTheme.shapes.medium,
    )
    Spacer(Modifier.height(6.dp))
    OutlinedTextField(
        value = draft.text,
        onValueChange = vm::setDraftText,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = Batuu.Canvas),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().height(260.dp),
        colors = fieldColors(),
        shape = MaterialTheme.shapes.medium,
    )
    Spacer(Modifier.height(4.dp))
    if (parsed.ok) {
        Text(
            "${parsed.steps.size} steps, about ${"%.1f".format(RoutineParser.duration(parsed.steps) / 1000.0)} s" + when {
                dirty -> ". Not saved."
                fromPreset -> ". As the preset ships."
                else -> ". Saved."
            },
            style = MaterialTheme.typography.bodyMedium, color = if (dirty) Batuu.Ochre else Batuu.Dust,
        )
    } else {
        parsed.errors.take(4).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Batuu.OxideHi) }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlateButton("Test", { vm.testDraft() }, Modifier.weight(1f), tone = Tone.Ochre, enabled = parsed.ok && running == null, center = true)
        PlateButton("Stop", { vm.stopRoutine() }, Modifier.weight(1f), tone = Tone.Oxide, enabled = running != null, center = true)
        PlateButton("Save", { vm.saveDraft() }, Modifier.weight(1f), enabled = dirty && nameProblem == null, center = true)
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val mine = draft.replacing(book) != null
        PlateButton(
            if (confirmDelete) "Delete for good" else "Delete", { if (confirmDelete) vm.deleteDraft() else confirmDelete = true },
            Modifier.weight(1f), tone = if (confirmDelete) Tone.Oxide else Tone.Metal, enabled = mine, center = true,
        )
        PlateButton(if (showHelp) "Hide help" else "Commands", { showHelp = !showHelp }, Modifier.weight(1f), center = true)
    }
    if (showHelp) {
        Text(
            ROUTINE_HELP,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = Batuu.Canvas,
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth().plate(Batuu.StoneDeep, 8.dp).padding(12.dp),
        )
    }
    Hint("Start on a gamepad runs the routine open here, saved or not.", Modifier.padding(top = 10.dp))
}

/**
 * The droid's built-in reactions, as a list: lamp, name, what the owner has seen it do, and a Play key.
 * They run inside the droid, so the app can't tell in advance whether one rolls the wheels. It asks,
 * in the reaction's own row, after it plays unparked; only those seen to stay put play while parked.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoredScripts(vm: DroidViewModel) {
    val roster by vm.roster.collectAsState()
    val ask by vm.scriptAsk.collectAsState()
    val active = roster.active
    val parked = active?.parked == true
    val seen = active?.scriptMoves.orEmpty()
    Heading("Stored on the droid")
    Hint(
        if (parked) "Parked, so only reactions seen to stay put can play. Routines that only turn the dome and play sounds, like Shelf chatter, work too."
        else "The droid's own reactions, the same ones it plays near beacons in the park. After one plays, say whether the wheels moved.",
    )
    Spacer(Modifier.height(8.dp))
    Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 10.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
        SAFE_SCRIPTS.forEachIndexed { i, (id, label) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Batuu.Edge.copy(alpha = 0.5f)))
            // the connect chirp plays on every connect, so it counts as staying put unless marked otherwise
            val moves = seen[id] ?: if (id == 0x11) false else null
            val playable = !parked || moves == false
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Lamp(moves != null, if (moves == false) Batuu.Verdigris else Batuu.Oxide, 7.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = if (playable) Batuu.Canvas else Batuu.Dust)
                    Text(
                        when {
                            moves == false -> "Stays put"
                            parked -> if (moves == true) "Moves the wheels, held while parked" else "Not checked, held while parked"
                            moves == true -> "Moves the wheels"
                            else -> "Not checked yet"
                        },
                        style = MaterialTheme.typography.bodySmall, color = Batuu.Dust,
                    )
                }
                Spacer(Modifier.width(8.dp))
                PlateButton("Play", { vm.runScript(id) }, enabled = playable, center = true)
            }
            if (ask == id && !parked) {
                Column(Modifier.fillMaxWidth().padding(start = 17.dp, bottom = 10.dp)) {
                    Text("Did the wheels move?", style = MaterialTheme.typography.titleSmall, color = Batuu.Ochre)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlateButton("Stayed put", { vm.markScript(id, false) }, Modifier.weight(1f), tone = Tone.Bone, center = true)
                        PlateButton("Moved", { vm.markScript(id, true) }, Modifier.weight(1f), tone = Tone.Bone, center = true)
                        PlateButton("Not sure", vm::dismissScriptAsk, Modifier.weight(1f), center = true)
                    }
                }
            }
        }
    }
    if (seen.isNotEmpty()) {
        PlateButton("Forget answers", { seen.keys.forEach { vm.markScript(it, null) } }, Modifier.padding(top = 8.dp))
    }
}

private val ROUTINE_HELP = """
forward <speed> <ms>     back <speed> <ms>
spin left|right <speed> <ms>
drive <left> <right> <ms>   speeds -255..255
dome left|right <speed> <ms>
dome center
sound <group 1-12> [track]  no track = random
volume <0-31>
led on|off <mask|all>       1 2 4 dome, 8 16 port
leds auto|manual [mask]
script <id>                 13 is blocked
wait <ms>    stop    raw <hex>
loop <n> ... end
# comments

Routine speeds ignore Top speed, and speeds
below start power are raised to it.
""".trimIndent()

// ---------------------------------------------------------------- Beacons

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BeaconsTab(vm: DroidViewModel) {
    val active by vm.beaconActive.collectAsState()
    var location by rememberSaveable { mutableIntStateOf(2) }
    var minutes by rememberSaveable { mutableFloatStateOf(2f) }
    var rssi by rememberSaveable { mutableFloatStateOf(60f) }
    var personality by rememberSaveable { mutableIntStateOf(0x01) }
    var affiliation by rememberSaveable { mutableIntStateOf(1) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Hint("Your phone broadcasts like an outpost beacon, and droids nearby react on their own. Try it with the droid disconnected from this app.")
        if (active != null) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp).plate(Batuu.VerdigrisDeep, 10.dp).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Lamp(true, Batuu.Verdigris, 8.dp)
                Spacer(Modifier.width(8.dp))
                Text("Broadcasting $active", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
                PlateButton("Stop", { vm.stopBeacon() })
            }
        }
        Heading("Location")
        Spacer(Modifier.height(4.dp))
        ChoiceGrid(Beacons.LOCATIONS.toList(), location, { location = it }, columns = 2)
        Gauge("React at most every", minutes, 1f..19f, "${minutes.roundToInt()} min", steps = 17) { minutes = it }
        Gauge("Only react closer than", rssi, 20f..80f, "-${rssi.roundToInt()} dBm",
            hint = "Lower numbers mean the droid has to be nearer.") { rssi = it }
        PlateButton("Broadcast location", { vm.startLocationBeacon(location, minutes.roundToInt(), rssi.roundToInt()) }, tone = Tone.Ochre)
        Heading("Another droid")
        Hint("Pretend a different droid is nearby.")
        Spacer(Modifier.height(6.dp))
        ChoiceGrid(PERSONALITIES.toList(), personality, { personality = it }, columns = 3)
        Text("Affiliation", Modifier.padding(top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
        ChoiceGrid(listOf(1 to "Scoundrel", 5 to "Resistance", 9 to "First Order"), affiliation, { affiliation = it }, columns = 3)
        Spacer(Modifier.height(10.dp))
        PlateButton("Broadcast droid", { vm.startDroidBeacon(personality, affiliation) }, tone = Tone.Ochre)
        Spacer(Modifier.height(12.dp))
    }
}

// ---------------------------------------------------------------- Console

@Composable
private fun ConsoleTab(vm: DroidViewModel) {
    val log by vm.log.collectAsState()
    val settings by vm.settings.collectAsState()
    var hex by rememberSaveable { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(log.size) { if (log.isNotEmpty()) listState.animateScrollToItem(log.size - 1) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = hex,
                onValueChange = { hex = it; bad = false },
                singleLine = true,
                isError = bad,
                placeholder = { Text("Raw frame in hex", color = Batuu.Dust) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = Batuu.Canvas),
                modifier = Modifier.weight(1f),
                colors = fieldColors(),
                shape = MaterialTheme.shapes.small,
            )
            Spacer(Modifier.width(8.dp))
            PlateButton("Send", { bad = !vm.sendRaw(hex) }, tone = Tone.Ochre)
        }
        if (bad) Text("That isn't valid hex. Use pairs of digits, like 27 42 0f 44.", style = MaterialTheme.typography.bodySmall, color = Batuu.OxideHi)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
            PlateButton("Firmware info", { vm.requestFirmware() })
            Spacer(Modifier.width(8.dp))
            PlateButton("Example", { hex = "27420f4444001f00" })
            Spacer(Modifier.weight(1f))
        }
        SwitchRow("Log every write", settings.logWrites) { v -> vm.updateSettings { it.copy(logWrites = v) } }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).plate(Batuu.StoneDeep, 10.dp).padding(10.dp),
            state = listState,
        ) {
            if (log.isEmpty()) item { Text("Nothing yet. Connect a droid or send a frame.", style = MaterialTheme.typography.bodyMedium, color = Batuu.Dust) }
            items(log) { line ->
                Text(line, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Batuu.Canvas.copy(alpha = 0.85f))
            }
        }
    }
}

// ---------------------------------------------------------------- Setup

@Composable
private fun PartArtSection(vm: DroidViewModel) {
    val art by vm.partArt.collectAsState()
    val use by vm.useArt.collectAsState()
    val report by vm.artReport.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.importArt(it) }
    val covered = art.covered()
    Heading("Part art")
    Hint(
        "The droids are drawn with Sam's part drawings. Load your own SVGs, one per shape, and they replace those. " +
            "Draw them to the same scale as the bundled set and mark the joints with mount rects; the README has the details. " +
            "The files stay on this phone.",
    )
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlateButton("Load SVG or ZIP files", { pick.launch(arrayOf("image/svg+xml", "application/zip", "application/octet-stream", "text/xml")) }, tone = Tone.Ochre)
        if (!art.isEmpty) PlateButton("Remove all", vm::clearArt, tone = Tone.Oxide)
    }
    if (!art.isEmpty) {
        SwitchRow("Use my part drawings", use, "${art.pieces.size} loaded, covering ${covered.size} of ${ArtKey.entries.size} shapes.") { vm.setUseArt(it) }
    }
    report?.let { Hint(it, Modifier.padding(top = 6.dp)) }
    var showNames by remember { mutableStateOf(false) }
    PlateButton(if (showNames) "Hide file names" else "Show file names", { showNames = !showNames }, Modifier.padding(top = 8.dp))
    if (showNames) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
            Hint("Name each file after its shape. A file named after a catalog part, like dome-r6-red.svg, overrides the shape for that one colorway.")
            Spacer(Modifier.height(6.dp))
            ArtKey.entries.forEach { k ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Lamp(k in covered, Batuu.Verdigris, 6.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(k.fileName, Modifier.width(150.dp), style = MaterialTheme.typography.bodyMedium, color = Batuu.Canvas)
                    Text(k.label, style = MaterialTheme.typography.bodySmall, color = Batuu.Dust)
                }
            }
        }
    }
}

@Composable
private fun SetupTab(vm: DroidViewModel) {
    val s by vm.settings.collectAsState()
    val cal by vm.calibration.collectAsState()
    val roster by vm.roster.collectAsState()
    val owner = roster.active?.name
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Heading("Sticks")
        SwitchRow(
            "Drive like the remote", s.digitalDrive,
            if (s.digitalDrive) "Past a third of its travel the drive stick is a button: one speed each way, like the droid's own remote."
            else "Speed follows how far you push the drive stick.",
        ) { on -> vm.updateSettings { it.copy(digitalDrive = on) } }
        Gauge(
            "Turn speed", s.turnPower, 0.1f..1f, "${(s.turnPower * 100).roundToInt()}%",
            hint = "How hard the wheels turn compared with driving straight, for spinning on the spot and for arcs.",
        ) { v -> vm.updateSettings { it.copy(turnPower = v) } }
        Gauge(
            "Deadzone", s.deadzone, 0f..0.3f, "${(s.deadzone * 100).roundToInt()}%",
            hint = "Stick travel ignored around centre. Shown as the dashed ring on each dial.",
        ) { v -> vm.updateSettings { it.copy(deadzone = v) } }
        Gauge(
            "Response", s.expo, 0f..1f,
            if (s.expo < 0.05f) "Linear" else "${(s.expo * 100).roundToInt()}% curve",
            hint = if (s.digitalDrive) "More curve gives finer control near the bottom of the stick. Drive like the remote uses it for the dome only."
            else "More curve gives finer control near the bottom of the stick.",
        ) { v -> vm.updateSettings { it.copy(expo = v) } }
        Gauge("Dome top speed", s.domePower, 0f..1f, "${(s.domePower * 100).roundToInt()}%", hint = "0% is the dome's start power.") { v ->
            vm.updateSettings { it.copy(domePower = v) }
        }

        Gauge(
            "Drive ramp", s.driveRampMs.toFloat(), 0f..1000f, "${s.driveRampMs} ms",
            hint = "How long the wheels take to reach a new speed. Longer is smoother, shorter is snappier.",
        ) { v -> vm.updateSettings { it.copy(driveRampMs = v.roundToInt()) } }
        Gauge("Dome ramp", s.domeRampMs.toFloat(), 0f..1000f, "${s.domeRampMs} ms") { v ->
            vm.updateSettings { it.copy(domeRampMs = v.roundToInt()) }
        }

        Heading(if (owner != null) "Motors on $owner" else "Motors")
        if (owner != null) Hint("Start power and the wiring switches are saved per droid.")
        Spacer(Modifier.height(4.dp))
        Hint(
            "Below a certain power the motors hum without turning, so the sticks start there instead of at zero. " +
                "To measure it, hold a button and let go the moment the motor turns. Drive calibration spins " +
                "the droid in place, so do it on the floor.",
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val driveOn = cal?.first == DroidViewModel.CalTarget.DRIVE
            val domeOn = cal?.first == DroidViewModel.CalTarget.DOME
            HoldPlate(if (driveOn) "Drive at ${cal?.second}" else "Hold to calibrate drive", driveOn, Modifier.weight(1f),
                onPress = { vm.startCalibration(DroidViewModel.CalTarget.DRIVE) }, onRelease = { vm.finishCalibration() })
            HoldPlate(if (domeOn) "Dome at ${cal?.second}" else "Hold to calibrate dome", domeOn, Modifier.weight(1f),
                onPress = { vm.startCalibration(DroidViewModel.CalTarget.DOME) }, onRelease = { vm.finishCalibration() })
        }
        val calNote by vm.calibrationNote.collectAsState()
        calNote?.let { Hint(it, Modifier.padding(top = 6.dp)) }
        Gauge("Drive start power", s.driveStart.toFloat(), 0f..220f, "${s.driveStart}") { v ->
            vm.updateSettings { it.copy(driveStart = v.roundToInt()) }
        }
        Gauge("Dome start power", s.domeStart.toFloat(), 0f..220f, "${s.domeStart}") { v ->
            vm.updateSettings { it.copy(domeStart = v.roundToInt()) }
        }
        BackdropSection(vm)
        PartArtSection(vm)
        Heading("Connection")
        SwitchRow("Chirp on connect", s.chirpOnConnect) { v -> vm.updateSettings { it.copy(chirpOnConnect = v) } }
        Heading(if (owner != null) "$owner wiring" else "Droid wiring")
        SwitchRow("Swap left and right wheels", s.swapWheels, "For when turning comes out mirrored.") { v -> vm.updateSettings { it.copy(swapWheels = v) } }
        SwitchRow("Reverse dome direction", s.invertDome) { v -> vm.updateSettings { it.copy(invertDome = v) } }
        SwitchRow("Drive dome as motor 2", s.domeViaMotor2, "Experimental. Try it if the dome ignores the stick.") { v ->
            vm.updateSettings { it.copy(domeViaMotor2 = v) }
        }

        Heading("Gamepad")
        Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
            listOf(
                "Left stick" to "Drive (split: forward and back; tank: left wheel)",
                "Right stick" to "Dome (split: steering; tank: right wheel)",
                "Triggers" to "Dome in split and tank modes",
                "A, B, X, Y" to "Chatter, scared, resistance, happy",
                "L1" to "Stop everything",
                "R1" to "Center dome",
                "D-pad" to "Volume up and down, next track, alert; in Buttons mode it drives",
                "Start, Select" to "Run the routine open in Edit, stop it",
            ).forEach { (k, v) ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(k, Modifier.width(110.dp), style = MaterialTheme.typography.labelLarge, color = Batuu.Ochre)
                    Text(v, style = MaterialTheme.typography.bodyMedium, color = Batuu.Canvas)
                }
            }
        }
    }
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Batuu.StoneDeep, unfocusedContainerColor = Batuu.StoneDeep,
    focusedBorderColor = Batuu.Ochre, unfocusedBorderColor = Batuu.Edge,
    cursorColor = Batuu.Ochre, errorBorderColor = Batuu.OxideHi,
)
