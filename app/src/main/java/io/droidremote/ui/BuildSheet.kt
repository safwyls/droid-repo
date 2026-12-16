package io.droidremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import io.droidremote.roster.BodyStyle
import io.droidremote.roster.PartsCatalog
import io.droidremote.roster.Slot
import io.droidremote.roster.Accessory
import io.droidremote.roster.CenterStyle
import io.droidremote.roster.DomeStyle
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import io.droidremote.roster.LegStyle
import io.droidremote.roster.Paint
import io.droidremote.roster.PartColors
import io.droidremote.roster.RTool
import io.droidremote.roster.Swatch

private val ACCESSORY_HINT = mapOf(
    Accessory.JETS to "Light up from the accessory port. Swaps out the blasters.",
    Accessory.BLASTERS to "Light up from the accessory port. Swaps out the jets.",
    Accessory.PANELS to "Stick-on panels on the body",
    Accessory.TOW_CABLE to "Hooks on the back, with a crate",
    Accessory.DETAIL to "The two pills across the top of an R body",
    Accessory.STRIPS to "Stripes along the body",
    Accessory.ARMS to "Jointed arms out of the dome",
    Accessory.ANTENNA to "Chopper's antenna, on top of the dome",
    Accessory.EXTENDER to "Goes on over the bottom of the body. Pair it with R side legs.",
)

/**
 * The build sheet with a live drawing. Portrait stacks the drawing over the sheet; landscape puts them side
 * by side. [actions] fills the bar along the bottom.
 */
@Composable
fun BuildStage(build: DroidBuild, onChange: (DroidBuild) -> Unit, name: String, actions: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight * 1.1f
        val figureHeight = maxHeight * 0.32f
        val figure = @Composable { m: Modifier ->
            Box(m.background(Batuu.StoneDeep.copy(alpha = 0.5f)).padding(10.dp), contentAlignment = Alignment.Center) {
                DroidFigure(build, Modifier.fillMaxHeight(), description = "Drawing of ${name.ifBlank { "the droid" }} as built")
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                figure(Modifier.weight(0.42f).fillMaxHeight())
                Column(Modifier.weight(0.58f).fillMaxHeight()) {
                    BuildSheet(build, onChange, Modifier.weight(1f))
                    Box(Modifier.padding(12.dp)) { actions() }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                figure(Modifier.fillMaxWidth().height(figureHeight))
                BuildSheet(build, onChange, Modifier.weight(1f))
                Box(Modifier.padding(12.dp)) { actions() }
            }
        }
    }
}

@Composable
fun BuildSheet(build: DroidBuild, onChange: (DroidBuild) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text("Line", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
        Spacer(Modifier.height(6.dp))
        Selector(DroidLine.entries.map { it to it.short }, build.line, { onChange(build.withLine(it)) })
        Hint(
            if (build.line.astromech) "Pick the parts you built it from. R, C and A-LT parts fit each other. If yours isn't here, paint your own."
            else "Droid Depot changes its colors often: pick the closest.",
            Modifier.padding(top = 6.dp),
        )

        if (build.line.astromech) {
            SlotBlock(Slot.DOME, build, onChange) {
                ChoiceGrid(DomeStyle.entries.map { it to it.label }, build.domeStyle, { onChange(build.copy(domeStyle = it)) }, columns = 3)
                PaintRow("Color", build.dome.main) { onChange(build.copy(dome = build.dome.copy(main = it))) }
                PaintRow(if (PartColors[build.dome.main].clear) "Base" else "Trim", build.dome.trim) { onChange(build.copy(dome = build.dome.copy(trim = it))) }
            }
            SlotBlock(Slot.BODY, build, onChange) {
                Selector(BodyStyle.entries.map { it to it.label }, build.bodyStyle, { onChange(build.copy(bodyStyle = it)) })
                PaintRow("Color", build.body.main) { onChange(build.copy(body = build.body.copy(main = it))) }
                PaintRow("Trim", build.body.trim) { onChange(build.copy(body = build.body.copy(trim = it))) }
            }
            SlotBlock(Slot.LEGS, build, onChange) {
                Selector(LegStyle.entries.map { it to it.label.removeSuffix(" legs") }, build.legStyle, { onChange(build.copy(legStyle = it)) })
                PaintRow("Color", build.legs.main) { onChange(build.copy(legs = build.legs.copy(main = it))) }
                PaintRow(if (build.legStyle == LegStyle.C) "Shoulder" else "Trim", build.legs.trim) { onChange(build.copy(legs = build.legs.copy(trim = it))) }
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
                Text("Center", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
                Hint("A leg set brings its own. Change it here if you swapped it.")
                Spacer(Modifier.height(6.dp))
                Selector(CenterStyle.entries.map { it to it.label }, build.centerStyle, { onChange(build.copy(centerStyle = it)) })
                if (build.centerStyle != CenterStyle.NONE) {
                    PaintRow("Color", build.center.main) { onChange(build.copy(center = build.center.copy(main = it))) }
                    PaintRow(if (build.centerStyle == CenterStyle.WHEEL) "Hub" else "Trim", build.center.trim) { onChange(build.copy(center = build.center.copy(trim = it))) }
                }
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
                Text("Accessories", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
                Accessory.entries.forEach { a ->
                    SwitchRow(a.label, a in build.accessories, ACCESSORY_HINT[a]) { onChange(build.toggle(a)) }
                    if (a in build.accessories && a.colors.size > 1) {
                        PaintRow("Color", build.accent(a), a.colors) { onChange(build.withAccent(a, it)) }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
            if (build.bodyStyle == BodyStyle.R) {
                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
                    Text("Tools", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
                    Hint("They sit in the tall panels on the front of an R body, three a side.")
                    RTool.entries.forEach { t ->
                        SwitchRow(t.label, t in build.tools, if (t.left) "Left panel" else "Right panel") { onChange(build.toggle(t)) }
                    }
                }
            }
        } else {
            PartBlock("Head", build.dome, { onChange(build.copy(dome = it)) })
            PartBlock("Body sphere", build.body, { onChange(build.copy(body = it)) })
        }
    }
}

/**
 * One slot of the droid: the catalog parts as drawn tiles, then "Paint your own". The custom controls
 * open when that tile is picked, or when the droid's part isn't one from the catalog.
 */
@Composable
private fun SlotBlock(slot: Slot, build: DroidBuild, onChange: (DroidBuild) -> Unit, custom: @Composable () -> Unit) {
    val fitted = PartsCatalog.fitted(build, slot)
    var painting by remember(slot) { mutableStateOf(false) }
    val showCustom = painting || fitted == null
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(vertical = 12.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(slot.label, style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
            Spacer(Modifier.width(10.dp))
            Text(
                fitted?.takeUnless { painting }?.name?.substringAfter(", ")?.replaceFirstChar { it.uppercase() }?.let { "${fitted.series}, $it" } ?: "Painted by hand",
                style = MaterialTheme.typography.labelMedium, color = Batuu.Dust, maxLines = 1,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PartsCatalog.of(slot).forEach { p ->
                PartTile(p.series, p.name, selected = !painting && p == fitted, onClick = { painting = false; onChange(p.applyTo(build)) }) {
                    PartThumb(p.applyTo(build), slot, Modifier.fillMaxSize())
                }
            }
            PartTile("Custom", "Paint your own ${slot.label.lowercase()}", selected = showCustom, onClick = { painting = true }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Paint\nyour own", style = MaterialTheme.typography.labelMedium, color = Batuu.Canvas, textAlign = TextAlign.Center)
                }
            }
        }
        if (showCustom) Column(Modifier.padding(horizontal = 12.dp).padding(top = 10.dp)) { custom() }
    }
}

/** A part laid out on the bench: drawing on a dark tray, its series stamped underneath. */
@Composable
private fun PartTile(stamp: String, name: String, selected: Boolean, onClick: () -> Unit, art: @Composable () -> Unit) {
    Column(
        Modifier.width(76.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = name },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(64.dp)
                .plate(if (selected) Batuu.PanelHi else Batuu.StoneDeep, 8.dp, outline = if (selected) Batuu.Verdigris else null)
                .padding(5.dp),
        ) { art() }
        Spacer(Modifier.height(3.dp))
        Text(stamp, style = MaterialTheme.typography.labelMedium, color = if (selected) Batuu.Verdigris else Batuu.Dust)
    }
}

@Composable
private fun PartBlock(title: String, paint: Paint, onPaint: (Paint) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
        PaintRow("Color", paint.main) { onPaint(paint.copy(main = it)) }
        PaintRow("Trim", paint.trim) { onPaint(paint.copy(trim = it)) }
    }
}

@Composable
private fun PaintRow(label: String, selected: String, choices: List<String> = PartColors.ALL.map { it.id }, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
            Spacer(Modifier.width(8.dp))
            Text(PartColors[selected].label, style = MaterialTheme.typography.labelMedium, color = Batuu.Canvas)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            choices.map { PartColors[it] }.forEach { s -> PaintChip(s, s.id == selected) { onPick(s.id) } }
        }
    }
}

/** A dab of paint in a bezel; the chrome ring marks the one in use. */
@Composable
private fun PaintChip(s: Swatch, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = s.label }
            .drawBehind {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f * 0.82f
                if (selected) {
                    drawCircle(
                        Brush.linearGradient(
                            0f to Color(0xFFEDE7DC), 0.45f to Color(0xFF8A8379), 0.62f to Color(0xFF565049), 1f to Color(0xFFCFC8BC),
                            start = c - Offset(r, r), end = c + Offset(r, r),
                        ),
                        r, c,
                    )
                } else {
                    drawCircle(Batuu.StoneDeep, r, c)
                }
                val inner = r * 0.74f
                val base = Color(s.argb.toInt())
                if (s.clear) {
                    // a two-tone backing so a clear part reads as see-through
                    drawCircle(Color(0xFF3A3632), inner, c)
                    drawArc(Color(0xFF9A948A), 200f, 140f, true, c - Offset(inner, inner), androidx.compose.ui.geometry.Size(inner * 2, inner * 2))
                }
                drawCircle(
                    Brush.radialGradient(
                        listOf(lerpColor(base, Color.White, if (s.metallic) 0.55f else 0.25f), base, lerpColor(base, Color.Black, 0.35f))
                            .map { it.copy(alpha = if (s.clear) 0.55f else 1f) },
                        c - Offset(inner * 0.35f, inner * 0.4f), inner * 1.5f,
                    ),
                    inner, c,
                )
                drawCircle(Color.Black.copy(alpha = 0.55f), inner, c, style = Stroke(1.dp.toPx()))
            },
    )
}
