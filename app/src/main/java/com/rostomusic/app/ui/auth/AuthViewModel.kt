package com.rostomusic.app.ui.auth

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rostomusic.app.R
import com.rostomusic.app.data.auth.AuthCancelled
import com.rostomusic.app.data.auth.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Sign-in and sign-up: one request at a time, its error or confirmation shown under the form. */
@HiltViewModel
class AuthViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    /** A string resource. */
    var error by mutableStateOf<Int?>(null)
        private set
    /** Set after a password reset was sent: the address it went to. */
    var resetSentTo by mutableStateOf<String?>(null)
        private set

    fun signIn(email: String, password: String) = request { auth.signIn(email, password) }
    fun signUp(name: String, email: String, password: String) = request {
        auth.signUp(name, email, password)
        // The sign-up sent the link: a new one may be asked for in a minute.
        resendAt = System.currentTimeMillis() + 60_000
    }
    fun google(activity: Context) = request { auth.signInWithGoogle(activity) }

    fun resetPassword(email: String) {
        if (email.isBlank()) {
            error = R.string.auth_enter_email_first
            return
        }
        request {
            auth.sendPasswordReset(email)
            resetSentTo = email.trim()
        }
    }

    /** The address being verified. */
    val email: String? get() = auth.user.value?.email
    /** When "Renvoyer l'e-mail" is allowed again (epoch ms); right away for an account signed in unverified. */
    var resendAt by mutableStateOf(0L)
        private set
    /** Set after the e-mail was sent again, to confirm it. */
    var linkSent by mutableStateOf(false)
        private set

    /** Sends the verification e-mail again; one a minute. */
    fun sendLink() = request {
        auth.sendLink()
        linkSent = true
        resendAt = System.currentTimeMillis() + 60_000
    }

    /** "J'ai cliqué sur le lien": says so when the address is still not verified. */
    fun checkVerified() = request {
        if (!auth.refreshVerified()) error = R.string.verify_not_yet
    }

    /** Checked quietly on return to the app and every few seconds: no spinner, no message. */
    suspend fun checkQuietly() {
        if (!busy) runCatching { auth.refreshVerified() }
    }

    /** "Réessayer" on the connection screen: the account is checked online again. */
    fun retryCheck() = request {
        if (!auth.checkAccount()) error = R.string.auth_error_network
    }

    fun signOut() {
        clearMessages()
        auth.signOut()
    }

    /** Clears the message when the user switches between sign-in and sign-up. */
    fun clearMessages() {
        error = null
        resetSentTo = null
        linkSent = false
    }

    private fun request(block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            error = null
            resetSentTo = null
            linkSent = false
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthCancelled) {
                // The Google sheet was closed: nothing to say.
            } catch (e: Exception) {
                error = AuthRepository.messageFor(e)
            } finally {
                busy = false
            }
        }
    }
}
