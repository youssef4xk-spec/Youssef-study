package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.example.firebase.forceRefreshAppCheckToken
import com.example.firebase.formatPhoneAuthAppCheckMessage
import com.example.firebase.isAppCheckError
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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

    fun sendVerificationCode(
        activity: Activity,
        e164Phone: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        scope: CoroutineScope,
        isOptionalSignUp: Boolean = false,
        hasRetriedAppCheck: Boolean = false,
        onStateChange: (PhoneAuthState) -> Unit
    ) {
        onStateChange(PhoneAuthState.Sending)

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                Log.d(TAG, "Auto-verification completed for phone sign-in")
                signInWithPhoneCredential(
                    credential = credential,
                    e164Phone = e164Phone,
                    isOptionalSignUp = isOptionalSignUp,
                    onStateChange = onStateChange
                )
            }

            override fun onVerificationFailed(e: FirebaseException) {
                Log.w(TAG, "Phone verification failed: ${e.message}", e)
                if (isAppCheckError(e) && !hasRetriedAppCheck) {
                    scope.launch {
                        val refresh = forceRefreshAppCheckToken()
                        if (refresh.isSuccess) {
                            Log.d(TAG, "App Check token refreshed; retrying phone verification once.")
                            sendVerificationCode(
                                activity = activity,
                                e164Phone = e164Phone,
                                resendToken = resendToken,
                                scope = scope,
                                isOptionalSignUp = isOptionalSignUp,
                                hasRetriedAppCheck = true,
                                onStateChange = onStateChange
                            )
                        } else {
                            onStateChange(PhoneAuthState.Error(formatPhoneAuthAppCheckMessage(isOptionalSignUp)))
                        }
                    }
                    return
                }
                onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e, isOptionalSignUp)))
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

        val optionsBuilder = PhoneAuthOptions.newBuilder(Firebase.auth)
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
            onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e, isOptionalSignUp)))
        }
    }

    fun verifyCode(
        verificationId: String,
        rawCode: String,
        e164Phone: String,
        isOptionalSignUp: Boolean = false,
        onStateChange: (PhoneAuthState) -> Unit
    ) {
        val code = rawCode.trim()
        if (!code.matches(Regex("^\\d{6}$"))) {
            onStateChange(PhoneAuthState.Error("Please enter the 6-digit verification code."))
            return
        }

        val credential = try {
            PhoneAuthProvider.getCredential(verificationId, code)
        } catch (e: Exception) {
            onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e, isOptionalSignUp)))
            return
        }

        signInWithPhoneCredential(credential, e164Phone, isOptionalSignUp, onStateChange)
    }

    private fun signInWithPhoneCredential(
        credential: PhoneAuthCredential,
        e164Phone: String,
        isOptionalSignUp: Boolean,
        onStateChange: (PhoneAuthState) -> Unit
    ) {
        onStateChange(PhoneAuthState.Verifying)
        Firebase.auth.signInWithCredential(credential)
            .addOnSuccessListener { result ->
                val verifiedPhone = result.user?.phoneNumber?.takeIf { it.isNotBlank() } ?: e164Phone
                onStateChange(PhoneAuthState.Verified(verifiedPhone))
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "Phone credential sign-in failed: ${e.message}", e)
                onStateChange(PhoneAuthState.Error(friendlyPhoneAuthError(e, isOptionalSignUp)))
            }
    }

    private fun friendlyPhoneAuthError(e: Exception, isOptionalSignUp: Boolean): String {
        if (isAppCheckError(e)) {
            return formatPhoneAuthAppCheckMessage(isOptionalSignUp)
        }

        val code = (e as? FirebaseAuthException)?.errorCode.orEmpty()
        val msg = e.message.orEmpty()

        return when {
            code == "ERROR_INVALID_PHONE_NUMBER" || msg.contains("INVALID_PHONE_NUMBER", ignoreCase = true) ->
                "Please enter a valid phone number with its country code (e.g. +201001234567)."
            code == "ERROR_INVALID_VERIFICATION_CODE" || e is FirebaseAuthInvalidCredentialsException ->
                "That verification code is invalid or expired. Please check it and try again."
            code == "ERROR_SESSION_EXPIRED" || msg.contains("SESSION_EXPIRED", ignoreCase = true) ->
                "The verification code has expired. Tap Resend Code to get a new SMS."
            code == "ERROR_QUOTA_EXCEEDED" || code == "ERROR_TOO_MANY_REQUESTS" ||
                msg.contains("TOO_MANY_REQUESTS", ignoreCase = true) ||
                msg.contains("QUOTA_EXCEEDED", ignoreCase = true) ->
                "Too many SMS attempts. Please wait a bit before requesting another code."
            msg.contains("BILLING_NOT_ENABLED", ignoreCase = true) ->
                "Real SMS verification requires the Firebase Blaze plan (first 10 SMS/day are free). Upgrade project gen-lang-client-0228878730 in Firebase Console, or add test phone numbers under Authentication > Sign-in method > Phone."
            code == "ERROR_OPERATION_NOT_ALLOWED" || msg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ->
                "Phone sign-in is not turned on yet. Enable Phone under Authentication > Sign-in method in Firebase Console for project gen-lang-client-0228878730."
            msg.contains("APP_NOT_AUTHORIZED", ignoreCase = true) ||
                msg.contains("MISSING_CLIENT_IDENTIFIER", ignoreCase = true) ||
                msg.contains("SAFETY_NET", ignoreCase = true) ->
                "This app build isn't authorized for SMS verification yet. Confirm the APK SHA-1/SHA-256 fingerprint is registered in Firebase Console and Play Integrity / reCAPTCHA is enabled."
            msg.contains("network", ignoreCase = true) ->
                "Network error. Please check your internet connection and try again."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Could not verify phone number right now. Please try again."
        }
    }
}
