package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit

data class CountryCodeOption(
    val code: String,
    val label: String
)

val COMMON_COUNTRY_CODES = listOf(
    CountryCodeOption("+20", "EG +20"),
    CountryCodeOption("+966", "SA +966"),
    CountryCodeOption("+971", "AE +971"),
    CountryCodeOption("+965", "KW +965"),
    CountryCodeOption("+962", "JO +962"),
    CountryCodeOption("+1", "US +1"),
    CountryCodeOption("+44", "UK +44"),
    CountryCodeOption("+49", "DE +49"),
    CountryCodeOption("+33", "FR +33")
)

sealed interface PhoneAuthState {
    data object Idle : PhoneAuthState
    data object Sending : PhoneAuthState
    data class CodeSent(
        val verificationId: String,
        val resendToken: PhoneAuthProvider.ForceResendingToken?,
        val phoneNumber: String
    ) : PhoneAuthState
    data object Verifying : PhoneAuthState
    data class Verified(val phoneNumber: String) : PhoneAuthState
    data class Error(val message: String) : PhoneAuthState
}

fun Context?.findActivity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/**
 * Normalizes a local or international phone number into strict E.164 format (+[country][number]).
 * Returns null if invalid.
 */
fun normalizePhoneNumber(countryCode: String, rawNumber: String): String? {
    val cleaned = rawNumber.trim()
        .replace(Regex("[\\s\\-().]"), "")
    if (cleaned.isEmpty()) return null

    val candidate = when {
        cleaned.startsWith("+") -> cleaned
        cleaned.startsWith("00") -> "+${cleaned.drop(2)}"
        else -> {
            val prefix = if (countryCode.startsWith("+")) countryCode else "+$countryCode"
            // Strip trunk prefix '0' for regional numbers like 010xxxxxxxx -> +2010xxxxxxxx
            val localDigits = cleaned.trimStart('0')
            "$prefix$localDigits"
        }
    }

    return candidate.takeIf { E164_REGEX.matches(it) }
}

private val E164_REGEX = Regex("^\\+[1-9]\\d{6,14}$")

object PhoneVerificationHelper {
    private const val TAG = "PhoneAuth"
    private const val TIMEOUT_SECONDS = 60L
    private const val PHONE_AUTH_APP_NAME = "full-mark-phone-auth"

    /**
     * Uses a dedicated FirebaseApp instance with the same project options so Phone Auth
     * does NOT attach the AI Logic reCAPTCHA App Check token (which triggers "Too many attempts"
     * on standalone APKs). Server-side Firebase Console App Check enforcement still applies.
     */
    fun getPhoneFirebaseApp(context: Context): FirebaseApp? {
        val appContext = context.applicationContext
        val defaultApp = FirebaseApp.getApps(appContext).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?: FirebaseApp.initializeApp(appContext)
            ?: return null

        val existing = FirebaseApp.getApps(appContext).firstOrNull { it.name == PHONE_AUTH_APP_NAME }
        return existing ?: FirebaseApp.initializeApp(appContext, defaultApp.options, PHONE_AUTH_APP_NAME)
    }

    fun getCurrentPhoneUser(context: Context) =
        getPhoneFirebaseApp(context)?.let { FirebaseAuth.getInstance(it).currentUser }

    private fun getPhoneFirebaseAuth(context: Context): FirebaseAuth {
        val phoneApp = getPhoneFirebaseApp(context) ?: return Firebase.auth
        return FirebaseAuth.getInstance(phoneApp)
    }

    fun sendVerificationCode(
        activity: Activity,
        e164Phone: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onStateChange: (PhoneAuthState) -> Unit
    ) {
        onStateChange(PhoneAuthState.Sending)
        val phoneAuth = getPhoneFirebaseAuth(activity)

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                Log.d(TAG, "Auto-verification completed for phone sign-in")
                signInWithPhoneCredential(phoneAuth, credential, e164Phone, onStateChange)
            }

            override fun onVerificationFailed(e: FirebaseException) {
                Log.w(TAG, "Phone verification failed: ${e.message}", e)
                onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e)))
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                Log.d(TAG, "SMS verification code sent")
                onStateChange(
                    PhoneAuthState.CodeSent(
                        verificationId = verificationId,
                        resendToken = token,
                        phoneNumber = e164Phone
                    )
                )
            }
        }

        val optionsBuilder = PhoneAuthOptions.newBuilder(phoneAuth)
            .setPhoneNumber(e164Phone)
            .setTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        if (resendToken != null) {
            optionsBuilder.setForceResendingToken(resendToken)
        }

        try {
            PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
        } catch (e: Exception) {
            Log.w(TAG, "verifyPhoneNumber threw exception: ${e.message}", e)
            onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e)))
        }
    }

    fun verifyCode(
        context: Context,
        verificationId: String,
        rawCode: String,
        e164Phone: String,
        onStateChange: (PhoneAuthState) -> Unit
    ) {
        val code = rawCode.trim()
        if (!code.matches(Regex("^\\d{6}$"))) {
            onStateChange(PhoneAuthState.Error("Please enter all 6 digits of the verification code."))
            return
        }

        val credential = try {
            PhoneAuthProvider.getCredential(verificationId, code)
        } catch (e: Exception) {
            onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e)))
            return
        }

        signInWithPhoneCredential(getPhoneFirebaseAuth(context), credential, e164Phone, onStateChange)
    }

    fun signOut(context: Context) {
        runCatching { Firebase.auth.signOut() }
        runCatching {
            val phoneApp = FirebaseApp.getApps(context.applicationContext)
                .firstOrNull { it.name == PHONE_AUTH_APP_NAME }
            if (phoneApp != null) {
                FirebaseAuth.getInstance(phoneApp).signOut()
            }
        }
    }

    private fun signInWithPhoneCredential(
        phoneAuth: FirebaseAuth,
        credential: PhoneAuthCredential,
        e164Phone: String,
        onStateChange: (PhoneAuthState) -> Unit
    ) {
        onStateChange(PhoneAuthState.Verifying)
        phoneAuth.signInWithCredential(credential)
            .addOnSuccessListener { result ->
                val verifiedPhone = result.user?.phoneNumber?.takeIf { it.isNotBlank() } ?: e164Phone
                onStateChange(PhoneAuthState.Verified(verifiedPhone))
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "Phone credential sign-in failed: ${e.message}", e)
                onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e)))
            }
    }

    private fun friendlyPhoneAuthError(e: Exception): String {
        val code = (e as? FirebaseAuthException)?.errorCode.orEmpty()
        val msg = e.message.orEmpty()

        return when {
            msg.contains("app check", ignoreCase = true) || msg.contains("appcheck", ignoreCase = true) ->
                "Firebase Console is still enforcing App Check on Authentication. Open App Check → APIs → Authentication and set it to Unenforced."
            code == "ERROR_INVALID_PHONE_NUMBER" || msg.contains("INVALID_PHONE_NUMBER", ignoreCase = true) ->
                "Please enter a valid phone number with country code (e.g. +201001234567)."
            code == "ERROR_INVALID_VERIFICATION_CODE" || e is FirebaseAuthInvalidCredentialsException ->
                "That 6-digit code is incorrect or expired. Please check it and try again."
            code == "ERROR_SESSION_EXPIRED" || msg.contains("SESSION_EXPIRED", ignoreCase = true) ->
                "This code has expired. Tap Resend Code to get a new SMS."
            code == "ERROR_QUOTA_EXCEEDED" || code == "ERROR_TOO_MANY_REQUESTS" ||
                msg.contains("TOO_MANY_REQUESTS", ignoreCase = true) ||
                msg.contains("QUOTA_EXCEEDED", ignoreCase = true) ||
                msg.contains("too many attempts", ignoreCase = true) ->
                "Too many SMS attempts for this device/number right now. Wait a while or switch Wi-Fi/mobile data, or use a Firebase test phone number."
            msg.contains("BILLING_NOT_ENABLED", ignoreCase = true) ->
                "Real SMS requires upgrading Firebase project gen-lang-client-0228878730 to the Blaze plan (first 10 SMS/day free), or add test phone numbers in Authentication → Sign-in method → Phone."
            code == "ERROR_OPERATION_NOT_ALLOWED" || msg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ->
                "Phone sign-in is disabled. Enable Phone under Authentication → Sign-in method in Firebase Console (gen-lang-client-0228878730)."
            msg.contains("APP_NOT_AUTHORIZED", ignoreCase = true) ||
                msg.contains("MISSING_CLIENT_IDENTIFIER", ignoreCase = true) ||
                msg.contains("SAFETY_NET", ignoreCase = true) ->
                "This APK isn't authorized for Phone Auth yet. Make sure the SHA-1/SHA-256 fingerprint is registered in Firebase Console."
            msg.contains("network", ignoreCase = true) ->
                "No internet connection. Please check your network and try again."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Could not send verification code right now. Please try again."
        }
    }
}
