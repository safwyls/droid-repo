package io.droidremote.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.droidremote.ClaimStep
import io.droidremote.ble.LinkState
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import io.droidremote.roster.rssiToRadius
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** One droid on the scanner. */
data class Blip(val address: String, val label: String, val detail: String, val rssi: Int, val claimedName: String?)

/** What the claim screens show; built from view-model state so the screens stay previewable. */
data class ClaimView(
    val step: ClaimStep,
    val title: String = "",
    val detail: String = "",
    val name: String = "",
    val boltSeated: Boolean = false,
    val build: DroidBuild = DroidBuild(),
    val buildSkipped: Boolean = false,
    val personality: Int = 0,
    /** Set when the claim is for a droid built beforehand: the real one takes over its name and build. */
    val planName: String? = null,
)

class ClaimActions(
    val pick: (String) -> Unit = {},
    val chirp: () -> Unit = {},
    val flash: () -> Unit = {},
    val confirm: () -> Unit = {},
    val reject: () -> Unit = {},
    val retryLink: () -> Unit = {},
    val boltSeated: () -> Unit = {},
    val setName: (String) -> Unit = {},
    val suggestName: () -> Unit = {},
    val save: () -> Unit = {},
    val back: () -> Unit = {},
    val cancel: () -> Unit = {},
    val rescan: () -> Unit = {},
    val setBuild: (DroidBuild) -> Unit = {},
    val buildDone: () -> Unit = {},
    val skipBuild: () -> Unit = {},
)

@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        runCatching {
            android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun ClaimScreen(
    view: ClaimView,
    blips: List<Blip>,
    scanning: Boolean,
    link: LinkState,
    actions: ClaimActions,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                view.planName?.let { "Claim $it" } ?: "Claim a droid", Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas, maxLines = 1,
            )
            PlateButton(if (view.step == ClaimStep.SCAN) "Cancel" else "Back", actions.back)
        }
        StepRail(view.step)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (view.step) {
                ClaimStep.SCAN -> ScanStep(blips, scanning, reducedMotion, actions, view.planName)
                ClaimStep.IDENTIFY -> IdentifyStep(view, link, actions)
                ClaimStep.BOLT -> BoltStep(view, link, actions)
                ClaimStep.BUILD -> BuildStep(view, actions)
                ClaimStep.TAG -> TagStep(view, actions)
            }
        }
    }
}

/** The steps really are a sequence, so they're numbered. */
@Composable
private fun StepRail(step: ClaimStep) {
    val steps = listOf(ClaimStep.SCAN to "Find", ClaimStep.IDENTIFY to "Identify", ClaimStep.BOLT to "Bolt", ClaimStep.BUILD to "Build", ClaimStep.TAG to "Tag")
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        steps.forEachIndexed { i, (s, label) ->
            val current = s == step
            val done = s.ordinal < step.ordinal
            Row(
                Modifier.weight(1f).heightIn(min = 36.dp)
                    .then(if (current) Modifier.plate(Batuu.Ochre, 5.dp) else Modifier.plate(Batuu.Panel, 5.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    "${i + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    color = when { current -> Batuu.Soot; done -> Batuu.Verdigris; else -> Batuu.Dust },
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = when { current -> Batuu.Soot; done -> Batuu.Canvas; else -> Batuu.Dust },
                )
            }
        }
    }
    Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(1.dp).background(Batuu.Edge.copy(alpha = 0.6f)))
}

// ---------------------------------------------------------------- 1. scanner

@Composable
private fun ScanStep(blips: List<Blip>, scanning: Boolean, reducedMotion: Boolean, actions: ClaimActions, planName: String? = null) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (planName != null) {
            Hint("The droid you pick becomes $planName and keeps the build you gave it.")
            Spacer(Modifier.height(6.dp))
        }
        Hint("Switch the droid on and its remote off. Closer droids sit nearer the centre. Tap one to pick it.")
        Spacer(Modifier.height(10.dp))
        Radar(blips, scanning && !reducedMotion, Modifier.widthIn(max = 360.dp).fillMaxWidth(), actions.pick)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Lamp(scanning, Batuu.Ochre, 7.dp)
            Spacer(Modifier.width(7.dp))
            Text(
                when {
                    !scanning -> "Scanner off"
                    blips.isEmpty() -> "Listening for droids"
                    blips.size == 1 -> "1 droid in range"
                    else -> "${blips.size} droids in range"
                },
                style = MaterialTheme.typography.bodyMedium, color = if (scanning) Batuu.Ochre else Batuu.Dust,
            )
            if (!scanning) {
                Spacer(Modifier.width(10.dp))
                PlateButton("Scan again", actions.rescan, tone = Tone.Ochre)
            }
        }
        Spacer(Modifier.height(6.dp))
        blips.forEach { b ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    .plate(Batuu.Panel, 8.dp)
                    .clickable(role = Role.Button) { actions.pick(b.address) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(b.claimedName ?: b.label, style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
                    Text(
                        if (b.claimedName != null) "Already yours. Tap to connect." else b.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (b.claimedName != null) Batuu.Verdigris else Batuu.Dust,
                    )
                }
                Text(signalWord(b.rssi), style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
            }
        }
    }
}

private fun signalWord(rssi: Int) = when {
    rssi >= -55 -> "Right here"
    rssi >= -70 -> "Close"
    rssi >= -85 -> "Nearby"
    else -> "Faint"
}

/** Stable bearing per droid so blips don't jump around between scan results. */
private fun bearing(address: String): Float = ((address.hashCode().toLong() and 0xFFFF) % 360).toFloat()

@Composable
private fun Radar(blips: List<Blip>, sweeping: Boolean, modifier: Modifier, onPick: (String) -> Unit) {
    val measurer = rememberTextMeasurer()
    val pick by rememberUpdatedState(onPick)
    val current by rememberUpdatedState(blips)
    val sweep = if (sweeping) {
        val t = rememberInfiniteTransition(label = "sweep")
        t.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart), label = "angle").value
    } else -90f
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp)

    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { contentDescription = "Droid scanner. ${blips.size} in range; the list below has the same droids." }
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val r = min(size.width, size.height) / 2f * 0.92f
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val hit = current.minByOrNull { b ->
                        val a = Math.toRadians(bearing(b.address).toDouble())
                        val rr = rssiToRadius(b.rssi) * r
                        val bp = c + Offset((cos(a) * rr).toFloat(), (sin(a) * rr).toFloat())
                        (bp - p).getDistance()
                    }
                    if (hit != null) {
                        val a = Math.toRadians(bearing(hit.address).toDouble())
                        val rr = rssiToRadius(hit.rssi) * r
                        val bp = c + Offset((cos(a) * rr).toFloat(), (sin(a) * rr).toFloat())
                        if ((bp - p).getDistance() < 36.dp.toPx()) pick(hit.address)
                    }
                }
            },
    ) {
        val r = min(size.width, size.height) / 2f * 0.92f
        val c = Offset(size.width / 2f, size.height / 2f)
        val px = 1.dp.toPx()

        // housing and screen
        drawCircle(Color.Black.copy(alpha = 0.45f), r * 1.07f, c + Offset(px, px * 2))
        drawCircle(Batuu.PanelHi, r * 1.07f, c)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF1F2A25), Color(0xFF151B18)), c, r), r, c)
        drawCircle(Color.Black.copy(alpha = 0.6f), r, c, style = Stroke(px * 2))
        // range rings and crosshair
        val grid = Batuu.Verdigris.copy(alpha = 0.18f)
        listOf(0.25f, 0.5f, 0.75f).forEach { f -> drawCircle(grid, r * f, c, style = Stroke(px)) }
        drawLine(grid, c - Offset(r, 0f), c + Offset(r, 0f), px)
        drawLine(grid, c - Offset(0f, r), c + Offset(0f, r), px)
        for (i in 0 until 72) {
            val a = Math.toRadians(i * 5.0)
            val len = if (i % 6 == 0) 8.dp.toPx() else 4.dp.toPx()
            val o = Offset(cos(a).toFloat(), sin(a).toFloat())
            drawLine(Batuu.Ochre.copy(alpha = if (i % 6 == 0) 0.7f else 0.3f), c + o * (r * 1.065f), c + o * (r * 1.065f - len), px)
        }
        // sweep: a fading wedge trailing the beam
        if (sweeping) {
            rotate(sweep, c) {
                val wedge = Path().apply {
                    moveTo(c.x, c.y)
                    arcTo(androidx.compose.ui.geometry.Rect(c, r), -50f, 50f, false)
                    close()
                }
                drawPath(
                    wedge,
                    Brush.sweepGradient(
                        0f to Color.Transparent, 0.86f to Color.Transparent,
                        1f to Batuu.Verdigris.copy(alpha = 0.38f), center = c,
                    ),
                )
                drawLine(Batuu.Verdigris.copy(alpha = 0.8f), c, c + Offset(r, 0f), px * 1.5f)
            }
        }
        // you
        drawCircle(Batuu.Canvas.copy(alpha = 0.8f), 3.dp.toPx(), c)
        drawCircle(Batuu.Canvas.copy(alpha = 0.25f), 7.dp.toPx(), c, style = Stroke(px))

        // droids
        current.forEach { b ->
            val deg = bearing(b.address)
            val a = Math.toRadians(deg.toDouble())
            val p = c + Offset((cos(a) * rssiToRadius(b.rssi) * r).toFloat(), (sin(a) * rssiToRadius(b.rssi) * r).toFloat())
            // brightest just after the beam passes
            val behind = ((sweep - deg) % 360f + 360f) % 360f
            val glow = if (sweeping) 0.45f + 0.55f * (1f - (behind / 300f).coerceIn(0f, 1f)) else 1f
            val col = if (b.claimedName != null) Batuu.Verdigris else Batuu.Ochre
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.5f * glow), Color.Transparent), p, 16.dp.toPx()), 16.dp.toPx(), p)
            drawCircle(col.copy(alpha = glow), 5.dp.toPx(), p)
            val text = b.claimedName ?: b.label
            val layout = measurer.measure(text, labelStyle.copy(color = col.copy(alpha = 0.55f + 0.45f * glow)))
            val tx = (p.x - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            val ty = if (p.y + 9.dp.toPx() + layout.size.height < c.y + r) p.y + 9.dp.toPx() else p.y - 9.dp.toPx() - layout.size.height
            drawText(layout, topLeft = Offset(tx, ty))
        }
    }
}

// ---------------------------------------------------------------- 2. identify

@Composable
private fun IdentifyStep(view: ClaimView, link: LinkState, actions: ClaimActions) {
    val ready = link == LinkState.READY
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 12.dp, rivets = true).padding(18.dp)) {
            Text(view.title, style = MaterialTheme.typography.headlineSmall, color = Batuu.Canvas)
            if (view.detail.isNotEmpty()) Text(view.detail, style = MaterialTheme.typography.bodyLarge, color = Batuu.Dust)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lamp(
                    lit = link != LinkState.DISCONNECTED,
                    color = if (ready) Batuu.Verdigris else Batuu.Ochre,
                    size = 8.dp,
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    when (link) {
                        LinkState.READY -> "Linked"
                        LinkState.DISCONNECTED -> "Link lost"
                        else -> "Linking"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (ready) Batuu.Verdigris else if (link == LinkState.DISCONNECTED) Batuu.OxideHi else Batuu.Ochre,
                )
                if (link == LinkState.DISCONNECTED) {
                    Spacer(Modifier.weight(1f))
                    PlateButton("Try again", actions.retryLink)
                }
            }
        }
        Heading("Is this the one?")
        Hint("If there's more than one droid around, make this one chirp or flash so you know which you've picked.")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Make it chirp", actions.chirp, Modifier.weight(1f), enabled = ready)
            PlateButton("Flash its lights", actions.flash, Modifier.weight(1f), enabled = ready)
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("That's my droid", actions.confirm, Modifier.weight(1f), tone = Tone.Ochre, enabled = ready)
            PlateButton("Not this one", actions.reject, Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------- 3. restraining bolt

@Composable
private fun BoltStep(view: ClaimView, link: LinkState, actions: ClaimActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (view.boltSeated) "Bolt seated" else "Fit a restraining bolt",
            Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, color = Batuu.Canvas,
        )
        Hint(
            if (view.boltSeated) "It's waking up. Listen for the activation call."
            else "Press and hold the bolt until it seats. The droid wakes up when it's done.",
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        RestrainingBolt(view.boltSeated, enabled = link == LinkState.READY, onSeated = actions.boltSeated,
            modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        if (link != LinkState.READY && !view.boltSeated) {
            Text("Waiting for the link before the bolt will seat.", style = MaterialTheme.typography.bodyMedium, color = Batuu.Ochre)
        }
    }
}

@Composable
fun RestrainingBolt(seated: Boolean, enabled: Boolean, onSeated: () -> Unit, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(if (seated) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val done by rememberUpdatedState(onSeated)

    // a tick every eighth of a turn while the bolt winds in
    LaunchedEffect(seated) {
        if (seated) return@LaunchedEffect
        snapshotFlow { (progress.value * 8).toInt() }.distinctUntilChanged().collect { step ->
            if (step in 1..7) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics {
                role = Role.Button
                contentDescription = if (seated) "Restraining bolt, seated" else "Restraining bolt. Press and hold to seat it."
                if (!seated && enabled) onClick(label = "Seat the bolt") { done(); true }
            }
            .pointerInput(seated, enabled) {
                if (seated || !enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    val wind = scope.launch {
                        progress.animateTo(1f, tween(((1f - progress.value) * 1700).toInt().coerceAtLeast(1), easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        done()
                    }
                    waitForUpOrCancellation()
                    if (progress.value < 1f) {
                        wind.cancel()
                        scope.launch { progress.animateTo(0f, tween(380)) }
                    }
                }
            },
    ) {
        val p = if (seated) 1f else progress.value
        val r = min(size.width, size.height) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val px = 1.dp.toPx()
        val ringR = r * 0.92f
        val ringW = 7.dp.toPx()

        // progress ring
        drawCircle(Batuu.StoneDeep, ringR, c, style = Stroke(ringW))
        val arcCol = if (seated) Batuu.Verdigris else Batuu.Ochre
        if (p > 0f) {
            drawArc(arcCol, -90f, 360f * p, false, c - Offset(ringR, ringR), Size(ringR * 2, ringR * 2), style = Stroke(ringW))
        }
        if (seated) drawCircle(Brush.radialGradient(listOf(Batuu.Verdigris.copy(alpha = 0.28f), Color.Transparent), c, r), r, c)

        // bolt body: sinks slightly as it seats
        val bodyR = r * (0.74f - 0.05f * p)
        drawCircle(Color.Black.copy(alpha = 0.55f - 0.3f * p), bodyR, c + Offset(px * 2, px * (5f - 3f * p)))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF6E665B), Batuu.PanelHi, Color(0xFF2F2A25)), c - Offset(bodyR * 0.35f, bodyR * 0.4f), bodyR * 1.6f), bodyR, c)
        listOf(0.86f, 0.66f).forEach { f -> drawCircle(Color.Black.copy(alpha = 0.35f), bodyR * f, c, style = Stroke(px * 1.5f)) }
        listOf(0.84f, 0.64f).forEach { f -> drawCircle(Batuu.Canvas.copy(alpha = 0.10f), bodyR * f, c, style = Stroke(px)) }

        rotate(300f * p, c) {
            // grip notches around the rim
            for (i in 0 until 6) {
                val a = Math.toRadians(i * 60.0)
                val o = Offset(cos(a).toFloat(), sin(a).toFloat())
                drawLine(Batuu.StoneDeep, c + o * (bodyR * 0.9f), c + o * (bodyR * 0.99f), px * 4, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            // hex socket
            val hex = Path().apply {
                for (i in 0 until 6) {
                    val a = Math.toRadians(i * 60.0 + 30.0)
                    val pt = c + Offset(cos(a).toFloat(), sin(a).toFloat()) * (bodyR * 0.32f)
                    if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                close()
            }
            drawPath(hex, Color(0xFF181411))
            drawPath(hex, Batuu.Canvas.copy(alpha = 0.12f), style = Stroke(px))
            // indicator stripe
            drawLine(arcCol, c + Offset(0f, -bodyR * 0.42f), c + Offset(0f, -bodyR * 0.6f), px * 3)
        }
        // scuffs on the cap
        drawLine(Batuu.Canvas.copy(alpha = 0.10f), c + Offset(-bodyR * 0.5f, bodyR * 0.2f), c + Offset(-bodyR * 0.15f, bodyR * 0.42f), px)
        drawLine(Batuu.Canvas.copy(alpha = 0.08f), c + Offset(bodyR * 0.3f, -bodyR * 0.55f), c + Offset(bodyR * 0.52f, -bodyR * 0.38f), px)
    }
}

// ---------------------------------------------------------------- 4. build sheet

@Composable
private fun BuildStep(view: ClaimView, actions: ClaimActions) {
    BuildStage(view.build, actions.setBuild, view.name) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton("Skip for now", actions.skipBuild, Modifier.weight(1f), center = true)
            PlateButton("That's how it looks", actions.buildDone, Modifier.weight(1.4f), tone = Tone.Ochre, center = true)
        }
    }
}

// ---------------------------------------------------------------- 5. tag

@Composable
private fun TagStep(view: ClaimView, actions: ClaimActions) {
    val date = remember { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        // With a build sheet the tag names the line; a colour chip is still worth saying.
        val line = if (view.buildSkipped) view.title else listOfNotNull(
            view.build.line.label,
            view.title.takeIf { DroidLine.fromPersonality(view.personality) == null && view.title.isNotBlank() }?.let { "$it chip" },
        ).joinToString(", ")
        ClaimTag(view.name.ifBlank { "Unnamed" }, line, view.detail, date, build = view.build.takeUnless { view.buildSkipped })
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = view.name,
            onValueChange = actions.setName,
            singleLine = true,
            label = { Text("Name", color = Batuu.Dust) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Batuu.Canvas),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors(),
            shape = MaterialTheme.shapes.small,
        )
        Spacer(Modifier.height(8.dp))
        PlateButton("Suggest a designation", actions.suggestName)
        Spacer(Modifier.height(18.dp))
        PlateButton("Save to your droids", actions.save, Modifier.fillMaxWidth(), tone = Tone.Ochre, enabled = view.name.isNotBlank(), style = MaterialTheme.typography.titleLarge, center = true)
    }
}

/** A stamped claim tag with a punched hole, like a lot ticket hung on the droid's leg. */
@Composable
fun ClaimTag(name: String, line: String, detail: String, date: String, modifier: Modifier = Modifier, build: DroidBuild? = null) {
    Row(
        modifier.fillMaxWidth().plate(Batuu.Ochre, 14.dp, rivets = false).padding(start = 8.dp, end = 18.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(34.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(Batuu.Stone, 9.dp.toPx(), c)
            drawCircle(Batuu.OchreDeep, 9.dp.toPx(), c, style = Stroke(2.dp.toPx()))
            drawCircle(Color.Black.copy(alpha = 0.3f), 9.dp.toPx(), c + Offset(0f, 1.dp.toPx()), style = Stroke(1.dp.toPx()))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.displaySmall, color = Batuu.Soot, maxLines = 1)
            Text(listOf(line, detail).filter { it.isNotBlank() }.joinToString(", "), style = MaterialTheme.typography.titleSmall, color = Batuu.Soot)
            Text("Claimed $date", style = MaterialTheme.typography.bodySmall, color = Batuu.Soot.copy(alpha = 0.75f))
        }
        if (build != null) {
            Spacer(Modifier.width(8.dp))
            DroidFigure(build, Modifier.height(76.dp), description = "Drawing of $name")
        }
    }
}

