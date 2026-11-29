package com.rostomusic.app.data.auth

import android.content.Context
import androidx.annotation.StringRes
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.rostomusic.app.BuildConfig
import com.rostomusic.app.R
import com.rostomusic.app.core.beta.BetaGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Thrown when the user closes Google's account sheet: not an error to show. */
class AuthCancelled : Exception()

/** The address is not a Google, Yahoo or Microsoft one. */
class EmailNotAllowed : Exception()

/**
 * The Rostomusic account (Firebase Authentication): e-mail and password, or Google through Android's
 * Credential Manager. Off until app/google-services.json is added at build time ([enabled] false): the
 * app then opens without an account, as before, and Firebase is never touched.
 * The session is kept on the phone by Firebase, so once signed in the app also opens offline.
 */
@Singleton
class AuthRepository @Inject constructor(@ApplicationContext private val context: Context) {
    // The screen tests (Robolectric) run without Firebase, which they cannot start: no account there.
    val enabled: Boolean = BuildConfig.ACCOUNTS && android.os.Build.FINGERPRINT != "robolectric"
    private val auth: FirebaseAuth? = if (enabled) FirebaseAuth.getInstance() else null

    private val _user = MutableStateFlow(auth?.currentUser)
    /** The signed-in account, or null. */
    val user: StateFlow<FirebaseUser?> = _user

    // Its own flow: after a reload Firebase keeps the same user object, so [user] would not emit again.
    private val _verified = MutableStateFlow(auth?.currentUser?.isEmailVerified == true)
    /** Whether the account's address is verified (Google accounts always are). */
    val verified: StateFlow<Boolean> = _verified

    private val _offlineTooLong = MutableStateFlow(enabled && auth?.currentUser != null && BetaGuard.offlineTooLong(context))
    /** The account could not be checked online for 7 days: the app asks for a connection. */
    val offlineTooLong: StateFlow<Boolean> = _offlineTooLong

    private val _betaEnded = MutableStateFlow(BetaGuard.ended(context))
    /** The beta is over: the app stops here for good. */
    val betaEnded: StateFlow<Boolean> = _betaEnded

    init {
        auth?.addAuthStateListener {
            _user.value = it.currentUser
            _verified.value = it.currentUser?.isEmailVerified == true
        }
    }

    private fun firebase(): FirebaseAuth = auth ?: error("Accounts are off (no google-services.json)")

    suspend fun signIn(email: String, password: String) {
        if (!allowed(email)) throw EmailNotAllowed()
        firebase().signInWithEmailAndPassword(email.trim(), password).await()
        BetaGuard.markChecked(context)
        _offlineTooLong.value = false
    }

    /** Creates the account, sets its display name, then sends Firebase's verification link (see [sendLink]). */
    suspend fun signUp(name: String, email: String, password: String) {
        if (!allowed(email)) throw EmailNotAllowed()
        val user = firebase().createUserWithEmailAndPassword(email.trim(), password).await().user ?: return
        if (name.isNotBlank()) runCatching { user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await() }
        // The account exists even if this fails: the verify screen offers to send it again.
        runCatching { user.sendEmailVerification().await() }
        BetaGuard.markChecked(context)
        _offlineTooLong.value = false
    }

    /** Sends Firebase's verification e-mail (the project's "Vérification de l'adresse e-mail" template) again. */
    suspend fun sendLink() {
        val user = firebase().currentUser ?: return
        user.sendEmailVerification().await()
    }

    /** Asks Firebase whether the link was opened; true once the address is verified. */
    suspend fun refreshVerified(): Boolean {
        val user = firebase().currentUser ?: return false
        user.reload().await()
        val ok = firebase().currentUser?.isEmailVerified == true
        // A fresh token carries email_verified, for any server rule that reads it.
        if (ok) runCatching { user.getIdToken(true).await() }
        _verified.value = ok
        return ok
    }

    suspend fun sendPasswordReset(email: String) {
        firebase().sendPasswordResetEmail(email.trim()).await()
    }

    /**
     * Opens Google's account sheet (it needs the activity as [activity]), then signs in with the chosen account.
     * Throws [AuthCancelled] when the sheet is closed.
     */
    suspend fun signInWithGoogle(activity: Context) {
        // shortcut: looked up by name because the google-services plugin only generates it when the file is there.
        @Suppress("DiscouragedApi")
        val id = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        check(id != 0) { "default_web_client_id missing: enable Google sign-in in Firebase, then download google-services.json again" }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(activity.getString(id)).build())
            .build()
        val credential = try {
            CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (e: GetCredentialCancellationException) {
            throw AuthCancelled()
        }
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Unexpected credential ${credential.type}" }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        val result = firebase().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        if (!allowed(result.user?.email.orEmpty())) {
            // A Google account on another domain (e.g. a company one): refused, and not kept if just made.
            if (result.additionalUserInfo?.isNewUser == true) runCatching { result.user?.delete()?.await() }
            signOut()
            throw EmailNotAllowed()
        }
        BetaGuard.markChecked(context)
        _offlineTooLong.value = false
    }

    /**
     * On start and on every return to the app: is the beta over, and does the account still exist on
     * the server? A deleted or disabled account, or one on a refused domain, is signed out. With no
     * network nothing changes, until [BetaGuard.OFFLINE_LIMIT]. Returns true when the server answered.
     */
    suspend fun checkAccount(): Boolean {
        _betaEnded.value = BetaGuard.ended(context)
        val a = auth ?: return false
        val user = a.currentUser ?: return false
        if (!allowed(user.email.orEmpty())) {
            signOut()
            return false
        }
        val ok = try {
            user.reload().await()
            true
        } catch (e: FirebaseAuthInvalidUserException) {
            signOut()
            return false
        } catch (e: Exception) {
            false
        }
        if (ok) {
            BetaGuard.markChecked(context)
            withContext(Dispatchers.IO) { BetaGuard.syncServerTime(context) }
            _betaEnded.value = BetaGuard.ended(context)
        }
        _offlineTooLong.value = BetaGuard.offlineTooLong(context)
        return ok
    }

    fun signOut() {
        auth?.signOut()
        BetaGuard.forgetCheck(context)
        _offlineTooLong.value = false
    }

    /** Deletes the account for good. Firebase asks for a recent sign-in: see [messageFor]. */
    suspend fun deleteAccount() {
        firebase().currentUser?.delete()?.await()
    }

    companion object {
        /** Google, Yahoo and Microsoft addresses only. */
        private val DOMAINS = setOf(
            "gmail.com", "googlemail.com",
            "yahoo.com", "yahoo.fr", "yahoo.co.uk", "yahoo.ca", "yahoo.de", "yahoo.es", "yahoo.it", "yahoo.be", "ymail.com", "rocketmail.com",
            "outlook.com", "outlook.fr", "hotmail.com", "hotmail.fr", "hotmail.co.uk", "hotmail.be", "live.com", "live.fr", "live.be", "msn.com",
        )

        fun allowed(email: String): Boolean = email.trim().substringAfterLast('@', "").lowercase() in DOMAINS

        /** What to tell the user about [e]. Wrong address and wrong password read the same, on purpose. */
        @StringRes
        fun messageFor(e: Throwable): Int = when (e) {
            is EmailNotAllowed -> R.string.auth_error_domain
            is FirebaseAuthWeakPasswordException -> R.string.auth_error_weak
            is FirebaseAuthInvalidCredentialsException ->
                if (e.errorCode == "ERROR_INVALID_EMAIL") R.string.auth_error_email else R.string.auth_error_wrong
            is FirebaseAuthInvalidUserException -> R.string.auth_error_wrong
            is FirebaseAuthUserCollisionException -> R.string.auth_error_exists
            is FirebaseAuthRecentLoginRequiredException -> R.string.auth_error_recent
            is FirebaseTooManyRequestsException -> R.string.auth_error_too_many
            is FirebaseNetworkException -> R.string.auth_error_network
            is NoCredentialException -> R.string.auth_error_no_google
            else -> R.string.auth_error_generic
        }
    }
}
