package com.rostomusic.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rostomusic.app.R
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.cookie9

/** The beta is over (BetaGuard): a thank-you, and no way on. */
@Composable
fun BetaEndedScreen() {
    val c = Rosto.colors
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = Space.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(88.dp).clip(cookie9()).background(c.accentContainer), contentAlignment = Alignment.Center) {
            RIcon(R.drawable.ic_ms_clock, null, tint = c.onAccentContainer, size = 36.dp)
        }
        Spacer(Modifier.height(Space.x6))
        Text(
            stringResource(R.string.beta_ended_title), style = Rosto.type.title, color = c.textPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Space.x2))
        Text(stringResource(R.string.beta_ended_body), style = Rosto.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
    }
}
