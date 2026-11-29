package com.rostomusic.app.ui.player

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.selection.selectable
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rostomusic.app.R
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.playback.AudioOutput
import com.rostomusic.app.ui.LocalApp

/**
 * Where the sound goes: this phone, wired or Bluetooth headphones and speakers. The active device
 * doubles as the volume slider, as on iOS, in the app's own shapes.
 */
@Composable
fun OutputSheet(song: Song, onDismiss: () -> Unit) {
    val tone by LocalApp.current.playerTone.collectAsStateWithLifecycle()
    // Same tint as the player behind it.
    // On the surface of the player's cover scheme (Material roles), not on the player's strong container.
    val dark = com.rostomusic.app.core.design.Rosto.colors.isDark
    if (tone != null) com.rostomusic.app.core.design.ToneScope(com.rostomusic.app.core.design.pageSurface(tone!!, dark)) { OutputSheetContent(song, onDismiss) } else OutputSheetContent(song, onDismiss)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun OutputSheetContent(song: Song, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val c = Rosto.colors
    val context = LocalContext.current
    val route = app.audioRoute
    val outputs by route.outputs.collectAsStateWithLifecycle()
    val preferred by route.preferred.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        route.refresh()
        onDispose { }
    }
    val active = remember(outputs, preferred) { route.active(outputs) }
    var volume by remember { mutableFloatStateOf(route.volume) }
    @Composable fun nameOf(o: AudioOutput) = when (o.kind) {
        AudioOutput.Kind.PHONE -> stringResource(R.string.output_phone)
        AudioOutput.Kind.WIRED -> o.name.ifEmpty { stringResource(R.string.output_wired) }
        AudioOutput.Kind.USB -> o.name.ifEmpty { stringResource(R.string.output_usb) }
        AudioOutput.Kind.BLUETOOTH -> o.name.ifEmpty { stringResource(R.string.output_bluetooth) }
    }
    val bluetooth = outputs.filter { it.kind == AudioOutput.Kind.BLUETOOTH }
    val local = outputs.filter { it.kind != AudioOutput.Kind.BLUETOOTH }

    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surfaceAlt) {
        Column(Modifier.fillMaxWidth().padding(start = Space.screen, end = Space.screen, bottom = Space.x6)) {
            Text(stringResource(R.string.output_title), style = Rosto.type.title, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            active?.let { Text(stringResource(R.string.output_playing_on, nameOf(it)), style = Rosto.type.label, color = c.textSecondary) }
            val bitPerfect by app.bitPerfect.active.collectAsStateWithLifecycle()
            // Only while the DAC really receives the song unchanged.
            bitPerfect?.let {
                Spacer(Modifier.height(Space.x2))
                Text(
                    stringResource(R.string.output_bit_perfect, it), style = Rosto.type.label, color = c.onAccentContainer,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(c.accentContainer).padding(horizontal = Space.x3, vertical = Space.x1),
                )
            }
            Spacer(Modifier.height(Space.x4))
            // Volume of the device the sound goes to.
            Row(verticalAlignment = Alignment.CenterVertically) {
                RIcon(R.drawable.ic_volume_up, null, tint = c.textSecondary, size = 24.dp)
                Spacer(Modifier.width(Space.x3))
                val label = stringResource(R.string.output_volume, active?.let { nameOf(it) }.orEmpty())
                androidx.compose.material3.Slider(
                    value = volume, onValueChange = { volume = it; route.volume = it },
                    modifier = Modifier.weight(1f).semantics { contentDescription = label },
                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.card),
                )
                Text("${(volume * 100).toInt()} %", style = Rosto.type.label, color = c.textSecondary, modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
            if (bluetooth.isNotEmpty()) OutputGroup(stringResource(R.string.output_group_bluetooth), bluetooth.map { o ->
                OutputEntry(R.drawable.ic_headphones, nameOf(o), if (o.id == active?.id) stringResource(R.string.output_connected) else stringResource(R.string.output_paired), o.id == active?.id) { route.select(o) }
            } + OutputEntry(R.drawable.ic_plus, stringResource(R.string.output_pair), null, false) {
                runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
            OutputGroup(stringResource(R.string.output_group_phone), local.map { o ->
                OutputEntry(if (o.kind == AudioOutput.Kind.PHONE) R.drawable.ic_smartphone else R.drawable.ic_headphones, nameOf(o), null, o.id == active?.id) { route.select(o) }
            } + if (bluetooth.isEmpty()) listOf(OutputEntry(R.drawable.ic_plus, stringResource(R.string.output_pair), null, false) {
                runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) else emptyList())
        }
    }
}

private class OutputEntry(val icon: Int, val name: String, val detail: String?, val selected: Boolean, val onClick: () -> Unit)

/** A labelled, segmented group of outputs: 16 dp outer corners, 4 dp inside, the active one tinted. */
@Composable
private fun OutputGroup(title: String, entries: List<OutputEntry>) {
    val c = Rosto.colors
    Text(
        title.uppercase(), style = Rosto.type.caption, color = c.textSecondary,
        modifier = Modifier.padding(top = Space.x5, bottom = Space.x2, start = Space.x1).semantics { heading() },
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        entries.forEachIndexed { i, e ->
            val top = if (i == 0) 16.dp else 4.dp
            val bottom = if (i == entries.lastIndex) 16.dp else 4.dp
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(top, top, bottom, bottom))
                    .background(if (e.selected) c.accentContainer else c.card)
                    .selectable(e.selected, role = Role.RadioButton, onClick = e.onClick)
                    .padding(horizontal = Space.x4, vertical = Space.x2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (e.selected) c.onAccentContainer else c.textPrimary
                RIcon(e.icon, null, tint = fg, size = 22.dp)
                Spacer(Modifier.width(Space.x3))
                Column(Modifier.weight(1f)) {
                    Text(e.name, style = if (e.selected) Rosto.type.bodyStrong else Rosto.type.body, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    e.detail?.let { Text(it, style = Rosto.type.caption, color = fg.copy(alpha = 0.8f)) }
                }
                if (e.selected) RIcon(R.drawable.ic_check, null, tint = fg, size = 22.dp)
            }
        }
    }
}
