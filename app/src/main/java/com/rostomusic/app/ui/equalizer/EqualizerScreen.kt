package com.rostomusic.app.ui.equalizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.rostomusic.app.core.design.RostoSwitch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.rostomusic.app.R
import com.rostomusic.app.core.design.BentoCard
import com.rostomusic.app.core.design.EmptyState
import com.rostomusic.app.core.design.Pill
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.RostoSlider
import com.rostomusic.app.core.design.RostoColors
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.TopBar
import com.rostomusic.app.data.settings.SettingsStore
import com.rostomusic.app.playback.AudioEffects
import com.rostomusic.app.playback.EqBand
import com.rostomusic.app.ui.LocalBottomInset
import com.rostomusic.app.ui.LocalSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class EqualizerViewModel @Inject constructor(
    effects: AudioEffects,
    private val settings: SettingsStore,
) : ViewModel() {
    val bands = effects.bands
    val available = effects.available

    fun setEnabled(v: Boolean) = viewModelScope.launch { settings.setEqEnabled(v) }
    fun setPreset(name: String, bands: List<EqBand>) = viewModelScope.launch {
        settings.setEqBands(AudioEffects.presetLevels(name, bands).joinToString(","), name)
    }
    fun setLevels(levels: List<Int>) = viewModelScope.launch { settings.setEqBands(levels.joinToString(","), "custom") }
    fun setBass(v: Int) = viewModelScope.launch { settings.setBassBoost(v) }
    fun setVirtualizer(v: Int) = viewModelScope.launch { settings.setVirtualizer(v) }
}

private val PRESET_LABELS = mapOf(
    "flat" to R.string.eq_flat, "bass" to R.string.eq_bass, "treble" to R.string.eq_treble, "vocal" to R.string.eq_vocal,
    "rock" to R.string.eq_rock, "pop" to R.string.eq_pop, "jazz" to R.string.eq_jazz, "classical" to R.string.eq_classical,
    "electronic" to R.string.eq_electronic,
)

@Composable
fun switchColors(c: RostoColors) = SwitchDefaults.colors(
    checkedThumbColor = c.onAccent, checkedTrackColor = c.accent, uncheckedThumbColor = c.textMuted,
    uncheckedTrackColor = c.surfaceAlt, uncheckedBorderColor = c.hairline,
)

@Composable
fun EqualizerScreen(nav: NavController) {
    val vm: EqualizerViewModel = hiltViewModel()
    val settings = LocalSettings.current
    val c = Rosto.colors
    val bands by vm.bands.collectAsStateWithLifecycle()
    val available by vm.available.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.equalizer), onBack = { nav.popBackStack() }) {
            val label = stringResource(R.string.eq_enable)
            RostoSwitch(
                checked = settings.eqEnabled, onCheckedChange = { vm.setEnabled(it) }, colors = switchColors(c), enabled = available,
                modifier = Modifier.padding(end = Space.x4).semantics { contentDescription = label },
            )
        }
        if (!available || bands.isEmpty()) {
            EmptyState(R.drawable.ic_sliders_horizontal, stringResource(R.string.eq_unavailable_title), stringResource(R.string.eq_unavailable_body))
            return@Column
        }
        val stored = AudioEffects.levelsFor(settings, bands)
        var dragging by remember { mutableStateOf<List<Int>?>(null) }
        val levels = dragging ?: stored
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalBottomInset.current + Space.x4),
            verticalArrangement = Arrangement.spacedBy(Space.x3),
        ) {
            LazyRow(contentPadding = PaddingValues(horizontal = Space.screen), horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                items(AudioEffects.PRESETS.keys.toList(), key = { it }) { name ->
                    Pill(stringResource(PRESET_LABELS.getValue(name)), settings.eqPreset == name, { vm.setPreset(name, bands) })
                }
            }
            BentoCard(Modifier.padding(horizontal = Space.screen).fillMaxWidth()) {
                Column(Modifier.padding(Space.x4)) {
                    Text(stringResource(R.string.eq_bands), style = Rosto.type.heading, color = c.textPrimary)
                    bands.forEachIndexed { i, band ->
                        val label = if (band.centerHz >= 1000) stringResource(R.string.khz_short, band.centerHz / 1000f) else stringResource(R.string.hz_short, band.centerHz)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, style = Rosto.type.label, color = c.textSecondary, modifier = Modifier.width(60.dp))
                            RostoSlider(
                                value = levels[i].toFloat(),
                                onValueChange = { v -> dragging = levels.toMutableList().also { it[i] = (v / 50f).roundToInt() * 50 } },
                                onValueChangeFinished = {
                                    dragging?.let { vm.setLevels(it) }
                                    dragging = null
                                },
                                valueRange = band.minMb.toFloat()..band.maxMb.toFloat(),
                                enabled = settings.eqEnabled,
                                modifier = Modifier.weight(1f).semantics { contentDescription = label },
                            )
                            Text("%+.1f".format(levels[i] / 100f), style = Rosto.type.label, color = c.textMuted, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                        }
                    }
                }
            }
            EffectCard(stringResource(R.string.eq_bass_boost), settings.bassBoost, settings.eqEnabled) { vm.setBass(it) }
            EffectCard(stringResource(R.string.eq_virtualizer), settings.virtualizer, settings.eqEnabled) { vm.setVirtualizer(it) }
            Text(
                stringResource(R.string.eq_note), style = Rosto.type.caption, color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.screen),
            )
        }
    }
}

@Composable
private fun EffectCard(title: String, value: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val c = Rosto.colors
    var local by remember(value) { mutableStateOf(value.toFloat()) }
    BentoCard(Modifier.padding(horizontal = Space.screen).fillMaxWidth()) {
        Column(Modifier.padding(Space.x4)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = Rosto.type.heading, color = c.textPrimary, modifier = Modifier.weight(1f))
                Text("${(local / 10).roundToInt()} %", style = Rosto.type.label, color = c.textMuted)
            }
            RostoSlider(
                value = local, onValueChange = { local = it }, onValueChangeFinished = { onChange(local.roundToInt()) },
                valueRange = 0f..1000f, enabled = enabled,
                modifier = Modifier.semantics { contentDescription = title },
            )
        }
    }
}
