package io.droidremote.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.droidremote.DroidViewModel
import io.droidremote.MixMode
import io.droidremote.PadAction
import io.droidremote.PadBindings
import io.droidremote.PadButton
import io.droidremote.art.ArtKey
import kotlin.math.roundToInt

/*
 * The pages behind the Workshop menu. Each holds one subject, short enough to take in at a glance, where the
 * old Setup tab ran them all together down one long scroll.
 */

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), content = content)

/** How the sticks drive: the mode, then how they feel. These apply to every droid. */
@Composable
internal fun SticksScreen(vm: DroidViewModel) {
    val s by vm.settings.collectAsState()
    Page {
        Heading("Drive with")
        Spacer(Modifier.height(4.dp))
        Selector(MixMode.entries.map { it to mixLabel(it) }, s.mix, { m -> vm.updateSettings { it.copy(mix = m) } })
        Hint(
            when (s.mix) {
                MixMode.ARCADE -> "One stick drives and steers."
                MixMode.SPLIT -> "One stick for forward and back, another to steer."
                MixMode.BUTTONS -> "Four keys like the droid's own remote, at its fixed speeds."
            } + " The dome has its own three keys, left, center and right, whichever you pick.",
            Modifier.padding(top = 8.dp),
        )
        Heading("Feel")
        SwitchRow(
            "Drive like the remote", s.digitalDrive,
            if (s.digitalDrive) "Past a third of its travel the drive stick is a button: one speed each way, like the droid's own remote."
            else "Speed follows how far you push the drive stick.",
        ) { on -> vm.updateSettings { it.copy(digitalDrive = on) } }
        Gauge(
            "Turn speed", s.turnPower, 0.1f..1f, "${(s.turnPower * 100).roundToInt()}%",
            hint = "How fast it spins on the spot, compared with driving straight.",
        ) { v -> vm.updateSettings { it.copy(turnPower = v) } }
        Gauge(
            "Turn while driving", s.arcTurn, 0f..1f, "${(s.arcTurn * 100).roundToInt()}%",
            hint = "How much the inside wheel slows when you steer while driving. Higher turns tighter. A wheel can't run " +
                "under start power, so past that point it stops and the droid swings round it.",
        ) { v -> vm.updateSettings { it.copy(arcTurn = v) } }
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
        Heading("Speed")
        Gauge(
            "Top speed", s.maxPower, 0f..1f, "${(s.maxPower * 100).roundToInt()}%",
            hint = "Applies to the sticks and to routines. 0% is start power, the slowest it will move. Also on the Drive screen.",
        ) { v -> vm.updateSettings { it.copy(maxPower = v) } }
        Gauge("Dome top speed", s.domePower, 0f..1f, "${(s.domePower * 100).roundToInt()}%", hint = "0% is the dome's start power.") { v ->
            vm.updateSettings { it.copy(domePower = v) }
        }
        Gauge(
            "Drive ramp", s.driveRampMs.toFloat(), 0f..1000f, "${s.driveRampMs} ms",
            hint = "How long the wheels take to reach a new speed. Longer is smoother, shorter is snappier.",
        ) { v -> vm.updateSettings { it.copy(driveRampMs = v.roundToInt()) } }
        Gauge(
            "Reverse pause", s.reversePauseMs.toFloat(), 0f..500f, "${s.reversePauseMs} ms",
            hint = "How long a wheel rests at stop before the sticks start it the other way. Raise it if the motors grind " +
                "when you flick from forward to back.",
        ) { v -> vm.updateSettings { it.copy(reversePauseMs = v.roundToInt()) } }
        Gauge("Dome ramp", s.domeRampMs.toFloat(), 0f..1000f, "${s.domeRampMs} ms") { v ->
            vm.updateSettings { it.copy(domeRampMs = v.roundToInt()) }
        }
    }
}

/** What's saved with the selected droid: where its motors start to turn, and how they're wired. */
@Composable
internal fun MotorsScreen(vm: DroidViewModel) {
    val s by vm.settings.collectAsState()
    val cal by vm.calibration.collectAsState()
    val calNote by vm.calibrationNote.collectAsState()
    val roster by vm.roster.collectAsState()
    val owner = roster.active?.name
    Page {
        Hint(if (owner != null) "Saved with $owner. Select another droid to see its own." else "Saved with each droid once you've claimed one.")
        Heading("Start power")
        Hint(
            "Below a certain power the motors hum without turning, so the sticks start there instead of at zero. " +
                "To measure it, hold a key and let go the moment the motor turns. Drive calibration spins " +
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
        calNote?.let { Hint(it, Modifier.padding(top = 6.dp)) }
        Gauge("Drive start power", s.driveStart.toFloat(), 0f..220f, "${s.driveStart}") { v ->
            vm.updateSettings { it.copy(driveStart = v.roundToInt()) }
        }
        Gauge("Dome start power", s.domeStart.toFloat(), 0f..220f, "${s.domeStart}") { v ->
            vm.updateSettings { it.copy(domeStart = v.roundToInt()) }
        }
        Heading("Wiring")
        SwitchRow("Swap left and right wheels", s.swapWheels, "For when turning comes out mirrored.") { v -> vm.updateSettings { it.copy(swapWheels = v) } }
        SwitchRow("Reverse dome direction", s.invertDome) { v -> vm.updateSettings { it.copy(invertDome = v) } }
        SwitchRow("Drive dome as motor 2", s.domeViaMotor2, "Experimental. Try it if the dome ignores the stick.") { v ->
            vm.updateSettings { it.copy(domeViaMotor2 = v) }
        }
    }
}

@Composable
internal fun BackdropScreen(vm: DroidViewModel) = Page { BackdropSection(vm) }

/** Load your own part drawings over the bundled ones. */
@Composable
internal fun PartArtScreen(vm: DroidViewModel) {
    val art by vm.partArt.collectAsState()
    val use by vm.useArt.collectAsState()
    val report by vm.artReport.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.importArt(it) }
    val covered = art.covered()
    Page {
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
        Fold("File names", "What to call each drawing, and which ones you've loaded", Modifier.padding(top = 12.dp)) {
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

/**
 * What each gamepad control does. The sticks and triggers steer and aren't up for choosing; every button is,
 * from one list of actions. Pressing a button on the pad lights its row, so nobody has to know which one
 * their pad calls R1.
 */
@Composable
internal fun GamepadScreen(vm: DroidViewModel) {
    val binds by vm.padBindings.collectAsState()
    val pressed by vm.padPressed.collectAsState()
    val s by vm.settings.collectAsState()
    val actions = PadAction.entries.groupBy { it.group }.map { (group, list) -> DropdownSection(group, list.map { it to it.label }) }
    Page {
        Hint("Any gamepad Android recognises works as soon as it's paired with the phone. Press a button on it and its row here lights up.")
        Heading("Sticks and triggers")
        Column(Modifier.fillMaxWidth().padding(top = 4.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
            listOf(
                "Left stick" to if (s.mix == MixMode.SPLIT) "Forward and back" else "Drives and steers",
                "Right stick" to if (s.mix == MixMode.SPLIT) "Steers" else "Turns the dome",
                "Triggers" to "Turn the dome, left and right",
            ).forEach { (k, v) ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(k, Modifier.width(110.dp), style = MaterialTheme.typography.labelLarge, color = Batuu.Ochre)
                    Text(v, style = MaterialTheme.typography.bodyMedium, color = Batuu.Canvas)
                }
            }
        }
        Heading("Buttons")
        if (s.mix == MixMode.BUTTONS) Hint("You're driving with buttons, so the D-pad drives, whatever it's set to here.", Modifier.padding(bottom = 4.dp))
        PadButton.entries.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Lamp(pressed == b, Batuu.Ochre, 7.dp, Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.width(8.dp))
                Text(b.label, Modifier.width(132.dp).padding(bottom = 6.dp), style = MaterialTheme.typography.bodyLarge, color = Batuu.Canvas)
                Dropdown(actions, binds[b] ?: PadAction.NONE, { vm.bindPad(b, it) }, Modifier.weight(1f), name = b.label)
            }
        }
        Spacer(Modifier.height(10.dp))
        PlateButton("Back to the usual layout", vm::resetPadBindings, enabled = binds != PadBindings.DEFAULT)
        Spacer(Modifier.height(8.dp))
    }
}
