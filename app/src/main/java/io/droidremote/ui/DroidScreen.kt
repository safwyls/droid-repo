package io.droidremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import io.droidremote.protocol.RoutineBook
import io.droidremote.protocol.RoutineParser
import io.droidremote.protocol.SavedRoutine
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.droidremote.DroidViewModel
import io.droidremote.LightCheck
import io.droidremote.ble.LinkState
import io.droidremote.protocol.RUnitLed
import io.droidremote.roster.Accessory
import io.droidremote.roster.DOME_LIGHT_BITS
import io.droidremote.roster.DomeLights
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.LightSpot
import io.droidremote.roster.SavedDroid

/*
 * The droid itself: its drawing, large, on the backdrop, and what you can do to it from there. It's the
 * first screen the app opens on. Swipe across the drawing to turn the dome, tap the body for a sound and a
 * fitted blaster or jet to light it; the keys beside it do the same and run the routines picked for it (the
 * light keys are on the Lights side of Sound & light). Upright the keys
 * sit under the drawing; sideways the drawing takes the left half and the keys scroll beside it.
 */

@Composable
internal fun DroidScreen(vm: DroidViewModel, onClaim: () -> Unit, onShare: () -> Unit) {
    val on by vm.ledsOn.collectAsState()
    val roster by vm.roster.collectAsState()
    val active = roster.active
    if (active == null) {
        NoDroidsYet(onClaim, vm::planDroid)
        return
    }
    // Editing the build happens right here: the drawing above follows the draft, and the parts take the
    // place of the keys until it's saved or cancelled.
    val edit by vm.buildEdit.collectAsState()
    val draft = edit?.takeIf { it.inPlace && it.address == active.address }
    // picking another droid drops a half-made edit of this one
    LaunchedEffect(edit, active.address) { if (edit?.inPlace == true && edit?.address != active.address) vm.editBuildCancel() }
    val build = draft?.build ?: active.buildOrGuess
    val editor: @Composable ColumnScope.() -> Unit = {
        BuildSheet(build, vm::editBuildChange, Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Cancel", vm::editBuildCancel, Modifier.weight(1f), center = true)
            PlateButton("Save build", vm::editBuildSave, Modifier.weight(2f), tone = Tone.Ochre, center = true)
        }
    }
    val stage: @Composable (Modifier, Modifier) -> Unit = { m, figure ->
      Box(m) {
        DroidStage(
            build, Modifier.fillMaxSize().plate(Batuu.StoneDeep, 12.dp), figure = figure,
            description = "Drawing of ${active.name}. Swipe across it to turn the dome, or use the actions.",
            lit = on,
            onDomeDrag = vm::setDome,
        ) { z ->
            when (z) {
                DroidZone.DOME_LEFT -> vm.nudgeDome(-1)
                DroidZone.DOME_RIGHT -> vm.nudgeDome(1)
                DroidZone.BODY -> vm.playRandom(1)
                else -> z.ledMask?.let(vm::toggleLed)
            }
        }
        // sharing is about the picture, so its key sits on the picture; not while the build is being edited
        if (draft == null) {
            KeyCap(
                onShare, Modifier.align(Alignment.TopEnd).padding(8.dp).semantics { contentDescription = "Share" },
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.Share, tint = Batuu.Canvas) }
        }
      }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                stage(Modifier.weight(1f).fillMaxHeight(), Modifier.padding(vertical = 10.dp).fillMaxHeight())
                if (draft != null) Column(Modifier.weight(1.2f).fillMaxHeight()) { editor() }
                else Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    DroidKeys(vm, active, build)
                }
            }
        } else if (draft != null) {
            // the drawing gives up some height so more of the parts show under it
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                stage(Modifier.fillMaxWidth().height(250.dp), Modifier.padding(vertical = 8.dp).height(234.dp))
                editor()
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                stage(Modifier.fillMaxWidth().height(344.dp), Modifier.padding(vertical = 12.dp).height(320.dp))
                Spacer(Modifier.height(10.dp))
                DroidKeys(vm, active, build)
            }
        }
    }
}

/** Beside the drawing: what it is, the dome, a sound and the accessory, then the routines picked to sit here. */
@Composable
private fun DroidKeys(vm: DroidViewModel, active: SavedDroid, build: DroidBuild) {
    val roster by vm.roster.collectAsState()
    val book by vm.routines.collectAsState()
    val pinned by vm.droidRoutines.collectAsState()
    val running by vm.routineRunning.collectAsState()
    var choosing by rememberSaveable { mutableStateOf(false) }
    val accessory = remember(roster) { vm.accessoryGroup() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(droidKind(active), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
            Hint(if (active.build == null) "This drawing is a guess from its personality chip." else build.dome.words + " dome, " + build.body.words.lowercase() + " body")
        }
        Spacer(Modifier.width(8.dp))
        PlateButton(if (active.build == null) "Fill in its build" else "Edit build", { vm.editBuild(active.address, inPlace = true) })
    }
    Spacer(Modifier.height(10.dp))
    DomeKeys(vm, Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    // every row below is the full width in equal shares, so the keys line up down the screen
    val gap = Arrangement.spacedBy(8.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        PlateButton("Chatter", { vm.playRandom(1) }, Modifier.weight(1f), tone = Tone.Bone, center = true)
        PlateButton("Happy", { vm.playRandom(2) }, Modifier.weight(1f), tone = Tone.Bone, center = true)
        if (accessory != null) {
            PlateButton(if (accessory == 12) "Fire jets" else "Fire blasters", vm::fireAccessory, Modifier.weight(1f), tone = Tone.Ochre, center = true)
        }
    }

    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Routines", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas)
        PlateButton("Choose", { choosing = true }, Modifier.semantics { contentDescription = "Choose routines" })
    }
    Spacer(Modifier.height(6.dp))
    val keys = pinned.mapNotNull(book::find)
    if (keys.isEmpty()) Hint("None picked. Choose which of your routines and the presets sit here.")
    // two to a row, so a long name still fits on its key
    keys.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 8.dp), horizontalArrangement = gap) {
            pair.forEach { r ->
                val on = running == r.name
                val ok = remember(r.text) { RoutineParser.parse(r.text).ok }
                // the one that's running is its own stop key; the rest wait for it
                PlateButton(
                    r.name, { if (on) vm.stopRoutine() else vm.runSaved(r.name) },
                    Modifier.weight(1f).fillMaxHeight().semantics {
                        contentDescription = if (on) "Stop ${r.name}" else "Run ${r.name}"
                        stateDescription = if (on) "running" else ""
                    },
                    tone = Tone.Bone, enabled = on || (ok && running == null), center = true, latched = on, lamp = on,
                )
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Hint("A routine plays once; tap it again to stop it. Write your own on the Routines tab.")
    Spacer(Modifier.height(8.dp))
    if (choosing) RoutinePicker(book, pinned, vm::pinRoutine) { choosing = false }
}

/** Which routines get a key on the Droid screen: the owner's own, then the presets, each with a switch. */
@Composable
private fun RoutinePicker(book: RoutineBook, pinned: List<String>, onPin: (String, Boolean) -> Unit, onDone: () -> Unit) {
    Dialog(onDismissRequest = onDone) {
        Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 14.dp, rivets = true).padding(20.dp)) {
            Text("Routines on the Droid screen", style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas)
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                val rows: @Composable (List<SavedRoutine>) -> Unit = { list ->
                    list.forEach { r -> SwitchRow(r.name, pinned.any { it.equals(r.name, ignoreCase = true) }) { onPin(r.name, it) } }
                }
                Text("Yours", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
                if (book.saved.isEmpty()) Hint("None yet. Write one on the Routines tab and it can go here.") else rows(book.saved)
                Text("Presets", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
                rows(book.all.filter { book.isPreset(it.name) })
            }
            Spacer(Modifier.height(14.dp))
            PlateButton("Done", onDone, tone = Tone.Ochre)
        }
    }
}

/**
 * The light keys, on the Lights side of Sound & light: each dome light where the check saw it, the two in the
 * accessory port, then all of them at once or handed back to the droid.
 */
@Composable
internal fun LightKeys(vm: DroidViewModel, onDomeLights: () -> Unit) {
    val on by vm.ledsOn.collectAsState()
    val checks by vm.domeLights.collectAsState()
    val roster by vm.roster.collectAsState()
    val build = roster.active?.buildOrGuess ?: DroidBuild()
    val gap = Arrangement.spacedBy(8.dp)
    Text("Dome", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
    val dome = build.domeStyle
    // Each light where the check saw it, left to right; lights the dome doesn't show are left off.
    val spots = if (build.line.astromech) DomeLights.spots(dome, checks) else DOME_LIGHT_BITS.associateWith { LightSpot.MID }
    val shown = DOME_LIGHT_BITS.filter { spots[it] != LightSpot.NONE }.sortedBy { spots[it]!!.ordinal }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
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
    Text("Accessory port", Modifier.padding(top = 10.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
    // the two lights in the accessory port, named for what's plugged into it
    val port = when {
        Accessory.JETS in build.accessories -> "jet"
        Accessory.BLASTERS in build.accessories -> "blaster"
        else -> "port"
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        LampToggle("Left $port", on and RUnitLed.ACCESSORY_LEFT != 0, Modifier.weight(1f)) { vm.toggleLed(RUnitLed.ACCESSORY_LEFT) }
        LampToggle("Right $port", on and RUnitLed.ACCESSORY_RIGHT != 0, Modifier.weight(1f)) { vm.toggleLed(RUnitLed.ACCESSORY_RIGHT) }
    }
    Text("All of them", Modifier.padding(top = 10.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
    // all of them at once, or handed back to the droid
    Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        val all = on and RUnitLed.ALL == RUnitLed.ALL
        LampToggle("All lights", all, Modifier.weight(1f)) {
            if (!all) vm.toggleLed(RUnitLed.ALL and on.inv()) else vm.toggleLed(on)
        }
        PlateButton("Auto", { vm.ledsAuto() }, Modifier.weight(1f), tone = Tone.Ochre, center = true)
        PlateButton("Freeze", { vm.allLedsManual() }, Modifier.weight(1f), center = true)
    }
    Hint(
        "Switching a light takes it out of the droid's own animation; Freeze stops the animation where it is and Auto hands every light back. " +
            "The $port lights only show with a blaster or thruster plugged in.",
        Modifier.padding(top = 6.dp),
    )
    // the keys are a guess until this dome shape has been checked once; the check and the unmapped bits are a page away
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Hint(
            if (build.line.astromech && dome !in checks) "Not checked on ${dome.label} domes yet, so the dome keys are a guess."
            else "The light check and the unmapped bits are in the Workshop.",
            Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        PlateButton(if (build.line.astromech && dome !in checks) "Check the lights" else "Dome lights", onDomeLights)
    }
    Spacer(Modifier.height(8.dp))
}

/**
 * Workshop, Dome lights: the once-per-dome check that finds which light shows where, and the probe keys for
 * the bits nobody has mapped. Things most owners do once, so they're a page away from the everyday keys.
 */
@Composable
internal fun DomeLightsScreen(vm: DroidViewModel) {
    val on by vm.ledsOn.collectAsState()
    val roster by vm.roster.collectAsState()
    val checks by vm.domeLights.collectAsState()
    val check by vm.lightCheck.collectAsState()
    val link by vm.linkState.collectAsState()
    val active = roster.active
    val build = active?.buildOrGuess ?: DroidBuild()
    val dome = build.domeStyle
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Heading("Dome light check")
        val c = check
        when {
            c != null -> { Spacer(Modifier.height(4.dp)); LightCheckPanel(c, vm) }
            !build.line.astromech -> Hint("Which lights a BB's head shows isn't known, so all three bits are among the light keys.")
            else -> {
                val checked = dome in checks
                Hint(
                    "Every dome sits over the same three lights, and its openings decide which show through. The check blinks each " +
                        "light on its own and asks where you see it. The answer is kept for every ${dome.label} dome, on any droid.",
                )
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Lamp(checked, Batuu.Verdigris, 7.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (checked) "Checked on ${dome.label} domes" else "Not checked on ${dome.label} domes yet",
                        style = MaterialTheme.typography.bodyLarge, color = Batuu.Canvas,
                    )
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlateButton(if (checked) "Check again" else "Check this dome's lights", vm::startLightCheck, enabled = link == LinkState.READY, tone = if (checked) Tone.Metal else Tone.Ochre)
                    if (checked) PlateButton("Forget", { vm.forgetDomeLights(dome) })
                }
                if (link != LinkState.READY) Hint("Connect to run the check.", Modifier.padding(top = 4.dp))
            }
        }
        Heading("Unmapped bits")
        Hint("The light map comes from one community library, and not every dome has every light. If a light does nothing, try bits 32, 64 and 128 and watch the droid.")
        Spacer(Modifier.height(8.dp))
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
internal fun LampToggle(label: String, lit: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // The lamp is on the key itself, like Parked on Drive, so a row of these lines up with the plain keys.
    KeyCap(
        onClick, modifier.semantics { stateDescription = if (lit) "on" else "off" },
        tone = Tone.Metal, latched = lit, lamp = lit, lampColor = Batuu.Ochre, role = Role.Switch, contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (lit) Batuu.Canvas else Batuu.Dust, maxLines = 1)
    }
}
