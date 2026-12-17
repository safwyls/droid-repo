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
import io.droidremote.protocol.SavedRoutine
import io.droidremote.protocol.RoutineBook
import androidx.compose.ui.semantics.contentDescription
import kotlin.math.roundToInt
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import io.droidremote.art.ArtKey

// ---------------------------------------------------------------- Droids

@Composable
internal fun DroidsScreen(vm: DroidViewModel, permissionsOk: Boolean, requestPermissions: () -> Unit) {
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
            Spacer(Modifier.height(8.dp))
            PlateButton("Build one first", vm::planDroid, Modifier.fillMaxWidth(), center = true)
            if (roster.droids.isEmpty()) {
                Spacer(Modifier.height(14.dp))
                Hint(
                    "No droids yet. Claim one to start driving: the scanner finds it, you fit a restraining bolt, and it joins your lot. " +
                        "Or put a build together first and claim the droid for it later.",
                )
            } else {
                Row(Modifier.padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Hint("Tap a droid to select it. The controls, and its motors and wiring in the Workshop, follow the selected droid.", Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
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
                            !d.claimed -> "Not claimed yet"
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
                        // built ahead of its claim: there's nothing to connect to until a real droid fills it in
                        !d.claimed -> PlateButton("Claim it", {
                            if (!permissionsOk) requestPermissions() else { vm.selectDroid(d.address); vm.beginClaim(d.address) }
                        }, tone = if (active) Tone.Ochre else Tone.Metal)
                        else -> PlateButton("Connect", {
                            if (!permissionsOk) requestPermissions() else { vm.selectDroid(d.address); vm.connectActive() }
                        }, tone = if (active) Tone.Ochre else Tone.Metal)
                    }
                }
                if (expanded == d.address) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (!d.claimed) "A build with no droid behind it yet. Claim it when you have the droid, and it keeps this name and build."
                        else "Start power ${d.calibration.driveStart} drive, ${d.calibration.domeStart} dome. Volume ${d.calibration.volume}.",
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
internal fun droidKind(d: SavedDroid): String {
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

// ---------------------------------------------------------------- Routines

/** Routines the app plays, or the reactions stored on the droid. Writing one happens on its own page. */
@Composable
internal fun RoutinesScreen(vm: DroidViewModel, onEdit: () -> Unit) {
    var reactions by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Selector(listOf(false to "Routines", true to "Reactions"), reactions, { reactions = it })
        Spacer(Modifier.height(12.dp))
        if (reactions) StoredScripts(vm) else RoutineList(vm, onEdit)
    }
}

/** Your routines, then the presets. Run plays one once; Edit (Copy, for a preset) opens it in the editor. */
@Composable
internal fun RoutineList(vm: DroidViewModel, onEdit: () -> Unit) {
    val book by vm.routines.collectAsState()
    val running by vm.routineRunning.collectAsState()
    val draft by vm.draft.collectAsState()
    val open = { name: String ->
        // going back into the one already open keeps what was typed
        if (draft.source != name) vm.openRoutine(name)
        onEdit()
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Yours", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas)
        PlateButton("New routine", { vm.newRoutine(); onEdit() }, tone = Tone.Ochre)
    }
    Spacer(Modifier.height(6.dp))
    if (book.saved.isEmpty()) Hint("None yet. Start a new one, or copy a preset and change it.")
    else RoutineRows(book.saved, book, running, "Edit", open, vm::runSaved)
    Heading("Presets")
    Spacer(Modifier.height(4.dp))
    RoutineRows(book.all.filter { book.isPreset(it.name) }, book, running, "Copy", open, vm::runSaved)
}

@Composable
private fun RoutineRows(
    routines: List<SavedRoutine>, book: RoutineBook, running: String?, editLabel: String, onEdit: (String) -> Unit, onRun: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 10.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
        routines.forEachIndexed { i, r ->
            if (i > 0) Hairline(Batuu.Edge.copy(alpha = 0.5f))
            val parsed = remember(r.text) { RoutineParser.parse(r.text) }
            val on = running == r.name
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Lamp(on, Batuu.Ochre, 7.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.bodyLarge, color = Batuu.Canvas)
                    Text(
                        if (parsed.ok) "About ${"%.0f".format(RoutineParser.duration(parsed.steps) / 1000.0)} s" else "Has errors: fix it in Edit",
                        style = MaterialTheme.typography.bodySmall, color = if (parsed.ok) Batuu.Dust else Batuu.OxideHi,
                    )
                }
                Spacer(Modifier.width(8.dp))
                PlateButton(editLabel, { onEdit(r.name) }, Modifier.semantics { contentDescription = "$editLabel ${r.name}" }, center = true)
                Spacer(Modifier.width(8.dp))
                PlateButton(
                    if (on) "Running" else "Run", { onRun(r.name) }, Modifier.semantics { contentDescription = "Run ${r.name}" },
                    tone = Tone.Ochre, enabled = parsed.ok && running == null, center = true,
                )
            }
        }
    }
}

/** The editor page: change the routine that was opened, test it as it stands, save it. Presets save as your own copy. */
@Composable
internal fun RoutineEditScreen(vm: DroidViewModel, onGone: () -> Unit) {
    val book by vm.routines.collectAsState()
    val draft by vm.draft.collectAsState()
    val running by vm.routineRunning.collectAsState()
    val parsed = remember(draft.text) { RoutineParser.parse(draft.text) }
    val fromPreset = draft.source?.let(book::isPreset) == true
    val nameProblem = draft.nameProblem(book)
    val dirty = draft.dirty(book)
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember(draft.source) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
    if (fromPreset) Hint("A copy of the ${draft.source} preset. Presets stay as they ship, so saving makes this your own.", Modifier.padding(bottom = 8.dp))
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
            if (confirmDelete) "Delete for good" else "Delete", { if (confirmDelete) { vm.deleteDraft(); onGone() } else confirmDelete = true },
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

/** One kind of beacon at a time: a park location, or another droid. What's on air shows in the strip below every screen. */
@Composable
internal fun BeaconsScreen(vm: DroidViewModel) {
    var droid by rememberSaveable { mutableStateOf(false) }
    var location by rememberSaveable { mutableIntStateOf(2) }
    // the most forgiving settings to start from: the droid's own shortest gap, and the weakest signal it will take
    var minutes by rememberSaveable { mutableFloatStateOf(1f) }
    var rssi by rememberSaveable { mutableFloatStateOf(80f) }
    var personality by rememberSaveable { mutableIntStateOf(0x01) }
    var affiliation by rememberSaveable { mutableIntStateOf(1) }
    var flags by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Hint("Your phone broadcasts like an outpost beacon, and droids nearby react on their own.")
        Spacer(Modifier.height(10.dp))
        Selector(listOf(false to "Park location", true to "Another droid"), droid, { droid = it })
        Spacer(Modifier.height(12.dp))
        if (!droid) {
            ChoiceGrid(Beacons.LOCATIONS.toList(), location, { location = it }, columns = 2)
            Gauge("React at most every", minutes, 1f..19f, "${minutes.roundToInt()} min", steps = 17,
                hint = "A droid won't react more than once a minute, whatever this says.") { minutes = it }
            Gauge("Ignore a signal weaker than", rssi, 20f..80f, "-${rssi.roundToInt()} dBm",
                hint = "-80 lets the droid react from across the room; -20 needs the phone almost touching it.") { rssi = it }
            Spacer(Modifier.height(6.dp))
            PlateButton(
                "Broadcast location", { vm.startLocationBeacon(location, minutes.roundToInt(), rssi.roundToInt(), flags) },
                Modifier.fillMaxWidth(), tone = Tone.Ochre, center = true,
            )
        } else {
            Hint("Pretend a different droid is nearby.")
            Spacer(Modifier.height(6.dp))
            ChoiceGrid(PERSONALITIES.toList(), personality, { personality = it }, columns = 3)
            Text("Affiliation", Modifier.padding(top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
            ChoiceGrid(listOf(1 to "Scoundrel", 5 to "Resistance", 9 to "First Order"), affiliation, { affiliation = it }, columns = 3)
            Spacer(Modifier.height(12.dp))
            PlateButton("Broadcast droid", { vm.startDroidBeacon(personality, affiliation, flags) }, Modifier.fillMaxWidth(), tone = Tone.Ochre, center = true)
        }
        Spacer(Modifier.height(12.dp))
        Fold("If the droid doesn't react", "Things to rule out, and one to try") {
            Hint(
                "The bytes this sends match Droid Toolbox's, which droids do react to, so these are what's left. " +
                    "Hold the phone within a hand of the droid for the first try. Give it a full minute between tries, and switch " +
                    "to a different location: a droid that has just reacted stays quiet. Nobody has shown whether a droid still " +
                    "listens for beacons while this app is connected to it, so try it disconnected, with the droid switched on.",
            )
            SwitchRow(
                "Send the flags field too", flags,
                "Android leaves it out of a beacon; the park's beacons carry it. Switch it, then broadcast again.",
            ) { flags = it }
        }
        Spacer(Modifier.height(12.dp))
    }
}

// ---------------------------------------------------------------- Console

@Composable
internal fun ConsoleScreen(vm: DroidViewModel) {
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
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Batuu.StoneDeep, unfocusedContainerColor = Batuu.StoneDeep,
    focusedBorderColor = Batuu.Ochre, unfocusedBorderColor = Batuu.Edge,
    cursorColor = Batuu.Ochre, errorBorderColor = Batuu.OxideHi,
)
