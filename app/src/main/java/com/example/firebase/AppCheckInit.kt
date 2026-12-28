package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
var activeAppCheckProvider: String = "uninitialized"
    private set

@Volatile
var lastAppCheckRefreshError: String? = null
    private set

@Volatile
private var lastForceRefreshAttemptMs: Long = 0L

private const val FORCE_REFRESH_COOLDOWN_MS = 2 * 60 * 1000L

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val firebaseApp = FirebaseApp.getApps(context).firstOrNull()
        if (firebaseApp == null) {
            activeAppCheckProvider = "missing-firebase-app"
            Log.e(TAG, "FirebaseApp could not be initialized. Check google-services.json.")
            return
        }

        val appCheck = FirebaseAppCheck.getInstance()
        val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
        if (BuildConfig.DEBUG && !debugToken.isNullOrEmpty()) {
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX${firebaseApp.persistenceKey}",
                Context.MODE_PRIVATE
            )
            // Must use commit() synchronously before DebugAppCheckProviderFactory reads it.
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, debugToken)
                .commit()
            Log.d(TAG, "App Check debug secret configured successfully.")

            appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            appCheck.setTokenAutoRefreshEnabled(true)
            activeAppCheckProvider = "debug-intent"
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            return
        }

        // Release builds and standalone debug APKs installed directly on devices use reCAPTCHA Enterprise.
        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        if (resId != 0) {
            val siteKey = context.getString(resId)
            if (siteKey.isNotBlank() && siteKey != "recaptcha-site-key-pending-publish") {
                appCheck.installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                appCheck.setTokenAutoRefreshEnabled(true)
                activeAppCheckProvider = "recaptcha"
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                return
            }
        }

        if (BuildConfig.DEBUG) {
            appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            appCheck.setTokenAutoRefreshEnabled(true)
            activeAppCheckProvider = "debug-fallback"
            Log.w(TAG, "No debug token extra or valid recaptcha_site_key found; fell back to DebugAppCheckProviderFactory.")
        } else {
            activeAppCheckProvider = "missing-recaptcha-key"
            Log.e(TAG, "recaptcha_site_key resource missing or invalid.")
        }
    } catch (e: Exception) {
        activeAppCheckProvider = "init-error"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun isRateLimitedAppCheckError(text: String?): Boolean {
    val msg = text.orEmpty().lowercase()
    return "too many attempts" in msg || "throttle" in msg || "rate limit" in msg || "429" in msg
}

suspend fun forceRefreshAppCheckToken(): Result<String> {
    val now = System.currentTimeMillis()
    val previousError = lastAppCheckRefreshError
    if (isRateLimitedAppCheckError(previousError) && (now - lastForceRefreshAttemptMs) < FORCE_REFRESH_COOLDOWN_MS) {
        return Result.failure(IllegalStateException(previousError ?: "Too many attempts."))
    }
    if (lastForceRefreshAttemptMs != 0L && (now - lastForceRefreshAttemptMs) < FORCE_REFRESH_COOLDOWN_MS) {
        return Result.failure(IllegalStateException("App Check cooldown active."))
    }
    lastForceRefreshAttemptMs = now
    return suspendCancellableCoroutine { cont ->
        try {
            val appCheck = FirebaseAppCheck.getInstance()
            appCheck.getAppCheckToken(true)
                .addOnSuccessListener { result ->
                    lastAppCheckRefreshError = null
                    if (cont.isActive) {
                        cont.resume(Result.success(result.token))
                    }
                }
                .addOnFailureListener { error ->
                    lastAppCheckRefreshError = error.localizedMessage ?: error.javaClass.simpleName
                    Log.w(TAG, "App Check force-refresh failed ($activeAppCheckProvider)", error)
                    if (cont.isActive) {
                        cont.resume(Result.failure(error))
                    }
                }
        } catch (e: Exception) {
            lastAppCheckRefreshError = e.localizedMessage ?: e.javaClass.simpleName
            Log.w(TAG, "App Check force-refresh threw ($activeAppCheckProvider)", e)
            if (cont.isActive) {
                cont.resume(Result.failure(e))
            }
        }
    }
}

fun isAppCheckError(error: Throwable): Boolean {
    val msg = error.message.orEmpty().lowercase()
    return "app check" in msg || "appcheck" in msg || "attestation" in msg
}

fun formatAiErrorMessage(error: Throwable): String {
    if (!isAppCheckError(error)) {
        return error.localizedMessage ?: "Request failed. Please try again."
    }
    val detail = lastAppCheckRefreshError?.takeIf { it.isNotBlank() }?.let { "\nDetail: $it" }.orEmpty()
    if (isRateLimitedAppCheckError(error.message) || isRateLimitedAppCheckError(lastAppCheckRefreshError)) {
        return "App Check temporarily paused (Too many attempts). Wait a bit without retrying repeatedly, or add a debug token for your tablet in Firebase Console → App Check.$detail"
    }
    return when (activeAppCheckProvider) {
        "debug-fallback" -> "App Check key (recaptcha_site_key) is missing in this APK build. Rebuild after ensuring firebase_applet_config.xml is in your GitHub repo.$detail"
        "missing-recaptcha-key" -> "reCAPTCHA site key is missing in this release APK. Check firebase_applet_config.xml.$detail"
        "recaptcha" -> "Firebase App Check token is invalid (provider: reCAPTCHA). Enable Automatic date & time, turn off VPN/Private DNS, clear app cache, or check App Check in Firebase Console.$detail"
        else -> "Firebase App Check token is invalid ($activeAppCheckProvider). Check network/time settings and try again.$detail"
    }
}

fun formatPhoneAuthAppCheckMessage(isOptionalSignUp: Boolean): String {
    val detail = lastAppCheckRefreshError?.takeIf { it.isNotBlank() }?.let { "\nDetail: $it" }.orEmpty()
    val signUpTip = if (isOptionalSignUp) {
        "\n\nTip: You can tap Create Account below to sign up with Email & Password right now."
    } else {
        "\n\nTip: You can switch to Log In / Sign Up to use Email & Password while you finish setup."
    }
    return when (activeAppCheckProvider) {
        "debug-fallback" ->
            "SMS check failed: App Check key is missing in this APK build (provider: debug-fallback). Push the latest firebase_applet_config.xml to GitHub and rebuild Full-Mark.apk.$detail$signUpTip"
        "missing-recaptcha-key" ->
            "SMS check failed: reCAPTCHA site key is missing in this release APK. Ensure firebase_applet_config.xml is pushed to GitHub and rebuild.$detail$signUpTip"
        else ->
            "SMS verification was blocked by Firebase App Check (provider: $activeAppCheckProvider).$detail\n\nTo fix in Firebase Console (gen-lang-client-0228878730):\n1. App Check → APIs → Authentication → set to Unenforced (or register your provider/debug token).\n2. Authentication → Sign-in method → enable Phone (Blaze plan needed for real SMS, or add test numbers).$signUpTip"
    }
}
