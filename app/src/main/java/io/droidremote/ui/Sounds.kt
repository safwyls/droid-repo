package io.droidremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.droidremote.DroidViewModel
import io.droidremote.protocol.AUDIO_GROUPS
import kotlin.math.roundToInt

/*
 * Sound & light: two sides under one tab, switched at the top. Lights are the keys in DroidScreen.kt's
 * LightKeys. Sounds: the chip holds twelve banks of up to six tracks. Pick a bank from the grid and one set of keys
 * plays from it, where there used to be a row of the same seven keys for every bank down a long scroll.
 */

/** Bank names short enough for a key; the panel under the grid gives the full one. */
private val BANK_KEYS = mapOf(
    1 to "Market", 2 to "Droid Depot", 3 to "Resistance", 4 to "Unknown", 5 to "Alert", 6 to "Dok-Ondar's",
    7 to "First Order", 8 to "Activation", 9 to "Spare", 10 to "Empty", 11 to "Blaster", 12 to "Thruster",
)

@Composable
internal fun SoundScreen(vm: DroidViewModel, onDomeLights: () -> Unit) {
    var lights by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Selector(listOf(false to "Sounds", true to "Lights"), lights, { lights = it }, Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp))
        if (lights) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) { LightKeys(vm, onDomeLights) }
        } else {
            SoundKeys(vm, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun SoundKeys(vm: DroidViewModel, modifier: Modifier) {
    val volume by vm.volume.collectAsState()
    var bank by rememberSaveable { mutableIntStateOf(1) }
    val banks: @Composable () -> Unit = {
        Gauge("Volume", volume.toFloat(), 0f..31f, "$volume", steps = 30) { vm.setVolume(it.roundToInt()) }
        Text("Sound bank", Modifier.padding(top = 4.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Batuu.Dust)
        ChoiceGrid(AUDIO_GROUPS.map { (g, _) -> g to (BANK_KEYS[g] ?: "Bank $g") }, bank, { bank = it }, columns = 3)
    }
    BoxWithConstraints(modifier) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState())) { banks() }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { BankPanel(vm, bank) }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                banks()
                Spacer(Modifier.height(14.dp))
                BankPanel(vm, bank)
            }
        }
    }
}

/** The keys for one bank: any track, or each of its six. */
@Composable
private fun BankPanel(vm: DroidViewModel, bank: Int) {
    val silent by vm.silentTracks.collectAsState()
    val roster by vm.roster.collectAsState()
    val chip = roster.active?.personality
    val name = AUDIO_GROUPS.firstOrNull { it.first == bank }?.second ?: "Bank $bank"
    Column(Modifier.fillMaxWidth().plate(Batuu.Panel, 10.dp).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$bank", Modifier.width(40.dp), style = MaterialTheme.typography.headlineSmall, color = Batuu.Ochre)
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Batuu.Canvas)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateButton(
                "Random", { vm.playRandom(bank) }, Modifier.weight(1f).semantics { contentDescription = "Random from $name" },
                tone = Tone.Ochre, center = true, padding = PaddingValues(vertical = 14.dp),
            )
            PlateButton("Next track", { vm.cycleTrack() }, Modifier.weight(1f), center = true, padding = PaddingValues(vertical = 14.dp))
        }
        Spacer(Modifier.height(8.dp))
        (1..6).chunked(3).forEach { row ->
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val quiet = chip != null && silent.isSilent(chip, bank, t)
                    PlateButton(
                        "$t", { vm.playTrack(bank, t) },
                        Modifier.weight(1f).semantics {
                            contentDescription = "Track $t"
                            stateDescription = if (quiet) "silent on this chip" else ""
                        },
                        tone = if (quiet) Tone.Metal else Tone.Bone, center = true, padding = PaddingValues(vertical = 14.dp),
                        style = MaterialTheme.typography.titleMedium,
                        textColor = if (quiet) Batuu.Dust.copy(alpha = 0.6f) else null,
                        onLongClick = if (chip != null) ({ vm.toggleSilent(bank, t) }) else null,
                    )
                }
            }
        }
        Hint("Which tracks exist depends on the personality chip. Press and hold one that plays nothing to grey it out for this chip.")
    }
}
