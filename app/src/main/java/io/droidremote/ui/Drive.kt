package io.droidremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.droidremote.DroidViewModel
import io.droidremote.MixMode
import io.droidremote.Pad
import io.droidremote.protocol.DriveMix
import kotlin.math.roundToInt

/*
 * Drive. One thing drives the wheels, a stick, two sticks or four keys, and it gets the room. The dome is
 * never on a stick: on a touch screen a second stick for one axis is a lot of glass for little, so it's
 * three keys, left, center and right, in every mode. Upright the keys sit over the drive control, under
 * the thumbs; sideways the drive control takes the left hand and the dome keys the right.
 */

@Composable
internal fun DriveScreen(vm: DroidViewModel, onTune: () -> Unit, onClaim: () -> Unit) {
    val settings by vm.settings.collectAsState()
    val roster by vm.roster.collectAsState()
    if (roster.droids.isEmpty()) {
        NoDroidsYet(onClaim, vm::planDroid)
        return
    }
    val parked = roster.active?.parked == true
    val mix = settings.mix
    // the ring on a drive stick shows where it starts to drive
    val dz = DriveMix.shownDeadzone(settings.deadzone, settings.digitalDrive)
    val main: @Composable (Modifier) -> Unit = { m ->
        when (mix) {
            MixMode.ARCADE -> Joystick(m, StickAxes.BOTH, "Drive", dz, parked) { x, y -> vm.setArcade(x, y) }
            MixMode.SPLIT -> Joystick(m, StickAxes.Y_ONLY, "Forward and back", dz, parked) { _, y -> vm.setSplit(y, null) }
            MixMode.BUTTONS -> DirectionKeys(m, vm, parked)
        }
    }
    val steer: @Composable (Modifier) -> Unit = { m ->
        Joystick(m, StickAxes.X_ONLY, "Steer", dz, parked) { x, _ -> vm.setSplit(null, x) }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        if (maxWidth > maxHeight) {
            // Height is the scarce dimension sideways, so the drive control is sized to it.
            val byHeight = Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                // the middle column is the widest: the three mode keys and the settings key have to fit across it
                // and too short for everything, so top speed sits under the drive control, where there's height to spare
                Column(Modifier.weight(0.85f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        // with buttons, this hand only goes forward and back; steering is under the other thumb
                        if (mix == MixMode.BUTTONS) ThrottleKeys(vm, parked, Modifier.fillMaxWidth()) else main(byHeight)
                    }
                    TopSpeed(vm)
                }
                DriveControls(vm, Modifier.weight(1.45f).fillMaxHeight(), onTune, sideways = true)
                Column(Modifier.weight(0.9f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                    if (mix == MixMode.SPLIT) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { steer(byHeight) }
                        Spacer(Modifier.height(8.dp))
                        DomeKeys(vm, Modifier.fillMaxWidth(), keyHeight = 48.dp, compact = true)
                    } else if (mix == MixMode.BUTTONS) {
                        DomeKeys(vm, Modifier.fillMaxWidth(), keyHeight = 60.dp, stacked = true)
                        Spacer(Modifier.height(8.dp))
                        SteerKeys(vm, parked, Modifier.fillMaxWidth(), keyHeight = 60.dp)
                    } else {
                        DomeKeys(vm, Modifier.fillMaxWidth(), keyHeight = 76.dp, stacked = true)
                    }
                }
            }
        } else {
            // The dome keys and the drive control are measured first, so on a short screen it's the controls
            // above them that scroll, never the thing you're driving with. On a tall screen the spare room goes
            // between the two, so what you drive with stays at the bottom, under a thumb.
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                DriveControls(vm, Modifier.weight(1f, fill = false).fillMaxWidth(), onTune)
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(10.dp))
                    DomeKeys(vm, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    if (mix == MixMode.SPLIT) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            LabeledDial(Modifier.weight(1f), "Forward / back") { main(Modifier.fillMaxWidth()) }
                            LabeledDial(Modifier.weight(1f), "Steer") { steer(Modifier.fillMaxWidth()) }
                        }
                    } else {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            main(Modifier.widthIn(max = 300.dp).fillMaxWidth(0.8f))
                        }
                    }
                }
            }
        }
    }
}

/** Nothing to drive yet: say so, with the one thing to do about it. */
@Composable
internal fun NoDroidsYet(onClaim: () -> Unit, onBuild: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("No droids yet", style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas)
        Spacer(Modifier.height(8.dp))
        Hint("Claim one to start driving: the scanner finds it, you fit a restraining bolt, and it joins your lot.", Modifier.widthIn(max = 360.dp))
        Spacer(Modifier.height(18.dp))
        PlateButton("Claim a droid", onClaim, Modifier.widthIn(min = 220.dp), tone = Tone.Ochre, style = MaterialTheme.typography.titleLarge, center = true)
        Spacer(Modifier.height(14.dp))
        Hint("No droid to hand? Put its build together first and claim it later.", Modifier.widthIn(max = 360.dp))
        Spacer(Modifier.height(8.dp))
        PlateButton("Build one first", onBuild, Modifier.widthIn(min = 220.dp), center = true)
    }
}

@Composable
private fun LabeledDial(modifier: Modifier, label: String, dial: @Composable () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        dial()
        Text(label, style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
    }
}

/**
 * The dome's three keys: hold left or right to turn it, tap the middle one to bring it back to the front.
 * [stacked] puts Center on top with the two turn keys side by side under it, for the tall space sideways.
 */
@Composable
internal fun DomeKeys(
    vm: DroidViewModel,
    modifier: Modifier = Modifier,
    keyHeight: Dp = 56.dp,
    stacked: Boolean = false,
    /** Just the arrows on the side keys, for a row squeezed under a stick. */
    compact: Boolean = false,
) {
    val held by vm.domeHeld.collectAsState()
    val left: @Composable (Modifier) -> Unit = { m ->
        HoldPlate(if (compact) "◀" else "◀ Dome", held < 0, m, keyHeight, "Turn dome left", onPress = { vm.holdDome(-1, true) }, onRelease = { vm.holdDome(-1, false) })
    }
    val right: @Composable (Modifier) -> Unit = { m ->
        HoldPlate(if (compact) "▶" else "Dome ▶", held > 0, m, keyHeight, "Turn dome right", onPress = { vm.holdDome(1, true) }, onRelease = { vm.holdDome(1, false) })
    }
    val center: @Composable (Modifier, Dp) -> Unit = { m, h ->
        KeyCap({ vm.centerDome() }, m.semantics { contentDescription = "Center dome" }, contentAlignment = Alignment.Center, minHeight = h) {
            Text("Center", style = MaterialTheme.typography.labelLarge, color = Batuu.Canvas, textAlign = TextAlign.Center)
        }
    }
    if (stacked) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            center(Modifier.fillMaxWidth(), 48.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { left(Modifier.weight(1f)); right(Modifier.weight(1f)) }
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            left(Modifier.weight(1f)); center(Modifier.weight(if (compact) 1.3f else 0.8f), keyHeight); right(Modifier.weight(1f))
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
        // the middle is under a thumb, so it only ever says why the keys aren't driving
        if (parked) Box(Modifier.offset(cell, cell).size(cell), contentAlignment = Alignment.Center) {
            Text("Parked", style = MaterialTheme.typography.labelMedium, color = Batuu.OxideHi)
        }
    }
}

/** One of button mode's drive keys, wherever it's laid out. */
@Composable
private fun PadKey(vm: DroidViewModel, p: Pad, label: String, name: String, parked: Boolean, modifier: Modifier, keyHeight: Dp) {
    val pads by vm.pads.collectAsState()
    HoldPlate(
        label, p in pads, modifier, keyHeight,
        description = if (parked) "$name, locked while parked" else name,
        onPress = { vm.holdPad(p, true) }, onRelease = { vm.holdPad(p, false) },
    )
}

/** Sideways, button mode splits the cross between the hands: this one is forward and back, one over the other. */
@Composable
private fun ThrottleKeys(vm: DroidViewModel, parked: Boolean, modifier: Modifier) {
    // no lamp between them: a thumb would cover it, and the keys themselves show when they're held
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        PadKey(vm, Pad.FORWARD, "▲", "Forward", parked, Modifier.fillMaxWidth(0.62f), 76.dp)
        if (parked) Text("Parked", style = MaterialTheme.typography.labelMedium, color = Batuu.OxideHi)
        PadKey(vm, Pad.BACK, "▼", "Back", parked, Modifier.fillMaxWidth(0.62f), 76.dp)
    }
}

/** And this one steers, in a row under the dome keys, named so the two rows of arrows can't be mixed up. */
@Composable
private fun SteerKeys(vm: DroidViewModel, parked: Boolean, modifier: Modifier, keyHeight: Dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PadKey(vm, Pad.LEFT, "◀ Steer", "Turn left", parked, Modifier.weight(1f), keyHeight)
        PadKey(vm, Pad.RIGHT, "Steer ▶", "Turn right", parked, Modifier.weight(1f), keyHeight)
    }
}

@Composable
private fun TopSpeed(vm: DroidViewModel) {
    val settings by vm.settings.collectAsState()
    Gauge("Top speed", settings.maxPower, 0f..1f, "${(settings.maxPower * 100).roundToInt()}%") { v ->
        vm.updateSettings { it.copy(maxPower = v) }
    }
}

/**
 * Everything on Drive that isn't the drive control or the dome keys, as a grid of full-width rows: Stop,
 * then how to drive in thirds, the sounds in quarters, and parked, the accessory and the settings in equal
 * shares. First things first: it scrolls on a short screen. [sideways] is the short column between the two
 * hands, where top speed is drawn elsewhere.
 */
@Composable
private fun DriveControls(vm: DroidViewModel, modifier: Modifier, onTune: () -> Unit, sideways: Boolean = false) {
    val settings by vm.settings.collectAsState()
    val routine by vm.routineRunning.collectAsState()
    val roster by vm.roster.collectAsState()
    val active = roster.active
    val parked = active?.parked == true
    val accessory = remember(roster) { vm.accessoryGroup() }
    Column(modifier.verticalScroll(rememberScrollState())) {
        val gap = Arrangement.spacedBy(8.dp)
        StopPlate(if (routine != null) "Stop $routine" else "Stop", { vm.emergencyStop() }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        // how the wheels are driven: three keys the full width
        Selector(
            MixMode.entries.map { it to mixLabel(it) }, settings.mix, { m -> vm.updateSettings { it.copy(mix = m) } },
            Modifier.fillMaxWidth().semantics { contentDescription = "Drive with" },
        )
        Spacer(Modifier.height(10.dp))
        // four sounds, each a quarter of the row
        Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            listOf("Chatter" to 1, "Happy" to 2, "Scared" to 7, "Alert" to 5).forEach { (name, group) ->
                PlateButton(
                    name, { vm.playRandom(group) }, Modifier.weight(1f), tone = Tone.Bone, center = true,
                    padding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // and the rest in equal shares: parked, the accessory when one's fitted, and the tuning a page away
        Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            if (active != null) {
                KeyCap(
                    { vm.setParked(!parked) },
                    Modifier.weight(1f).semantics { stateDescription = if (parked) "on" else "off" },
                    tone = Tone.Metal, latched = parked, lamp = parked, lampColor = Batuu.Ochre,
                    role = Role.Switch, contentAlignment = Alignment.Center,
                ) {
                    Text("Parked", style = MaterialTheme.typography.labelLarge, color = if (parked) Batuu.Canvas else Batuu.Dust)
                }
            }
            if (accessory != null) {
                PlateButton(if (accessory == 12) "Fire jets" else "Fire blasters", vm::fireAccessory, Modifier.weight(1f), tone = Tone.Ochre, center = true)
            }
            KeyCap(onTune, Modifier.weight(1f).semantics { contentDescription = "Driving settings" }, contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.Tune, tint = Batuu.Canvas)
            }
        }
        if (!sideways) TopSpeed(vm)
        // Nothing appears here when parked, so the rows never move: the lit key, the top bar and the locked stick say it.
    }
}
