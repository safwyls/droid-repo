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
import io.droidremote.roster.Accessory
import io.droidremote.roster.CenterStyle
import io.droidremote.roster.DomeStyle
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.DroidLine
import io.droidremote.roster.LegStyle
import io.droidremote.roster.Paint
import io.droidremote.roster.PartColors
import io.droidremote.roster.Swatch

private val ACCESSORY_HINT = mapOf(
    Accessory.JETS to "Light up from the accessory port",
    Accessory.BLASTERS to "Light up from the accessory port",
    Accessory.PANELS to "Stick-on panels on the body",
    Accessory.TOW_CABLE to "Hooks on the back, with a crate",
    Accessory.DRUMS to null,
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
            if (build.line.astromech) "R, C and A-LT parts fit each other, so mix shapes below. Droid Depot changes its colors often: pick the closest."
            else "Droid Depot changes its colors often: pick the closest.",
            Modifier.padding(top = 6.dp),
        )

        if (build.line.astromech) {
            PartBlock("Dome", build.dome, { onChange(build.copy(dome = it)) }) {
                Selector(DomeStyle.entries.map { it to it.label }, build.domeStyle, { onChange(build.copy(domeStyle = it)) })
            }
            PartBlock("Body", build.body, { onChange(build.copy(body = it)) })
            PartBlock("Side legs", build.legs, { onChange(build.copy(legs = it)) }, trimLabel = if (build.legStyle == LegStyle.ALT) "Extender" else "Trim") {
                Selector(LegStyle.entries.map { it to it.label.removeSuffix(" legs") }, build.legStyle, { onChange(build.copy(legStyle = it)) })
            }
            PartBlock(
                "Center", build.center, { onChange(build.copy(center = it)) },
                showPaint = build.centerStyle != CenterStyle.NONE, trimLabel = if (build.centerStyle == CenterStyle.WHEEL) "Hub" else "Trim",
            ) {
                Selector(CenterStyle.entries.map { it to it.label }, build.centerStyle, { onChange(build.copy(centerStyle = it)) })
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
                Text("Accessories", style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
                Accessory.entries.forEach { a ->
                    SwitchRow(a.label, a in build.accessories, ACCESSORY_HINT[a]) { onChange(build.toggle(a)) }
                    if (a == Accessory.PANELS && a in build.accessories) {
                        PaintRow("Panel color", build.panelColor) { onChange(build.copy(panelColor = it)) }
                    }
                }
            }
        } else {
            PartBlock("Head", build.dome, { onChange(build.copy(dome = it)) })
            PartBlock("Body sphere", build.body, { onChange(build.copy(body = it)) })
        }
    }
}

@Composable
private fun PartBlock(
    title: String,
    paint: Paint,
    onPaint: (Paint) -> Unit,
    showPaint: Boolean = true,
    trimLabel: String = "Trim",
    shape: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).plate(Batuu.Panel, 10.dp).padding(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Batuu.Canvas)
        if (shape != null) {
            Spacer(Modifier.height(6.dp))
            shape()
        }
        if (showPaint) {
            PaintRow("Color", paint.main) { onPaint(paint.copy(main = it)) }
            PaintRow(trimLabel, paint.trim) { onPaint(paint.copy(trim = it)) }
        }
    }
}

@Composable
private fun PaintRow(label: String, selected: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
            Spacer(Modifier.width(8.dp))
            Text(PartColors[selected].label, style = MaterialTheme.typography.labelMedium, color = Batuu.Canvas)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PartColors.ALL.forEach { s -> PaintChip(s, s.id == selected) { onPick(s.id) } }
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
