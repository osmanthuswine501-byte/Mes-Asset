package com.rostomusic.app.ui.auth

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.rostomusic.app.R
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.PrimaryButton
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.RostoLoading
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.cookie9
import com.rostomusic.app.core.design.morphCorner
import com.rostomusic.app.core.design.pressScale
import com.rostomusic.app.ui.player.Vinyl
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * Shown before anything else while nobody is signed in (only when accounts are on, see AuthRepository).
 * Sign in first (Google, then e-mail), sign up one step away; as in the validated mock-up.
 */
@Composable
fun AuthScreen() {
    val vm: AuthViewModel = hiltViewModel()
    var signUp by rememberSaveable { mutableStateOf(false) }
    BackHandler(signUp) { signUp = false; vm.clearMessages() }
    if (signUp) SignUpForm(vm) { signUp = false; vm.clearMessages() }
    else SignInForm(vm) { signUp = true; vm.clearMessages() }
}

/**
 * After sign-up, and for any account whose address is not checked yet: Firebase's verification link sent
 * by e-mail. The app stays here until the link is opened; it checks on return and every few seconds.
 */
@Composable
fun VerifyScreen() {
    val vm: AuthViewModel = hiltViewModel()
    val c = Rosto.colors
    // Back from the mail app, or still here: Firebase is asked again, quietly.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                vm.checkQuietly()
                delay(5_000)
            }
        }
    }
    // Seconds left before the e-mail may be sent again.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vm.resendAt) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= vm.resendAt) break
            delay(1_000)
        }
    }
    val wait = ((vm.resendAt - now + 999) / 1000).coerceAtLeast(0)
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Space.x12))
        // The envelope in an expressive shape (Cookie 9), as the app's empty states.
        Box(Modifier.size(88.dp).clip(cookie9()).background(c.accentContainer), contentAlignment = Alignment.Center) {
            RIcon(R.drawable.ic_mail, null, tint = c.onAccentContainer, size = 36.dp)
        }
        Spacer(Modifier.height(Space.x6))
        Text(stringResource(R.string.verify_title), style = Rosto.type.title, color = c.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x2))
        Text(stringResource(R.string.verify_body, vm.email.orEmpty()), style = Rosto.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
        Messages(vm)
        Spacer(Modifier.height(Space.x8))
        SubmitButton(R.string.verify_submit, enabled = true, busy = vm.busy) { vm.checkVerified() }
        Spacer(Modifier.height(Space.x3))
        TextButton({ vm.sendLink() }, enabled = wait == 0L && !vm.busy) {
            Text(
                if (wait > 0) stringResource(R.string.verify_resend_in, "%d:%02d".format(wait / 60, wait % 60)) else stringResource(R.string.verify_resend),
                style = Rosto.type.label, color = if (wait > 0) c.textMuted else c.accentText,
            )
        }
        TextButton({ vm.signOut() }) {
            Text(stringResource(R.string.verify_other_account), style = Rosto.type.label, color = c.textSecondary)
        }
        Spacer(Modifier.height(Space.x4))
        Text(stringResource(R.string.verify_spam_hint), style = Rosto.type.caption, color = c.textMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x4))
    }
}

/** The account was not checked online for 7 days (beta rule): a connection is needed to go on. */
@Composable
fun OfflineScreen() {
    val vm: AuthViewModel = hiltViewModel()
    val c = Rosto.colors
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Space.x12))
        Box(Modifier.size(88.dp).clip(cookie9()).background(c.accentContainer), contentAlignment = Alignment.Center) {
            RIcon(R.drawable.ic_ms_wifi, null, tint = c.onAccentContainer, size = 36.dp)
        }
        Spacer(Modifier.height(Space.x6))
        Text(stringResource(R.string.offline_title), style = Rosto.type.title, color = c.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x2))
        Text(stringResource(R.string.offline_body), style = Rosto.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
        Messages(vm)
        Spacer(Modifier.height(Space.x8))
        SubmitButton(R.string.offline_retry, enabled = true, busy = vm.busy) { vm.retryCheck() }
        Spacer(Modifier.height(Space.x4))
    }
}

@Composable
private fun SignInForm(vm: AuthViewModel, onSignUp: () -> Unit) {
    val c = Rosto.colors
    val context = LocalContext.current
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val fieldError = vm.error == R.string.auth_error_wrong || vm.error == R.string.auth_error_email
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Space.x8))
        // The onboarding's record; it turns while a request runs.
        Vinyl(null, "rostomusic", spinning = vm.busy, modifier = Modifier.size(112.dp))
        Spacer(Modifier.height(Space.x5))
        Text(stringResource(R.string.app_name), style = Rosto.type.display, color = c.textPrimary)
        Spacer(Modifier.height(Space.x1))
        Text(stringResource(R.string.auth_subtitle), style = Rosto.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x8))
        GoogleButton(enabled = !vm.busy) { vm.google(context) }
        OrDivider()
        AuthField(email, { email = it }, R.string.auth_email, R.drawable.ic_mail, KeyboardType.Email, ContentType.EmailAddress, isError = fieldError)
        Spacer(Modifier.height(Space.x4))
        AuthField(
            password, { password = it }, R.string.auth_password, R.drawable.ic_lock, KeyboardType.Password, ContentType.Password,
            isError = fieldError, password = true, imeAction = ImeAction.Done,
            onDone = { if (email.isNotBlank() && password.isNotEmpty()) vm.signIn(email, password) },
        )
        Messages(vm)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TextButton({ vm.resetPassword(email) }, enabled = !vm.busy) {
                Text(stringResource(R.string.auth_forgot), style = Rosto.type.label, color = c.accentText)
            }
        }
        Spacer(Modifier.height(Space.x2))
        SubmitButton(R.string.auth_sign_in, enabled = email.isNotBlank() && password.isNotEmpty(), busy = vm.busy) { vm.signIn(email, password) }
        Spacer(Modifier.height(Space.x3))
        // shortcut: no links yet; the terms and privacy policy need a web address before publishing on Google Play.
        Text(stringResource(R.string.auth_legal), style = Rosto.type.caption, color = c.textMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x8))
        Footer(R.string.auth_no_account, R.string.auth_create_account, onSignUp)
        Spacer(Modifier.height(Space.x4))
    }
}

@Composable
private fun SignUpForm(vm: AuthViewModel, onSignIn: () -> Unit) {
    val c = Rosto.colors
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) }
    val longEnough = password.length >= 8
    val valid = longEnough && accepted && email.trim().let { '@' in it && '.' in it.substringAfter('@') }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
        // Small app bar: 64dp, back button in a 48dp target.
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = Space.x1), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(R.drawable.ic_chevron_left, stringResource(R.string.back), onSignIn, iconSize = 24.dp)
        }
        Column(Modifier.padding(horizontal = Space.x6)) {
            Text(stringResource(R.string.auth_signup_title), style = Rosto.type.title, color = c.textPrimary)
            Spacer(Modifier.height(Space.x1))
            Text(stringResource(R.string.auth_signup_body), style = Rosto.type.body, color = c.textSecondary)
            Spacer(Modifier.height(Space.x6))
            GoogleButton(enabled = !vm.busy) { vm.google(context) }
            OrDivider()
            AuthField(name, { name = it }, R.string.auth_name, R.drawable.ic_user_round, KeyboardType.Text, null, capitalize = true)
            Spacer(Modifier.height(Space.x4))
            AuthField(
                email, { email = it }, R.string.auth_email, R.drawable.ic_mail, KeyboardType.Email, ContentType.EmailAddress,
                isError = vm.error == R.string.auth_error_exists || vm.error == R.string.auth_error_email,
            )
            Spacer(Modifier.height(Space.x4))
            AuthField(
                password, { password = it }, R.string.auth_password, R.drawable.ic_lock, KeyboardType.Password, ContentType.NewPassword,
                isError = vm.error == R.string.auth_error_weak, password = true, imeAction = ImeAction.Done,
                supporting = {
                    // The rule ticks itself as the user types (announced through the field's supporting text).
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (longEnough) {
                            RIcon(R.drawable.ic_check, null, tint = c.accentText, size = 16.dp)
                            Spacer(Modifier.width(Space.x1))
                        }
                        Text(stringResource(R.string.auth_password_rule), color = if (longEnough) c.accentText else c.textMuted)
                    }
                },
            )
            Messages(vm)
            // Terms: the whole row ticks the box (48dp tall); the box alone is not a second stop for screen readers.
            Row(
                Modifier.fillMaxWidth().padding(vertical = Space.x2).toggleable(accepted, role = Role.Checkbox) { accepted = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = accepted, onCheckedChange = null,
                    colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.onAccent, uncheckedColor = c.textSecondary),
                    modifier = Modifier.size(48.dp),
                )
                Text(stringResource(R.string.auth_terms), style = Rosto.type.label, color = c.textSecondary)
            }
            Spacer(Modifier.height(Space.x2))
            SubmitButton(R.string.auth_sign_up, enabled = valid, busy = vm.busy) { vm.signUp(name, email, password) }
            Spacer(Modifier.height(Space.x3))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Footer(R.string.auth_have_account, R.string.auth_sign_in, onSignIn) }
            Spacer(Modifier.height(Space.x4))
        }
    }
}

/** Outlined text field in the app's style (as its other dialogs), with autofill and a show / hide button for passwords. */
@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    @DrawableRes icon: Int,
    keyboardType: KeyboardType,
    autofill: ContentType?,
    isError: Boolean = false,
    password: Boolean = false,
    capitalize: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    supporting: (@Composable () -> Unit)? = null,
) {
    val c = Rosto.colors
    var shown by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text(stringResource(label)) },
        leadingIcon = { RIcon(icon, null, tint = if (isError) c.danger else c.textSecondary, size = 24.dp) },
        trailingIcon = if (password) ({
            IconBtn(
                if (shown) R.drawable.ic_eye_hide else R.drawable.ic_eye,
                stringResource(if (shown) R.string.auth_hide_password else R.string.auth_show_password),
                { shown = !shown }, tint = c.textSecondary, iconSize = 24.dp,
            )
        }) else null,
        visualTransformation = if (password && !shown) PasswordVisualTransformation() else VisualTransformation.None,
        isError = isError,
        supportingText = supporting,
        textStyle = Rosto.type.body,
        shape = RoundedCornerShape(Radius.cover),
        keyboardOptions = KeyboardOptions(
            capitalization = if (capitalize) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            autoCorrectEnabled = false, keyboardType = keyboardType, imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accentText, unfocusedBorderColor = c.hairline, cursorColor = c.accentText,
            focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary,
            focusedLabelColor = c.accentText, unfocusedLabelColor = c.textSecondary,
            errorBorderColor = c.danger, errorLabelColor = c.danger, errorCursorColor = c.danger,
        ),
        modifier = Modifier.fillMaxWidth().then(if (autofill != null) Modifier.semantics { contentType = autofill } else Modifier),
    )
}

/** Google's own button: its colours and logo follow Google's sign-in branding, not the app's theme. */
@Composable
private fun GoogleButton(enabled: Boolean, onClick: () -> Unit) {
    val dark = Rosto.colors.isDark
    val fill = if (dark) Color(0xFF131314) else Color.White
    val stroke = if (dark) Color(0xFF8E918F) else Color(0xFF747775)
    val ink = if (dark) Color(0xFFE3E3E3) else Color(0xFF1F1F1F)
    val press = remember { MutableInteractionSource() }
    val corner = morphCorner(press)
    val shape = RoundedCornerShape(corner)
    Row(
        Modifier.fillMaxWidth().pressScale(press).height(56.dp).clip(shape).background(fill).border(1.dp, stroke, shape)
            .clickable(press, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.x4),
        horizontalArrangement = Arrangement.spacedBy(Space.x3, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_google), null, Modifier.size(20.dp))
        Text(stringResource(R.string.auth_google), style = Rosto.type.bodyStrong, color = ink, maxLines = 1)
    }
}

@Composable
private fun OrDivider() {
    val c = Rosto.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = Space.x5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x4),
    ) {
        HorizontalDivider(Modifier.weight(1f), color = c.hairline)
        Text(stringResource(R.string.auth_or), style = Rosto.type.caption, color = c.textMuted)
        HorizontalDivider(Modifier.weight(1f), color = c.hairline)
    }
}

/** The only filled button of the screen; while a request runs, Material's expressive loading indicator takes its place. */
@Composable
private fun SubmitButton(@StringRes label: Int, enabled: Boolean, busy: Boolean, onClick: () -> Unit) {
    if (busy) {
        val busyLabel = stringResource(R.string.auth_busy)
        Box(Modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = busyLabel }, contentAlignment = Alignment.Center) { RostoLoading() }
    } else {
        PrimaryButton(stringResource(label), onClick, Modifier.fillMaxWidth(), enabled = enabled)
    }
}

/** The error, or the confirmation that a reset link or the verification e-mail was sent, read out as soon as it appears. */
@Composable
private fun Messages(vm: AuthViewModel) {
    val c = Rosto.colors
    val error = vm.error
    val text = when {
        error != null -> stringResource(error)
        vm.resetSentTo != null -> stringResource(R.string.auth_reset_sent, vm.resetSentTo.orEmpty())
        vm.linkSent -> stringResource(R.string.verify_sent)
        else -> null
    } ?: return
    Text(
        text, style = Rosto.type.caption, color = if (error != null) c.danger else c.accentText,
        modifier = Modifier.fillMaxWidth().padding(start = Space.x4, end = Space.x4, top = Space.x2).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun Footer(@StringRes question: Int, @StringRes action: Int, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(question), style = Rosto.type.label, color = Rosto.colors.textSecondary)
        TextButton(onClick) { Text(stringResource(action), style = Rosto.type.label, color = Rosto.colors.accentText) }
    }
}
