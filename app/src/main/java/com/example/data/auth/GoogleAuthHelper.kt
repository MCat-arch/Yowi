package com.example.data.auth

import android.accounts.Account
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG_AUTH = "YowiAuth"
private const val TAG_GMAIL_AUTH = "YowiGmailAuth"

const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId) }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
    onAutoSignInError: (String) -> Unit = {}
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: NoCredentialException) {
            onUnauthenticated()
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG_AUTH, "Auto sign-in cancelled or rejected: ${e.message}", e)
            onUnauthenticated()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseNetworkException) {
            Log.w(TAG_AUTH, "Network error during auto sign-in", e)
            onAutoSignInError("Network unavailable while checking your Google session. Check your internet connection and tap Continue with Google.")
            onUnauthenticated()
        } catch (e: Exception) {
            Log.w(TAG_AUTH, "Auto sign-in did not complete: ${e.message}", e)
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String) -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found. Provide app/google-services.json when building.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type returned by Google Sign-In (${cred.type}).")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG_AUTH, "Google Sign-In flow cancelled or rejected: ${e.message}", e)
            val detail = e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                ?: e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Play Services returned cancellation."
            onAuthCancelled(
                "Sign-in was cancelled or rejected by Google Play Services ($detail). " +
                    "If you tapped Continue and nothing happened, this APK's signing SHA-1 likely does not match Firebase's registered SHA-1."
            )
        } catch (e: NoCredentialException) {
            Log.w(TAG_AUTH, "No Google credential available on device: ${e.message}", e)
            onAuthError("No Google account found on this device. Add a Google account in device Settings and try again.")
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.e(TAG_AUTH, "Credential provider configuration error", e)
            onAuthError("Google Play Services Credential Manager is unavailable or misconfigured on this device (${e.localizedMessage ?: "missing provider"}).")
        } catch (e: GetCredentialInterruptedException) {
            Log.w(TAG_AUTH, "Google Sign-In interrupted", e)
            onAuthError("Google Sign-In was interrupted. Please tap Continue with Google to retry.")
        } catch (e: GetCredentialException) {
            Log.e(TAG_AUTH, "Credential Manager error: ${e.type}", e)
            onAuthError("Google Sign-In failed (${e.type}): ${e.localizedMessage ?: "Unknown credential error."}")
        } catch (e: FirebaseNetworkException) {
            Log.e(TAG_AUTH, "Firebase Auth network error", e)
            onAuthError("Cannot reach Firebase Authentication. Check your internet connection and try again.")
        } catch (e: FirebaseAuthException) {
            Log.e(TAG_AUTH, "Firebase Auth error code=${e.errorCode}", e)
            onAuthError("Firebase Authentication error (${e.errorCode}): ${e.localizedMessage ?: "Sign-in rejected."}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG_AUTH, "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Google Sign-In failed (${e.javaClass.simpleName}).")
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG_AUTH, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

sealed interface GmailAuthOutcome {
    data class Authorized(
        val accessToken: String,
        val grantedScopes: List<String>
    ) : GmailAuthOutcome

    data class NeedsUserConsent(
        val pendingIntent: PendingIntent
    ) : GmailAuthOutcome

    data class Error(val message: String) : GmailAuthOutcome
}

object GmailAuthHelper {
    suspend fun requestOrRefreshAuthorization(
        context: Context,
        targetEmail: String? = null
    ): GmailAuthOutcome {
        return try {
            val activity = context.findActivity()
            val client = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context.applicationContext)
            }
            val builder = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(GMAIL_READONLY_SCOPE)))
            val cleanEmail = targetEmail?.trim()?.takeIf { it.contains("@") }
            if (cleanEmail != null) {
                builder.setAccount(Account(cleanEmail, "com.google"))
            }
            val result = client.authorize(builder.build()).await()
            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                if (pendingIntent != null) {
                    GmailAuthOutcome.NeedsUserConsent(pendingIntent)
                } else {
                    GmailAuthOutcome.Error("Gmail consent UI could not be opened.")
                }
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    GmailAuthOutcome.Authorized(
                        accessToken = token,
                        grantedScopes = result.grantedScopes.ifEmpty { listOf(GMAIL_READONLY_SCOPE) }
                    )
                } else {
                    GmailAuthOutcome.Error("Gmail access token was empty after authorization.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            Log.e(TAG_GMAIL_AUTH, "Gmail Play Services ApiException status=${e.statusCode}", e)
            val hint = when (e.statusCode) {
                CommonStatusCodes.CANCELED ->
                    "Gmail consent was cancelled or blocked for this account. Unverified Gmail OAuth apps only allow the developer/Test Users — use 'Add IMAP Email' with a Google App Password to connect any email."
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "Google Play Services returned DEVELOPER_ERROR (check APK SHA-1 & OAuth client)."
                CommonStatusCodes.NETWORK_ERROR ->
                    "Network error while contacting Google Play Services."
                else ->
                    "Google blocked Gmail OAuth (code ${e.statusCode}). For non-developer emails, add the email as an OAuth Test User or connect via 'Add IMAP Email' using a Google App Password."
            }
            GmailAuthOutcome.Error(hint)
        } catch (e: Exception) {
            Log.e(TAG_GMAIL_AUTH, "Gmail authorization check failed", e)
            GmailAuthOutcome.Error(
                e.localizedMessage ?: "Unable to verify Gmail authorization."
            )
        }
    }

    fun extractAuthorizationFromIntent(context: Context, intent: Intent?): GmailAuthOutcome {
        if (intent == null) {
            return GmailAuthOutcome.Error("No authorization result returned.")
        }
        return try {
            val activity = context.findActivity()
            val client = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context.applicationContext)
            }
            val result = client.getAuthorizationResultFromIntent(intent)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                GmailAuthOutcome.Authorized(
                    accessToken = token,
                    grantedScopes = result.grantedScopes.ifEmpty { listOf(GMAIL_READONLY_SCOPE) }
                )
            } else {
                GmailAuthOutcome.Error("Gmail read permission was not granted.")
            }
        } catch (e: Exception) {
            Log.e(TAG_GMAIL_AUTH, "Failed to read Gmail authorization result", e)
            GmailAuthOutcome.Error(e.localizedMessage ?: "Gmail authorization cancelled or failed.")
        }
    }
}
