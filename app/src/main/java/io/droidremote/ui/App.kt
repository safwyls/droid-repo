package io.droidremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.droidremote.BuildEdit
import io.droidremote.ClaimUi
import io.droidremote.DroidViewModel
import io.droidremote.MixMode
import io.droidremote.PadBindings
import io.droidremote.art.Backdrops
import io.droidremote.ble.LinkState

/**
 * Everywhere the app can show. The five [top] ones sit on the navigation bar; the rest are pages that open
 * over one of them, with a back key, from the Workshop menu or from the screen they belong to.
 */
enum class Dest(val title: String, val glyph: Glyph? = null) {
    Droid("Droid", Glyph.Droid),
    Drive("Drive", Glyph.Drive),
    Sounds("Sound & light", Glyph.Sounds),
    Routines("Routines", Glyph.Routines),
    Workshop("Workshop", Glyph.Workshop),
    Droids("Your droids"),
    Share("Share your droid"),
    RoutineEdit("Edit routine"),
    Sticks("Driving"),
    Motors("Motors and wiring"),
    DomeLights("Dome lights"),
    Backdrop("Backdrop"),
    PartArt("Part art"),
    Gamepad("Gamepad"),
    Beacons("Beacons"),
    Console("Console");

    val top get() = glyph != null

    /** The navigation bar item a page opens over when the app starts on it. */
    val home get() = when (this) {
        RoutineEdit -> Routines
        Droids, Share -> Droid
        else -> if (top) this else Workshop
    }

    companion object {
        val TOP = entries.filter { it.top }
    }
}

@Composable
fun App(vm: DroidViewModel, permissionsOk: Boolean, start: Dest? = null, requestPermissions: () -> Unit) {
    val roster by vm.roster.collectAsState()
    val claim by vm.claim.collectAsState()
    val buildEdit by vm.buildEdit.collectAsState()
    var tab by rememberSaveable { mutableStateOf(start?.home ?: Dest.Droid) }
    var page by rememberSaveable { mutableStateOf(start?.takeUnless { it.top }) }
    val partArt by vm.drawingArt.collectAsState()
    val backdrop by vm.backdrop.collectAsState()
    val running by vm.routineRunning.collectAsState()
    val beacon by vm.beaconActive.collectAsState()
    val shown = page ?: tab
    // a build edited in place on the Droid screen is part of that screen, not a sheet over the app
    val sheet = buildEdit?.takeUnless { it.inPlace }
    val overlay = claim != null || sheet != null

    // Back: out of a page, then to the droid, then out of the app.
    BackHandler(enabled = !overlay && page == null && tab != Dest.Droid) { tab = Dest.Droid }
    BackHandler(enabled = !overlay && page != null) { page = null }
    BackHandler(enabled = claim == null && (sheet != null || (buildEdit != null && shown == Dest.Droid))) { vm.editBuildCancel() }
    BackHandler(enabled = claim != null) { vm.claimBack() }

    val claimOrAsk = { if (permissionsOk) vm.beginClaim() else requestPermissions() }
    // each screen keeps its scroll position and its own choices while another one is showing
    val screens = rememberSaveableStateHolder()

    CompositionLocalProvider(LocalPartArt provides partArt.takeIf { !it.isEmpty }, LocalBackdrop provides backdrop) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Batuu.Stone).grit().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val c = claim
            val e = sheet
            if (c != null) {
                ClaimRoute(vm, c)
                return@BoxWithConstraints
            }
            if (e != null) {
                BuildEditRoute(vm, e)
                return@BoxWithConstraints
            }
            // sideways, or on a tablet, the bar becomes a rail so the screen keeps its height
            val rail = maxWidth > maxHeight || maxWidth >= 600.dp
            Row(Modifier.fillMaxSize()) {
                if (rail && page == null) NavRail(tab) { tab = it }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val p = page
                    if (p != null) PageBar(p.title) { page = null }
                    else DroidBar(vm, onDroids = { page = Dest.Droids }, onConnect = {
                        when {
                            !permissionsOk -> requestPermissions()
                            roster.active?.claimed == true -> vm.connectActive()
                            // nothing claimed, or a droid built ahead of its claim: the claim fills it in
                            else -> vm.beginClaim(roster.active?.address)
                        }
                    })
                    if (!permissionsOk) PermissionBanner(requestPermissions)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        screens.SaveableStateProvider(shown) {
                            when (shown) {
                                Dest.Droid -> DroidScreen(vm, onClaim = claimOrAsk, onShare = { page = Dest.Share })
                                Dest.Drive -> DriveScreen(vm, onTune = { page = Dest.Sticks }, onClaim = claimOrAsk)
                                Dest.Sounds -> SoundScreen(vm, onDomeLights = { page = Dest.DomeLights })
                                Dest.Share -> ShareScreen(vm)
                                Dest.DomeLights -> DomeLightsScreen(vm)
                                Dest.Routines -> RoutinesScreen(vm) { page = Dest.RoutineEdit }
                                Dest.Workshop -> WorkshopScreen(vm) { page = it }
                                Dest.Droids -> DroidsScreen(vm, permissionsOk, requestPermissions)
                                Dest.RoutineEdit -> RoutineEditScreen(vm) { page = null }
                                Dest.Sticks -> SticksScreen(vm)
                                Dest.Motors -> MotorsScreen(vm)
                                Dest.Backdrop -> BackdropScreen(vm)
                                Dest.PartArt -> PartArtScreen(vm)
                                Dest.Gamepad -> GamepadScreen(vm)
                                Dest.Beacons -> BeaconsScreen(vm)
                                Dest.Console -> ConsoleScreen(vm)
                            }
                        }
                    }
                    // Whatever is still going on, with its Stop, wherever you've wandered off to. Drive and the
                    // editor have their own Stop for a routine.
                    running?.let { if (shown != Dest.Drive && shown != Dest.RoutineEdit) StatusStrip("Running $it", "Stop routine", vm::stopRoutine) }
                    beacon?.let { StatusStrip("Broadcasting $it", "Stop beacon", vm::stopBeacon) }
                    if (!rail && page == null) NavBar(tab) { tab = it }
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
        planName = c.planFor?.let { roster.find(it)?.name },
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
        Hairline()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            BuildStage(e.build, vm::editBuildChange, e.name) {
                PlateButton("Save build", vm::editBuildSave, Modifier.fillMaxWidth(), tone = Tone.Ochre, center = true)
            }
        }
    }
}

// ---------------------------------------------------------------- bars

/**
 * The bar over the five main screens: which droid the controls go to and whether it's linked, with the key
 * that links it. Tapping the droid opens the list of droids, to pick another or claim one.
 */
@Composable
private fun DroidBar(vm: DroidViewModel, onDroids: () -> Unit, onConnect: () -> Unit) {
    val state by vm.linkState.collectAsState()
    val roster by vm.roster.collectAsState()
    val active = roster.active
    val status = when (state) {
        LinkState.DISCONNECTED -> when {
            active == null -> "No droid claimed yet"
            !active.claimed -> "Not claimed yet"
            else -> "Not connected"
        }
        LinkState.CONNECTING -> "Connecting"
        LinkState.HANDSHAKING -> "Pairing"
        LinkState.READY -> "Connected"
    } + if (active?.parked == true) ", parked" else ""
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = "Choose a droid", onClick = onDroids)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // the droid's own face on the bar of every screen, not only where its lights are
            // (its name is beside it, so a screen reader is spared the picture)
            active?.buildOrGuess?.let { b ->
                Box(Modifier.clearAndSetSemantics { }) { DroidFigure(b, Modifier.height(44.dp)) }
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    active?.name ?: "Droid Repo", style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Lamp(state != LinkState.DISCONNECTED, if (state == LinkState.READY) Batuu.Verdigris else Batuu.Ochre, 7.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        status, style = MaterialTheme.typography.bodyMedium,
                        color = if (state == LinkState.READY) Batuu.Verdigris else Batuu.Dust, maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            GlyphIcon(Glyph.Down, tint = Batuu.Dust)
        }
        Spacer(Modifier.width(8.dp))
        when {
            state != LinkState.DISCONNECTED -> PlateButton("Disconnect", { vm.disconnect() })
            active == null -> PlateButton("Claim a droid", onConnect, tone = Tone.Ochre)
            !active.claimed -> PlateButton("Claim it", onConnect, tone = Tone.Ochre)
            else -> PlateButton("Connect", onConnect, tone = Tone.Ochre)
        }
    }
    Hairline()
}

/** The bar over a page: back, and what the page is. */
@Composable
private fun PageBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        KeyCap(onBack, Modifier.semantics { contentDescription = "Back" }, contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Back, tint = Batuu.Canvas)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            title, Modifier.weight(1f).padding(bottom = 6.dp), style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    Hairline()
}

@Composable
private fun PermissionBanner(requestPermissions: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).plate(Batuu.Panel).padding(12.dp),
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

/** Something still running in the background, and the key that stops it. */
@Composable
private fun StatusStrip(text: String, stopLabel: String, onStop: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).plate(Batuu.VerdigrisDeep, 10.dp).padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lamp(true, Batuu.Verdigris, 7.dp, Modifier.padding(bottom = 4.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text, Modifier.weight(1f).padding(bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        PlateButton("Stop", onStop, Modifier.semantics { contentDescription = stopLabel }, tone = Tone.Oxide)
    }
}

@Composable
private fun NavBar(selected: Dest, onSelect: (Dest) -> Unit) {
    Column {
        Hairline()
        NavigationBar(containerColor = Batuu.StoneDeep.copy(alpha = 0.55f), tonalElevation = 0.dp, windowInsets = WindowInsets(0, 0, 0, 0)) {
            Dest.TOP.forEach { d ->
                NavigationBarItem(
                    selected = d == selected,
                    onClick = { onSelect(d) },
                    icon = { GlyphIcon(d.glyph!!) },
                    label = { Text(d.title, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Batuu.Soot, selectedTextColor = Batuu.Canvas, indicatorColor = Batuu.Ochre,
                        unselectedIconColor = Batuu.Dust, unselectedTextColor = Batuu.Dust,
                    ),
                )
            }
        }
    }
}

@Composable
private fun NavRail(selected: Dest, onSelect: (Dest) -> Unit) {
    Row(Modifier.fillMaxHeight()) {
        NavigationRail(containerColor = Batuu.StoneDeep.copy(alpha = 0.55f), windowInsets = WindowInsets(0, 0, 0, 0)) {
            Spacer(Modifier.weight(1f))
            Dest.TOP.forEach { d ->
                NavigationRailItem(
                    selected = d == selected,
                    onClick = { onSelect(d) },
                    icon = { GlyphIcon(d.glyph!!) },
                    label = { Text(d.title, maxLines = 1) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = Batuu.Soot, selectedTextColor = Batuu.Canvas, indicatorColor = Batuu.Ochre,
                        unselectedIconColor = Batuu.Dust, unselectedTextColor = Batuu.Dust,
                    ),
                )
            }
            Spacer(Modifier.weight(1f))
        }
        Box(Modifier.fillMaxHeight().width(1.dp).background(Batuu.Edge.copy(alpha = 0.6f)))
    }
}

// ---------------------------------------------------------------- Workshop

/**
 * Everything that isn't a control you reach for while playing, as a short menu: each row says what it's set to
 * and opens a page of its own.
 */
@Composable
internal fun WorkshopScreen(vm: DroidViewModel, open: (Dest) -> Unit) {
    val roster by vm.roster.collectAsState()
    val s by vm.settings.collectAsState()
    val backdrop by vm.backdrop.collectAsState()
    val art by vm.partArt.collectAsState()
    val useArt by vm.useArt.collectAsState()
    val beacon by vm.beaconActive.collectAsState()
    val domeLights by vm.domeLights.collectAsState()
    val pad by vm.padBindings.collectAsState()
    val active = roster.active
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
        MenuGroup("Droids") {
            MenuRow(
                "Your droids",
                when (roster.droids.size) {
                    0 -> "None claimed yet"
                    1 -> "1 claimed"
                    else -> "${roster.droids.size} claimed, ${active?.name ?: "none"} selected"
                },
            ) { open(Dest.Droids) }
            Hairline()
            MenuRow(
                "Motors and wiring",
                "${active?.name?.let { "$it: s" } ?: "S"}tart power ${s.driveStart} drive, ${s.domeStart} dome",
            ) { open(Dest.Motors) }
            Hairline()
            val dome = active?.buildOrGuess?.takeIf { it.line.astromech }?.domeStyle
            MenuRow(
                "Dome lights",
                when {
                    dome == null -> "The light check, and the unmapped bits"
                    dome in domeLights -> "Checked on ${dome.label} domes"
                    else -> "Not checked on ${dome.label} domes yet"
                },
            ) { open(Dest.DomeLights) }
        }
        MenuGroup("Controls") {
            MenuRow(
                "Driving",
                listOf(
                    mixLabel(s.mix),
                    if (s.digitalDrive) "drives like the remote" else "speed follows the stick",
                ).joinToString(", "),
            ) { open(Dest.Sticks) }
            Hairline()
            val changed = pad.count { (b, a) -> PadBindings.DEFAULT[b] != a }
            MenuRow("Gamepad", if (changed == 0) "What each button does; the usual layout" else "What each button does; $changed changed") { open(Dest.Gamepad) }
        }
        MenuGroup("Scene") {
            MenuRow(
                "Backdrop",
                when (backdrop.id) {
                    Backdrops.NONE -> "None"
                    Backdrops.OWN -> "Your photo"
                    else -> Backdrops.photo(backdrop.id)?.label ?: "None"
                },
            ) { open(Dest.Backdrop) }
            Hairline()
            MenuRow(
                "Part art",
                when {
                    art.isEmpty -> "The bundled drawings"
                    useArt -> "${art.pieces.size} of your own drawings"
                    else -> "The bundled drawings; yours are switched off"
                },
            ) { open(Dest.PartArt) }
        }
        MenuGroup("Park") {
            MenuRow("Beacons", beacon?.let { "Broadcasting $it" } ?: "Make droids nearby react as they do in the park") { open(Dest.Beacons) }
        }
        MenuGroup("Bench") {
            Box(Modifier.padding(horizontal = 14.dp)) {
                SwitchRow("Chirp on connect", s.chirpOnConnect) { v -> vm.updateSettings { it.copy(chirpOnConnect = v) } }
            }
            Hairline()
            MenuRow("Console", "Raw frames and what the droid sends back") { open(Dest.Console) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

internal fun mixLabel(m: MixMode) = when (m) {
    // short enough to sit three across beside the settings key
    MixMode.ARCADE -> "1 stick"
    MixMode.SPLIT -> "2 sticks"
    MixMode.BUTTONS -> "Buttons"
}

/** A hairline between rows and under bars. */
@Composable
internal fun Hairline(color: Color = Batuu.Edge.copy(alpha = 0.6f)) = Box(Modifier.fillMaxWidth().height(1.dp).background(color))
