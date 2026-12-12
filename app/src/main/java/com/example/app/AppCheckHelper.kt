package com.example.app

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object AppCheckDiagnostics {
    @Volatile
    var activeProvider: String = "uninitialized"
        internal set

    @Volatile
    var isReady: Boolean = false
        internal set

    @Volatile
    var detail: String = "App Check not initialized yet."
        internal set

    fun statusSummary(): String =
        "buildType=${BuildConfig.BUILD_TYPE}, debug=${BuildConfig.DEBUG}, provider=$activeProvider, ready=$isReady ($detail)"
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Persist debug secret synchronously before DebugAppCheckProviderFactory initializes.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
                AppCheckDiagnostics.detail = "Debug token injected from launch intent."
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
                AppCheckDiagnostics.detail = "Debug build without launch-intent debug token (device UUID must be allowlisted or use Release build with reCAPTCHA Enterprise)."
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            AppCheckDiagnostics.activeProvider = "DebugAppCheckProviderFactory"
            AppCheckDiagnostics.isReady = true
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    AppCheckDiagnostics.activeProvider = "RecaptchaAppCheckProviderFactory"
                    AppCheckDiagnostics.isReady = true
                    AppCheckDiagnostics.detail = "reCAPTCHA Enterprise site key configured."
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    AppCheckDiagnostics.activeProvider = "RecaptchaMissing"
                    AppCheckDiagnostics.isReady = false
                    AppCheckDiagnostics.detail = "recaptcha_site_key resource string is blank."
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                AppCheckDiagnostics.activeProvider = "RecaptchaMissing"
                AppCheckDiagnostics.isReady = false
                AppCheckDiagnostics.detail = "recaptcha_site_key string resource not found."
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        AppCheckDiagnostics.activeProvider = "Error"
        AppCheckDiagnostics.isReady = false
        AppCheckDiagnostics.detail = e.localizedMessage ?: "App Check init failed"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
