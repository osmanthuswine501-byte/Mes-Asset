package com.rostomusic.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.rostomusic.app.BuildConfig
import com.rostomusic.app.R
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.TopBar
import com.rostomusic.app.core.diag.DebugLog

/** Réglages › Diagnostic › Journal en direct: the app's events as they happen. */
@Composable
fun DebugLogScreen(nav: NavController) {
    val c = Rosto.colors
    val context = LocalContext.current
    val lines by DebugLog.lines.collectAsStateWithLifecycle()
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = remember(lines, only) { if (only == null) lines else lines.filter { it.cat.name == only } }
    val list = rememberLazyListState()
    // Follows the newest line unless the user scrolled up to read.
    LaunchedEffect(shown.size) { if (shown.isNotEmpty() && !list.canScrollForward || list.firstVisibleItemIndex == 0) list.scrollToItem(maxOf(0, shown.lastIndex)) }
    Column(Modifier.fillMaxSize().background(c.background)) {
        TopBar(stringResource(R.string.debug_log_title), onBack = { nav.popBackStack() }) {
            IconBtn(R.drawable.ic_share_2, stringResource(R.string.debug_log_share), { DebugLog.share(context, BuildConfig.VERSION_NAME) })
            IconBtn(R.drawable.ic_trash_2, stringResource(R.string.debug_log_clear), { DebugLog.clear() })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.screen), horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
            FilterChip(only == null, { only = null }, { Text(stringResource(R.string.debug_log_all)) })
            DebugLog.Cat.entries.forEach { cat ->
                FilterChip(only == cat.name, { only = if (only == cat.name) null else cat.name }, { Text(cat.label) })
            }
        }
        if (shown.isEmpty()) Text(stringResource(R.string.debug_log_empty), Modifier.padding(Space.screen), style = Rosto.type.body, color = c.textSecondary)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list, contentPadding = PaddingValues(Space.screen)) {
            items(shown, key = { "${it.at}:${it.text}" }) { l ->
                Text(
                    DebugLog.format(l), Modifier.padding(vertical = 2.dp),
                    fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp,
                    color = if (l.text.contains("rreur") || l.text.contains("chec") || l.cat == DebugLog.Cat.CRASH) c.danger else c.textPrimary,
                )
            }
        }
    }
}
