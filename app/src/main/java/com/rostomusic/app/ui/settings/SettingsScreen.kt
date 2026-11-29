package com.rostomusic.app.ui.settings

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectableGroup
import com.rostomusic.app.ui.go
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.rostomusic.app.core.design.RostoSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.rostomusic.app.BuildConfig
import com.rostomusic.app.R
import com.rostomusic.app.core.design.BentoCard
import com.rostomusic.app.core.design.Palette
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.RostoAlert
import com.rostomusic.app.core.design.RostoSlider
import com.rostomusic.app.core.design.RostoSheet
import com.rostomusic.app.core.design.ScreenTitle
import com.rostomusic.app.core.design.SheetItem
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.data.repo.BackupManager
import com.rostomusic.app.data.repo.LibraryRepository
import com.rostomusic.app.data.repo.LyricsRepository
import com.rostomusic.app.data.repo.ScanState
import com.rostomusic.app.data.settings.LyricsAlign
import com.rostomusic.app.data.settings.PlayerVisual
import com.rostomusic.app.data.settings.ProgressStyle
import com.rostomusic.app.data.settings.RowSubtitle
import com.rostomusic.app.data.settings.ThemeMode
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.LocalBottomInset
import com.rostomusic.app.ui.LocalSettings
import com.rostomusic.app.ui.Routes
import com.rostomusic.app.ui.UiMessage
import com.rostomusic.app.ui.common.SheetTitle
import com.rostomusic.app.ui.equalizer.switchColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val backup: BackupManager,
    private val library: LibraryRepository,
    private val lyrics: LyricsRepository,
) : ViewModel() {
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)

    fun export(uri: android.net.Uri) = viewModelScope.launch {
        messages.emit(UiMessage(if (backup.export(uri).isSuccess) R.string.msg_backup_done else R.string.msg_backup_failed))
    }

    fun restore(uri: android.net.Uri) = viewModelScope.launch {
        backup.restore(uri).fold(
            onSuccess = { messages.emit(UiMessage(R.string.msg_restore_done, listOf(it))) },
            onFailure = { messages.emit(UiMessage(R.string.msg_restore_failed)) },
        )
    }

    fun rescan() = viewModelScope.launch {
        library.rescan()
        lyrics.invalidateLrcIndex()
        messages.emit(UiMessage(R.string.msg_scan_done, listOf(library.songs.value.size)))
    }
}

private data class Choice<T>(val value: T, val label: Int)

@Composable
fun SettingsScreen(nav: NavController) {
    val app = LocalApp.current
    val s = LocalSettings.current
    val vm: SettingsViewModel = hiltViewModel()
    val c = Rosto.colors
    val context = LocalContext.current
    val scan by app.library.scanState.collectAsStateWithLifecycle()
    val folders by app.library.folders.collectAsStateWithLifecycle()
    val songs by app.library.songs.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<String?>(null) }
    var showFolders by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var confirmOnline by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val accountScope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) { vm.messages.collect { app.messages.emit(it) } }
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) vm.export(uri) }
    val restoreBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.restore(uri) }
    val pickLrcTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            app.update { setLrcTreeUri(uri.toString()) }
            app.message(R.string.msg_lrc_folder_set)
        }
    }

    val themeChoices = listOf(Choice(ThemeMode.SYSTEM, R.string.theme_system), Choice(ThemeMode.LIGHT, R.string.theme_light), Choice(ThemeMode.DARK, R.string.theme_dark), Choice(ThemeMode.DUSK, R.string.theme_dusk), Choice(ThemeMode.OLED, R.string.theme_oled))
    val visualChoices = listOf(Choice(PlayerVisual.COVER, R.string.visual_cover), Choice(PlayerVisual.VINYL, R.string.visual_vinyl))
    val progressChoices = listOf(Choice(ProgressStyle.LINE, R.string.progress_line), Choice(ProgressStyle.WAVE, R.string.progress_wave))
    val subtitleChoices = listOf(
        Choice(RowSubtitle.ARTIST_DURATION, R.string.subtitle_artist_duration), Choice(RowSubtitle.ARTIST, R.string.subtitle_artist),
        Choice(RowSubtitle.ARTIST_ALBUM, R.string.subtitle_artist_album),
    )
    val alignChoices = listOf(Choice(LyricsAlign.START, R.string.align_start), Choice(LyricsAlign.CENTER, R.string.align_center))

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen)
            .padding(top = Space.x3, bottom = LocalBottomInset.current + Space.x4),
        verticalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        ScreenTitle(stringResource(R.string.nav_settings))

        if (app.auth.enabled) {
            val user by app.auth.user.collectAsStateWithLifecycle()
            Group(stringResource(R.string.settings_account)) {
                AccountRow(user?.displayName, user?.email, user?.photoUrl?.toString()) { confirmSignOut = true }
            }
        }

        Group(stringResource(R.string.settings_appearance)) {
            ValueRow(R.drawable.ic_ms_sun, stringResource(R.string.settings_theme), stringResource(themeChoices.first { it.value == s.themeMode }.label)) { sheet = "theme" }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                SwitchRow(R.drawable.ic_ms_image, stringResource(R.string.settings_dynamic_color), s.dynamicColor, stringResource(R.string.settings_dynamic_color_hint)) {
                    app.update { setDynamicColor(it) }
                }
            }
            if (!s.dynamicColor || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) PaletteRow(s.accent) { app.update { setAccent(it) } }
            ValueRow(R.drawable.ic_ms_layout_dashboard, stringResource(R.string.customize_home), "") { nav.go(Routes.CUSTOMIZE) }
            ValueRow(R.drawable.ic_ms_disc_3, stringResource(R.string.settings_player_visual), stringResource(visualChoices.first { it.value == s.playerVisual }.label)) { sheet = "visual" }
            ValueRow(R.drawable.ic_ms_audio_lines, stringResource(R.string.settings_progress_style), stringResource(progressChoices.first { it.value == s.progressStyle }.label)) { sheet = "progress" }
            ValueRow(R.drawable.ic_ms_list, stringResource(R.string.settings_row_subtitle), stringResource(subtitleChoices.first { it.value == s.rowSubtitle }.label)) { sheet = "subtitle" }
            SwitchRow(R.drawable.ic_ms_clock, stringResource(R.string.settings_show_remaining), s.showRemaining) { app.update { setShowRemaining(it) } }
            SwitchRow(R.drawable.ic_ms_vibrate, stringResource(R.string.settings_haptics), s.haptics) { app.update { setHaptics(it) } }
            SwitchRow(R.drawable.ic_ms_speed, stringResource(R.string.settings_smooth), s.smoothDisplay, stringResource(R.string.settings_smooth_hint)) { app.update { setSmoothDisplay(it) } }
        }

        Group(stringResource(R.string.settings_library)) {
            val scanning = scan is ScanState.Scanning
            ValueRow(
                R.drawable.ic_ms_refresh_cw, stringResource(R.string.rescan),
                if (scanning) stringResource(R.string.scanning) else pluralStringResource(R.plurals.songs_count, songs.size, songs.size),
            ) { if (!scanning) vm.rescan() }
            SliderRow(
                R.drawable.ic_ms_timer, stringResource(R.string.settings_min_duration), s.minDurationSec.toFloat(), 0f..120f,
                stringResource(R.string.seconds_value, s.minDurationSec), steps = 11,
            ) { app.update { setMinDuration(it.roundToInt()) } }
            SwitchRow(
                R.drawable.ic_ms_user_round, stringResource(R.string.settings_artist_info), s.artistInfoOnline,
                stringResource(R.string.settings_artist_info_hint),
            ) { app.update { setArtistInfoOnline(it) } }
            SwitchRow(
                R.drawable.ic_ms_animated_images, stringResource(R.string.motion_artwork), s.motionArtwork,
                stringResource(R.string.motion_artwork_desc),
            ) { app.update { setMotionArtwork(it) } }
            if (s.motionArtwork) SwitchRow(
                R.drawable.ic_ms_wifi, stringResource(R.string.motion_wifi_only), s.motionWifiOnly,
                stringResource(R.string.motion_wifi_only_desc),
            ) { app.update { setMotionWifiOnly(it) } }
            if (s.motionArtwork) MotionDownloadRow()
            if (s.motionArtwork) {
                val progress by app.motionPrefetch.progress.collectAsStateWithLifecycle()
                val used by androidx.compose.runtime.produceState(0L, progress.done, s.motionCacheMb) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.motion.usedBytes() }
                }
                val limit = if (s.motionCacheMb <= 0) stringResource(R.string.motion_cache_unlimited) else sizeLabel(s.motionCacheMb.toLong() shl 20)
                ValueRow(
                    R.drawable.ic_ms_animated_images, stringResource(R.string.motion_cache_size), limit,
                    stringResource(R.string.motion_cache_used, sizeLabel(used)),
                ) { sheet = "motionCache" }
                val saved by app.motionPrefetch.saved.collectAsStateWithLifecycle()
                val animated = saved.filter { it.preview != null }
                ValueRow(
                    R.drawable.ic_ms_animated_images, stringResource(R.string.motion_saved_title), "",
                    stringResource(R.string.motion_saved_count, animated.size, animated.count { !it.artist }, animated.count { it.artist }, sizeLabel(used)),
                ) { nav.go(Routes.SAVED_MOTION) }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                var confirm by remember { mutableStateOf(false) }
                ValueRow(R.drawable.ic_ms_refresh_cw, stringResource(R.string.motion_cache_clear), "", stringResource(R.string.motion_cache_clear_hint)) { confirm = true }
                if (confirm) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text(stringResource(R.string.motion_clear_title)) },
                    text = { Text(stringResource(R.string.motion_clear_body, sizeLabel(used))) },
                    confirmButton = {
                        androidx.compose.material3.TextButton({
                            confirm = false
                            scope.launch {
                                app.motion.clear()
                                app.motionPrefetch.forget()
                                app.message(R.string.motion_cache_cleared)
                            }
                        }) { Text(stringResource(R.string.motion_clear_confirm)) }
                    },
                    dismissButton = { androidx.compose.material3.TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } },
                )
            }
            ValueRow(
                R.drawable.ic_ms_folder_search, stringResource(R.string.settings_excluded_folders),
                if (s.excludedFolders.isEmpty()) stringResource(R.string.none) else s.excludedFolders.size.toString(),
            ) { showFolders = true }
        }

        Group(stringResource(R.string.settings_playback)) {
            val dac by app.bitPerfect.supported.collectAsStateWithLifecycle()
            val missing by app.bitPerfect.missing.collectAsStateWithLifecycle()
            // Bit-perfect with a compatible DAC plugged in: the settings that change the sound are off.
            val untouched = s.bitPerfect && dac
            SwitchRow(R.drawable.ic_ms_circle_play, stringResource(R.string.settings_resume), s.resumeOnStart) { app.update { setResumeOnStart(it) } }
            // Always shown; greyed with the reason when it cannot work here (still on: it can be turned off).
            SwitchRow(
                R.drawable.ic_ms_audio_lines, stringResource(R.string.settings_bit_perfect), s.bitPerfect,
                stringResource(
                    when (missing) {
                        null -> R.string.settings_bit_perfect_hint
                        com.rostomusic.app.playback.BitPerfect.Missing.ANDROID_14 -> R.string.settings_bit_perfect_android
                        com.rostomusic.app.playback.BitPerfect.Missing.USB_DAC -> R.string.settings_bit_perfect_dac
                        com.rostomusic.app.playback.BitPerfect.Missing.PHONE -> R.string.settings_bit_perfect_phone
                    },
                ),
                enabled = dac || s.bitPerfect,
            ) { app.update { setBitPerfect(it) } }
            SliderRow(
                R.drawable.ic_ms_audio_lines, stringResource(R.string.settings_fade), s.fadeSec.toFloat(), 0f..12f,
                if (s.fadeSec == 0) stringResource(R.string.off) else stringResource(R.string.seconds_value, s.fadeSec), steps = 11, enabled = !untouched,
            ) { app.update { setFadeSec(it.roundToInt()) } }
            SwitchRow(
                R.drawable.ic_ms_volume_2, stringResource(R.string.settings_replay_gain), s.replayGain,
                stringResource(if (untouched) R.string.settings_off_bit_perfect else R.string.settings_replay_gain_hint), enabled = !untouched,
            ) { app.update { setReplayGain(it) } }
            SliderRow(
                R.drawable.ic_ms_sliders_horizontal, stringResource(R.string.settings_preamp), s.preampDb, -12f..0f,
                "%+.0f dB".format(s.preampDb), steps = 11, enabled = !untouched,
            ) { app.update { setPreampDb(it.roundToInt().toFloat()) } }
            ValueRow(
                R.drawable.ic_ms_sliders_horizontal, stringResource(R.string.equalizer), stringResource(if (s.eqEnabled && !untouched) R.string.on else R.string.off),
                hint = if (untouched) stringResource(R.string.settings_off_bit_perfect) else null, enabled = !untouched,
            ) { nav.go(Routes.EQUALIZER) }
        }

        Group(stringResource(R.string.lyrics)) {
            SliderRow(
                R.drawable.ic_ms_type, stringResource(R.string.settings_lyrics_size), s.lyricsScale, 0.8f..1.6f,
                "${(s.lyricsScale * 100).roundToInt()} %", steps = 7,
            ) { app.update { setLyricsScale((it * 10).roundToInt() / 10f) } }
            ValueRow(R.drawable.ic_ms_align_left, stringResource(R.string.settings_lyrics_align), stringResource(alignChoices.first { it.value == s.lyricsAlign }.label)) { sheet = "align" }
            SwitchRow(
                R.drawable.ic_ms_shield, stringResource(R.string.settings_explicit_lyrics), s.explicitLyrics,
                stringResource(if (s.explicitLyrics) R.string.settings_explicit_lyrics_on else R.string.settings_explicit_lyrics_off),
            ) { app.update { setExplicitLyrics(it) } }
            SwitchRow(R.drawable.ic_ms_smartphone, stringResource(R.string.settings_keep_screen_on), s.keepScreenOn) { app.update { setKeepScreenOn(it) } }
            ValueRow(
                R.drawable.ic_ms_folder_open, stringResource(R.string.settings_lrc_folder),
                stringResource(if (s.lrcTreeUri.isEmpty()) R.string.not_set else R.string.allowed), stringResource(R.string.settings_lrc_folder_hint),
            ) { pickLrcTree.launch(null) }
            SwitchRow(R.drawable.ic_ms_globe, stringResource(R.string.settings_online_lyrics), s.onlineLyrics, stringResource(R.string.settings_online_lyrics_hint)) {
                if (it) confirmOnline = true else app.update { setOnlineLyrics(false) }
            }
        }

        Group(stringResource(R.string.settings_data)) {
            ValueRow(R.drawable.ic_ms_chart_column, stringResource(R.string.stats), "") { nav.go(Routes.STATS) }
            ValueRow(R.drawable.ic_ms_upload, stringResource(R.string.settings_backup), "", stringResource(R.string.settings_backup_hint)) { exportBackup.launch("rostomusic-backup.json") }
            ValueRow(R.drawable.ic_ms_download, stringResource(R.string.settings_restore), "") { restoreBackup.launch(arrayOf("application/json", "*/*")) }
        }

        Group(stringResource(R.string.settings_diagnostics)) {
            val crashes = remember { com.rostomusic.app.core.diag.CrashLog.count(context) }
            ValueRow(
                R.drawable.ic_ms_info, stringResource(R.string.diag_logs), "",
                if (crashes == 0) stringResource(R.string.diag_none) else pluralStringResource(R.plurals.diag_count, crashes, crashes),
            ) { com.rostomusic.app.core.diag.CrashLog.share(context, BuildConfig.VERSION_NAME) }
            ValueRow(R.drawable.ic_ms_list, stringResource(R.string.debug_log_title), "", stringResource(R.string.debug_log_hint)) { nav.go(Routes.DEBUG_LOG) }
        }

        Group(stringResource(R.string.settings_about)) {
            ValueRow(R.drawable.ic_ms_info, stringResource(R.string.app_name), stringResource(R.string.version_value, BuildConfig.VERSION_NAME)) { showAbout = true }
        }

        // Last, on its own: definitive. Required by Google Play for apps that create accounts.
        if (app.auth.enabled) Column(Modifier.fillMaxWidth().padding(top = Space.x4).clip(RoundedCornerShape(16.dp))) {
            ValueRow(R.drawable.ic_trash_2, stringResource(R.string.auth_delete), "", stringResource(R.string.auth_delete_hint), danger = true) { confirmDelete = true }
        }
    }

    if (confirmSignOut) RostoAlert(
        title = stringResource(R.string.auth_sign_out_confirm),
        onDismiss = { confirmSignOut = false },
        confirmLabel = stringResource(R.string.auth_sign_out),
        onConfirm = { confirmSignOut = false; app.auth.signOut() },
    )
    if (confirmDelete) RostoAlert(
        title = stringResource(R.string.auth_delete_confirm_title),
        text = stringResource(R.string.auth_delete_confirm_text),
        onDismiss = { confirmDelete = false },
        confirmLabel = stringResource(R.string.auth_delete_action),
        destructive = true,
        onConfirm = {
            confirmDelete = false
            accountScope.launch {
                // Firebase may ask for a recent sign-in first: the message then says to sign out and back in.
                runCatching { app.auth.deleteAccount() }.onFailure { app.message(com.rostomusic.app.data.auth.AuthRepository.messageFor(it)) }
            }
        },
    )

    when (sheet) {
        "motionCache" -> ChoiceSheet(
            stringResource(R.string.motion_cache_size),
            listOf(Choice(500, R.string.motion_cache_500), Choice(1000, R.string.motion_cache_1000), Choice(2000, R.string.motion_cache_2000), Choice(0, R.string.motion_cache_unlimited)),
            s.motionCacheMb, { sheet = null },
        ) { app.update { setMotionCacheMb(it) } }
        "theme" -> ChoiceSheet(stringResource(R.string.settings_theme), themeChoices, s.themeMode, { sheet = null }) { app.update { setThemeMode(it) } }
        "visual" -> ChoiceSheet(stringResource(R.string.settings_player_visual), visualChoices, s.playerVisual, { sheet = null }) { app.update { setPlayerVisual(it) } }
        "progress" -> ChoiceSheet(stringResource(R.string.settings_progress_style), progressChoices, s.progressStyle, { sheet = null }) { app.update { setProgressStyle(it) } }
        "subtitle" -> ChoiceSheet(stringResource(R.string.settings_row_subtitle), subtitleChoices, s.rowSubtitle, { sheet = null }) { app.update { setRowSubtitle(it) } }
        "align" -> ChoiceSheet(stringResource(R.string.settings_lyrics_align), alignChoices, s.lyricsAlign, { sheet = null }) { app.update { setLyricsAlign(it) } }
    }
    if (showFolders) {
        val all = (folders.map { it.path } + s.excludedFolders).distinct().sorted()
        RostoSheet({ showFolders = false }) {
            SheetTitle(stringResource(R.string.settings_excluded_folders), stringResource(R.string.settings_excluded_folders_hint))
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Space.x8)) {
                for (path in all) {
                    val excluded = path in s.excludedFolders
                    Row(
                        Modifier.fillMaxWidth().toggleable(excluded, role = Role.Checkbox) {
                            app.update { setExcludedFolders(if (excluded) s.excludedFolders - path else s.excludedFolders + path) }
                        }.heightIn(min = 56.dp).padding(horizontal = Space.x6),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RIcon(if (excluded) R.drawable.ic_ms_eye_off else R.drawable.ic_ms_folder, null, tint = if (excluded) c.danger else c.textSecondary, size = 24.dp)
                        Spacer(Modifier.width(Space.x4))
                        Column(Modifier.weight(1f)) {
                            Text(path.substringAfterLast('/'), style = Rosto.type.body, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(path, style = Rosto.type.caption, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (excluded) Text(stringResource(R.string.excluded), style = Rosto.type.caption, color = c.danger)
                    }
                }
                SheetItem(R.drawable.ic_ms_refresh_cw, stringResource(R.string.apply_and_rescan), { showFolders = false; vm.rescan() }, tint = c.accentText)
            }
        }
    }
    if (confirmOnline) {
        RostoAlert(
            title = stringResource(R.string.settings_online_lyrics),
            text = stringResource(R.string.online_lyrics_consent),
            confirmLabel = stringResource(R.string.enable),
            onDismiss = { confirmOnline = false },
            onConfirm = {
                confirmOnline = false
                app.update { setOnlineLyrics(true) }
            },
        )
    }
    if (showAbout) {
        RostoAlert(
            title = stringResource(R.string.app_name),
            text = stringResource(R.string.about_body, BuildConfig.VERSION_NAME),
            confirmLabel = stringResource(R.string.close),
            dismissLabel = null,
            onDismiss = { showAbout = false },
            onConfirm = { showAbout = false },
        )
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(title, style = Rosto.type.bodyStrong, color = Rosto.colors.textSecondary, modifier = Modifier.padding(start = Space.x4, top = Space.x2, bottom = Space.x2))
        // As the "Choisir un artiste" list: separate rows, 16 dp at the group's ends, 4 dp between rows.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}

private val RowShape = RoundedCornerShape(4.dp)

/** The signed-in account: Google photo or the name's first letter, name and address; a tap signs out. */
@Composable
private fun AccountRow(name: String?, email: String?, photo: String?, onSignOut: () -> Unit) {
    val c = Rosto.colors
    val shown = name?.takeIf { it.isNotBlank() } ?: email.orEmpty()
    val signOut = stringResource(R.string.auth_sign_out)
    Row(
        Modifier.fillMaxWidth().clip(RowShape).background(c.card)
            .clickable(role = Role.Button, onClickLabel = signOut, onClick = onSignOut)
            .heightIn(min = 80.dp).padding(horizontal = Space.x4, vertical = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(c.accentContainer), contentAlignment = Alignment.Center) {
            Text(shown.take(1).uppercase(), style = Rosto.type.title, color = c.onAccentContainer)
            if (photo != null) coil.compose.AsyncImage(photo, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
        Spacer(Modifier.width(Space.x4))
        Column(Modifier.weight(1f)) {
            Text(shown, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (!email.isNullOrEmpty() && email != shown) Text(email, style = Rosto.type.caption, color = c.textMuted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.x2))
        // Decorative: the row itself announces "Se déconnecter" as its action.
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { RIcon(R.drawable.ic_log_out, null, tint = c.textSecondary, size = 24.dp) }
    }
}

@Composable
private fun RowText(title: String, hint: String?, modifier: Modifier = Modifier, ink: androidx.compose.ui.graphics.Color = Rosto.colors.textPrimary) {
    Column(modifier.padding(vertical = Space.x2)) {
        Text(title, style = Rosto.type.bodyStrong, color = ink)
        if (hint != null) Text(hint, style = Rosto.type.caption, color = Rosto.colors.textMuted)
    }
}

@Composable
private fun ValueRow(icon: Int, title: String, value: String, hint: String? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Rosto.colors
    Row(
        Modifier.fillMaxWidth().clip(RowShape).background(c.card).clickable(enabled = enabled, role = Role.Button, onClick = onClick).alpha(if (enabled) 1f else DISABLED).heightIn(min = 64.dp).padding(horizontal = Space.x4, vertical = Space.x1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RIcon(icon, null, tint = if (danger) c.danger else c.textMuted, size = 24.dp)
        Spacer(Modifier.width(Space.x4))
        RowText(title, hint, Modifier.weight(1f), if (danger) c.danger else c.textPrimary)
        if (value.isNotEmpty()) Text(value, style = Rosto.type.label, color = c.textMuted, maxLines = 1, modifier = Modifier.padding(start = Space.x2))
        Spacer(Modifier.width(Space.x1))
        RIcon(R.drawable.ic_ms_chevron_right, null, tint = c.textMuted, size = 24.dp)
    }
}

/** Material's disabled content opacity (38 %). */
private const val DISABLED = 0.38f

@Composable
private fun SwitchRow(icon: Int, title: String, checked: Boolean, hint: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val c = Rosto.colors
    Row(
        Modifier.fillMaxWidth().clip(RowShape).background(c.card).toggleable(checked, enabled = enabled, role = Role.Switch) { onChange(it) }.alpha(if (enabled) 1f else DISABLED).heightIn(min = 64.dp).padding(horizontal = Space.x4, vertical = Space.x1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RIcon(icon, null, tint = Rosto.colors.textMuted, size = 24.dp)
        Spacer(Modifier.width(Space.x4))
        RowText(title, hint, Modifier.weight(1f))
        Spacer(Modifier.width(Space.x2))
        RostoSwitch(checked = checked, onCheckedChange = null, colors = switchColors(c))
    }
}

@Composable
private fun SliderRow(
    icon: Int,
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    steps: Int = 0,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    val c = Rosto.colors
    var local by remember(value) { mutableFloatStateOf(value) }
    // Title on its own line and the value in a fixed slot, so the row never changes height.
    Column(Modifier.fillMaxWidth().clip(RowShape).background(c.card).alpha(if (enabled) 1f else DISABLED).padding(horizontal = Space.x4, vertical = Space.x3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RIcon(icon, null, tint = Rosto.colors.textMuted, size = 24.dp)
            Spacer(Modifier.width(Space.x4))
            Text(title, style = Rosto.type.bodyStrong, color = c.textPrimary, modifier = Modifier.weight(1f))
        }
        Row(Modifier.padding(start = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            RostoSlider(
                value = local, onValueChange = { local = it }, onValueChangeFinished = { onChange(local) },
                valueRange = range, steps = steps, enabled = enabled,
                modifier = Modifier.weight(1f).semantics { contentDescription = title },
            )
            Text(label, style = Rosto.type.label, color = c.textMuted, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(80.dp))
        }
    }
}

@Composable
private fun <T> ChoiceSheet(title: String, choices: List<Choice<T>>, current: T, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    val c = Rosto.colors
    RostoSheet(onDismiss) {
        SheetTitle(title)
        Column(Modifier.padding(bottom = Space.x8)) {
            for (choice in choices) {
                val selected = choice.value == current
                Row(
                    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { onPick(choice.value); onDismiss() }.heightIn(min = 52.dp).padding(horizontal = Space.x6),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(choice.label), style = Rosto.type.bodyStrong, color = c.textPrimary, modifier = Modifier.weight(1f))
                    if (selected) RIcon(R.drawable.ic_ms_check, null, tint = c.textPrimary, size = 24.dp)
                }
            }
        }
    }
}

@Composable
private fun sizeLabel(bytes: Long): String = if (bytes >= 1000L shl 20) stringResource(R.string.size_gb, bytes / (1024f * 1024f * 1024f))
    else stringResource(R.string.size_mb, (bytes shr 20).toInt())

/** The background download of animations: where it stands, and stop / resume. */
@Composable
private fun MotionDownloadRow() {
    val c = Rosto.colors
    val app = LocalApp.current
    val p by app.motionPrefetch.progress.collectAsStateWithLifecycle()
    val status = when {
        p.stopped -> stringResource(R.string.motion_dl_stopped)
        p.waiting == com.rostomusic.app.data.apple.MotionPrefetcher.Waiting.WIFI -> stringResource(R.string.motion_dl_wait_wifi)
        p.waiting == com.rostomusic.app.data.apple.MotionPrefetcher.Waiting.NETWORK -> stringResource(R.string.motion_dl_wait_network)
        p.waiting == com.rostomusic.app.data.apple.MotionPrefetcher.Waiting.BATTERY -> stringResource(R.string.motion_dl_wait_battery)
        p.running -> stringResource(R.string.motion_dl_running, p.done, p.total)
        p.total > 0 -> stringResource(R.string.motion_dl_done, p.animated)
        else -> stringResource(R.string.motion_dl_idle)
    }
    Column(Modifier.fillMaxWidth().clip(RowShape).background(c.card).padding(horizontal = Space.x4, vertical = Space.x3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RIcon(R.drawable.ic_cloud_download, null, tint = c.textMuted, size = 24.dp)
            Spacer(Modifier.width(Space.x4))
            RowText(stringResource(R.string.motion_dl_title), status, Modifier.weight(1f))
            if (p.running || p.stopped) {
                androidx.compose.material3.TextButton(
                    onClick = { if (p.stopped) app.motionPrefetch.resume() else app.motionPrefetch.stop() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(if (p.stopped) R.string.motion_dl_resume else R.string.motion_dl_stop), style = Rosto.type.label, color = c.accentText) }
            }
        }
        if (p.running && p.total > 0) {
            val fraction = p.done.toFloat() / p.total
            androidx.compose.material3.LinearProgressIndicator(
                progress = { fraction }, color = c.accent, trackColor = c.surfaceAlt,
                modifier = Modifier.fillMaxWidth().padding(start = 40.dp, top = Space.x2),
            )
        }
    }
}

/** Ready-made colour palettes, one tap each; the colour picker below stays for any other. */
private val palettes = listOf(
    R.string.palette_amethyst to 0xFF7E57C2.toInt(),
    R.string.palette_noir to 0xFF5E5E5E.toInt(),
)

@Composable
private fun PaletteRow(current: Int, onPick: (Int) -> Unit) {
    val c = Rosto.colors
    androidx.compose.foundation.lazy.LazyRow(
        Modifier.fillMaxWidth().clip(RowShape).background(c.card).padding(vertical = Space.x3).selectableGroup(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Space.x4),
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        items(palettes.size, key = { it }) { i ->
            val (name, argb) = palettes[i]
            val on = current == argb
            val seed = Color(argb)
            // Compact chip: a swatch and the name, the selected one tinted and ticked.
            Row(
                Modifier.height(48.dp).clip(CircleShape)
                    .background(if (on) c.accentContainer else c.surfaceAlt)
                    .selectable(on, role = Role.RadioButton) { onPick(argb) }
                    .padding(start = 8.dp, end = Space.x4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(seed), contentAlignment = Alignment.Center) {
                    if (on) RIcon(R.drawable.ic_check, null, tint = Palette.onColor(seed), size = 18.dp)
                }
                Spacer(Modifier.width(Space.x2))
                Text(stringResource(name), style = Rosto.type.bodyStrong, color = if (on) c.onAccentContainer else c.textPrimary, maxLines = 1)
            }
        }
    }
}
