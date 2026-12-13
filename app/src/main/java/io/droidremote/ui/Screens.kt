package io.droidremote.ui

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
import io.droidremote.ble.LinkState
import io.droidremote.protocol.AUDIO_GROUPS
import io.droidremote.protocol.Beacons
import io.droidremote.protocol.PERSONALITIES
import io.droidremote.protocol.PRESET_ROUTINES
import io.droidremote.protocol.RUnitLed
import io.droidremote.protocol.RoutineParser
import io.droidremote.protocol.SAFE_SCRIPTS
import kotlin.math.roundToInt

private val TABS = listOf("Drive", "Sounds", "Lights", "Routines", "Beacons", "Console", "Setup")

@Composable
fun App(vm: DroidViewModel, permissionsOk: Boolean, initialTab: Int = 0, requestPermissions: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var showConnect by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Batuu.Stone).grit()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            TopBar(vm, onConnect = { if (permissionsOk) showConnect = true else requestPermissions() })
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
                    0 -> DriveTab(vm)
                    1 -> SoundTab(vm)
                    2 -> LightsTab(vm)
                    3 -> RoutinesTab(vm)
                    4 -> BeaconsTab(vm)
                    5 -> ConsoleTab(vm)
                    6 -> SetupTab(vm)
                }
            }
        }
    }
    if (showConnect) ConnectDialog(vm) { showConnect = false }
}

@Composable
private fun TopBar(vm: DroidViewModel, onConnect: () -> Unit) {
    val state by vm.linkState.collectAsState()
    val name by vm.connectedName.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Droid Repo", style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lamp(
                    lit = state != LinkState.DISCONNECTED,
                    color = if (state == LinkState.READY) Batuu.Verdigris else Batuu.Ochre,
                    size = 8.dp,
                )
                Text(
                    when (state) {
                        LinkState.DISCONNECTED -> "No droid connected"
                        LinkState.CONNECTING -> "Connecting"
                        LinkState.HANDSHAKING -> "Pairing"
                        LinkState.READY -> name ?: "Connected"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state == LinkState.READY) Batuu.Verdigris else Batuu.Dust,
                )
            }
        }
        if (state == LinkState.DISCONNECTED) PlateButton("Connect", onConnect, tone = Tone.Ochre)
        else PlateButton("Disconnect", { vm.disconnect() })
    }
}

@Composable
private fun TabRail(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TABS.forEachIndexed { i, t ->
            val on = i == selected
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .then(if (on) Modifier.plate(Batuu.Ochre, 6.dp) else Modifier)
                    .clickable(role = Role.Tab) { onSelect(i) }
                    .semantics { stateDescription = if (on) "selected" else "" }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(t, style = MaterialTheme.typography.titleMedium, color = if (on) Batuu.Soot else Batuu.Dust)
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Batuu.Edge.copy(alpha = 0.6f)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectDialog(vm: DroidViewModel, onDismiss: () -> Unit) {
    val found by vm.found.collectAsState()
    val scanning by vm.scanning.collectAsState()
    LaunchedEffect(Unit) { vm.startScan() }
    Dialog(onDismissRequest = { vm.stopScan(); onDismiss() }) {
        Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 14.dp, rivets = true).padding(20.dp)) {
            Text("Find your droid", style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas)
            Spacer(Modifier.height(4.dp))
            Hint("Switch the droid on and its remote off. A droid connected to another phone won't show up.")
            Spacer(Modifier.height(12.dp))
            if (scanning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Lamp(true, Batuu.Ochre, 7.dp)
                    Text("Listening for droids", style = MaterialTheme.typography.bodyMedium, color = Batuu.Ochre)
                }
            }
            found.forEach { d ->
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).plate(Batuu.PanelHi, 8.dp)
                        .clickable(role = Role.Button) { vm.connect(d); onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(d.advert?.personalityName ?: "Droid", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
                    val detail = buildString {
                        d.advert?.let { append(it.affiliationName); if (it.pairedWithRemote) append(", paired to its remote") }
                    }
                    if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Batuu.Dust)
                    Text("Signal ${d.rssi} dBm", style = MaterialTheme.typography.bodySmall, color = Batuu.Dust)
                }
            }
            if (!scanning && found.isEmpty()) {
                Text(
                    "No droids heard. Android also needs Location switched on to see Bluetooth devices.",
                    style = MaterialTheme.typography.bodyMedium, color = Batuu.Canvas,
                )
            }
            Spacer(Modifier.height(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlateButton("Scan again", { vm.startScan() }, tone = Tone.Ochre)
                if (vm.lastAddress != null) PlateButton("Reconnect last droid", { vm.stopScan(); vm.reconnectLast(); onDismiss() })
                PlateButton("Close", { vm.stopScan(); onDismiss() })
            }
        }
    }
}

// ---------------------------------------------------------------- Drive

@Composable
private fun DriveTab(vm: DroidViewModel) {
    val settings by vm.settings.collectAsState()
    val tank = settings.mix == MixMode.TANK
    val dz = settings.deadzone
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        val landscape = maxWidth > maxHeight
        val left: @Composable (Modifier) -> Unit = { m ->
            LabeledDial(m, if (tank) "Left wheel" else "Drive", landscape) { dm ->
                if (tank) Joystick(dm, StickAxes.Y_ONLY, "Left wheel", dz) { _, y -> vm.setTank(y, null) }
                else Joystick(dm, StickAxes.BOTH, "Drive", dz) { x, y -> vm.setArcade(x, y) }
            }
        }
        val right: @Composable (Modifier) -> Unit = { m ->
            LabeledDial(m, if (tank) "Right wheel" else "Dome", landscape) { dm ->
                if (tank) Joystick(dm, StickAxes.Y_ONLY, "Right wheel", dz) { _, y -> vm.setTank(null, y) }
                else Joystick(dm, StickAxes.X_ONLY, "Dome", dz) { x, _ -> vm.setDome(x) }
            }
        }
        if (landscape) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                left(Modifier.weight(1f))
                DriveControls(vm, Modifier.weight(1.1f).fillMaxHeight().padding(horizontal = 14.dp), tank)
                right(Modifier.weight(1f))
            }
        } else {
            // Portrait: controls up top, sticks at the bottom where thumbs rest.
            Column(Modifier.fillMaxSize()) {
                DriveControls(vm, Modifier.weight(1f).fillMaxWidth(), tank)
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    left(Modifier.weight(1f))
                    Spacer(Modifier.width(14.dp))
                    right(Modifier.weight(1f))
                }
            }
        }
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
private fun DriveControls(vm: DroidViewModel, modifier: Modifier, tank: Boolean) {
    val settings by vm.settings.collectAsState()
    val routine by vm.routineRunning.collectAsState()
    Column(modifier.verticalScroll(rememberScrollState())) {
        StopPlate(if (routine != null) "Stop $routine" else "Stop", { vm.emergencyStop() }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        if (tank) {
            Text("Dome", style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
            Joystick(Modifier.widthIn(max = 150.dp).align(Alignment.CenterHorizontally), StickAxes.X_ONLY, "Dome", settings.deadzone) { x, _ ->
                vm.setDome(x)
            }
        }
        Gauge("Top speed", settings.maxPower, 0.3f..1f, "${(settings.maxPower * 100).roundToInt()}%") { v ->
            vm.updateSettings { it.copy(maxPower = v) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Center dome", { vm.centerDome() }, tone = Tone.Ochre)
            PlateButton("Chatter", { vm.playRandom(1) })
            PlateButton("Happy", { vm.playRandom(2) })
            PlateButton("Scared", { vm.playRandom(7) })
            PlateButton("Alert", { vm.playRandom(5) })
        }
        Spacer(Modifier.height(10.dp))
        Selector(
            listOf(MixMode.ARCADE to "One stick drives", MixMode.TANK to "Tank, stick per wheel"),
            settings.mix, { m -> vm.updateSettings { it.copy(mix = m) } }, Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------- Sounds

@Composable
private fun SoundTab(vm: DroidViewModel) {
    val volume by vm.volume.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
        item {
            Gauge(
                "Volume", volume.toFloat(), 0f..31f, "$volume", steps = 30,
                hint = "The droid can't report its volume, so this shows the last value you set.",
            ) { vm.setVolume(it.roundToInt()) }
            PlateButton("Next track in the last group played", { vm.cycleTrack() }, Modifier.fillMaxWidth())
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
                        PlateButton(
                            "$t", { vm.playTrack(group, t) }, Modifier.weight(1f),
                            cut = 5.dp, padding = PaddingValues(vertical = 8.dp),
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
    val head = listOf(RUnitLed.HEAD_LEFT to "Left", RUnitLed.HEAD_MIDDLE to "Middle", RUnitLed.HEAD_RIGHT to "Right")
    val acc = listOf(RUnitLed.ACCESSORY_LEFT to "Left", RUnitLed.ACCESSORY_RIGHT to "Right")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Hint("Switching a light takes it out of the droid's own animation. Auto hands them all back.")
        Heading("Dome")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            head.forEach { (mask, label) -> LampToggle(label, on and mask != 0, Modifier.weight(1f)) { vm.toggleLed(mask) } }
        }
        Heading("Accessory port")
        Hint("Only lights with a blaster or thruster plugged in.")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            acc.forEach { (mask, label) -> LampToggle(label, on and mask != 0, Modifier.weight(1f)) { vm.toggleLed(mask) } }
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Auto", { vm.ledsAuto() }, tone = Tone.Ochre)
            PlateButton("All on", { if (on != RUnitLed.ALL) vm.toggleLed(RUnitLed.ALL and on.inv()) })
            PlateButton("All off", { if (on != 0) vm.toggleLed(on) })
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

@Composable
private fun LampToggle(label: String, lit: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .plate(if (lit) Batuu.PanelHi else Batuu.Panel, 8.dp)
            .clickable(role = Role.Switch, onClick = onClick)
            .semantics { stateDescription = if (lit) "on" else "off" }
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Lamp(lit, Batuu.Ochre, 11.dp)
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (lit) Batuu.Canvas else Batuu.Dust)
    }
}

// ---------------------------------------------------------------- Routines

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutinesTab(vm: DroidViewModel) {
    val text by vm.routineText.collectAsState()
    val running by vm.routineRunning.collectAsState()
    val parsed = remember(text) { RoutineParser.parse(text) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Hint("Load a preset or write your own. Start on a gamepad runs whatever is here.")
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PRESET_ROUTINES.forEach { (name, body) -> PlateButton(name, { vm.setRoutineText(body) }) }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = text,
            onValueChange = vm::setRoutineText,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = Batuu.Canvas),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().height(260.dp),
            colors = fieldColors(),
            shape = MaterialTheme.shapes.medium,
        )
        Spacer(Modifier.height(4.dp))
        if (parsed.ok) {
            Text(
                "${parsed.steps.size} steps, about ${"%.1f".format(RoutineParser.duration(parsed.steps) / 1000.0)} s",
                style = MaterialTheme.typography.bodyMedium, color = Batuu.Dust,
            )
        } else {
            parsed.errors.take(4).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Batuu.OxideHi) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Run", { vm.runRoutine() }, tone = Tone.Ochre, enabled = parsed.ok && running == null)
            PlateButton("Stop", { vm.stopRoutine() }, tone = Tone.Oxide, enabled = running != null)
            PlateButton(if (showHelp) "Hide commands" else "Show commands", { showHelp = !showHelp })
        }
        if (showHelp) {
            Text(
                ROUTINE_HELP,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = Batuu.Canvas,
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth().plate(Batuu.StoneDeep, 8.dp).padding(12.dp),
            )
        }
        Heading("Stored on the droid")
        Hint("The droid's own reactions, the same ones it plays near beacons in the park.")
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SAFE_SCRIPTS.forEach { (id, label) -> PlateButton(label, { vm.runScript(id) }) }
        }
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
                Text("Broadcasting $active", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
                PlateButton("Stop", { vm.stopBeacon() })
            }
        }
        Heading("Location")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Beacons.LOCATIONS.forEach { (id, label) -> Tag(label, location == id, { location = id }) }
        }
        Gauge("React at most every", minutes, 1f..19f, "${minutes.roundToInt()} min", steps = 17) { minutes = it }
        Gauge("Only react closer than", rssi, 20f..80f, "-${rssi.roundToInt()} dBm",
            hint = "Lower numbers mean the droid has to be nearer.") { rssi = it }
        PlateButton("Broadcast location", { vm.startLocationBeacon(location, minutes.roundToInt(), rssi.roundToInt()) }, tone = Tone.Ochre)
        Heading("Another droid")
        Hint("Pretend a different droid is nearby.")
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PERSONALITIES.forEach { (id, label) -> Tag(label, personality == id, { personality = id }) }
        }
        Spacer(Modifier.height(10.dp))
        Selector(listOf(1 to "Scoundrel", 5 to "Resistance", 9 to "First Order"), affiliation, { affiliation = it }, Modifier.fillMaxWidth())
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
private fun SetupTab(vm: DroidViewModel) {
    val s by vm.settings.collectAsState()
    val cal by vm.calibration.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Heading("Sticks")
        Gauge(
            "Deadzone", s.deadzone, 0f..0.3f, "${(s.deadzone * 100).roundToInt()}%",
            hint = "Stick travel ignored around centre. Shown as the dashed ring on each dial.",
        ) { v -> vm.updateSettings { it.copy(deadzone = v) } }
        Gauge(
            "Response", s.expo, 0f..1f,
            if (s.expo < 0.05f) "Linear" else "${(s.expo * 100).roundToInt()}% curve",
            hint = "More curve gives finer control near the bottom of the stick.",
        ) { v -> vm.updateSettings { it.copy(expo = v) } }
        Gauge("Dome top speed", s.domePower, 0.3f..1f, "${(s.domePower * 100).roundToInt()}%") { v ->
            vm.updateSettings { it.copy(domePower = v) }
        }

        Heading("Motors")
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
        Gauge("Drive start power", s.driveStart.toFloat(), 0f..220f, "${s.driveStart}") { v ->
            vm.updateSettings { it.copy(driveStart = v.roundToInt()) }
        }
        Gauge("Dome start power", s.domeStart.toFloat(), 0f..220f, "${s.domeStart}") { v ->
            vm.updateSettings { it.copy(domeStart = v.roundToInt()) }
        }
        Gauge(
            "Drive ramp", s.driveRampMs.toFloat(), 0f..1000f, "${s.driveRampMs} ms",
            hint = "How long the wheels take to reach a new speed. Longer is smoother, shorter is snappier.",
        ) { v -> vm.updateSettings { it.copy(driveRampMs = v.roundToInt()) } }
        Gauge("Dome ramp", s.domeRampMs.toFloat(), 0f..1000f, "${s.domeRampMs} ms") { v ->
            vm.updateSettings { it.copy(domeRampMs = v.roundToInt()) }
        }

        Heading("Droid")
        SwitchRow("Chirp on connect", s.chirpOnConnect) { v -> vm.updateSettings { it.copy(chirpOnConnect = v) } }
        SwitchRow("Swap left and right wheels", s.swapWheels, "For when turning comes out mirrored.") { v -> vm.updateSettings { it.copy(swapWheels = v) } }
        SwitchRow("Reverse dome direction", s.invertDome) { v -> vm.updateSettings { it.copy(invertDome = v) } }
        SwitchRow("Drive dome as motor 2", s.domeViaMotor2, "Experimental. Try it if the dome ignores the stick.") { v ->
            vm.updateSettings { it.copy(domeViaMotor2 = v) }
        }

        Heading("Gamepad")
        Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
            listOf(
                "Left stick" to "Drive",
                "Right stick" to "Dome (in tank mode, the right wheel)",
                "Triggers" to "Dome in tank mode",
                "A, B, X, Y" to "Chatter, scared, resistance, happy",
                "L1" to "Stop everything",
                "R1" to "Center dome",
                "D-pad" to "Volume up and down, next track, alert",
                "Start, Select" to "Run routine, stop routine",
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
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Batuu.StoneDeep, unfocusedContainerColor = Batuu.StoneDeep,
    focusedBorderColor = Batuu.Ochre, unfocusedBorderColor = Batuu.Edge,
    cursorColor = Batuu.Ochre, errorBorderColor = Batuu.OxideHi,
)
