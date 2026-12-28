package com.example.auth

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Handles Firebase Email/Password authentication and real Firebase email verification links.
 * Uses a dedicated secondary FirebaseApp ("full-mark-email-auth") so the AI Coach
 * RecaptchaAppCheckProviderFactory token on the default app does not interfere with Auth requests.
 *
 * Note: Firebase Auth sends a verification LINK email (not a 6-digit numeric OTP code).
 */
object EmailAuthHelper {
    private const val TAG = "EmailAuth"
    private const val EMAIL_AUTH_APP_NAME = "full-mark-email-auth"

    fun getAuthFirebaseApp(context: Context): FirebaseApp? {
        val appContext = context.applicationContext
        val defaultApp = FirebaseApp.getApps(appContext).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?: FirebaseApp.initializeApp(appContext)
            ?: return null

        val existing = FirebaseApp.getApps(appContext).firstOrNull { it.name == EMAIL_AUTH_APP_NAME }
        return existing ?: FirebaseApp.initializeApp(appContext, defaultApp.options, EMAIL_AUTH_APP_NAME)
    }

    private fun getFirebaseAuth(context: Context): FirebaseAuth {
        val authApp = getAuthFirebaseApp(context) ?: return Firebase.auth
        return FirebaseAuth.getInstance(authApp)
    }

    fun getCurrentUser(context: Context): FirebaseUser? =
        getAuthFirebaseApp(context)?.let { FirebaseAuth.getInstance(it).currentUser }

    suspend fun signUpWithEmail(
        context: Context,
        email: String,
        password: String,
        displayName: String
    ): Result<FirebaseUser> {
        val auth = getFirebaseAuth(context)
        return try {
            val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
            val user = result.user
                ?: return Result.failure(IllegalStateException("Account could not be created. Please try again."))

            val safeName = displayName.trim().ifBlank { email.trim().substringBefore("@").take(40) }
            runCatching {
                user.updateProfile(
                    UserProfileChangeRequest.Builder()
                        .setDisplayName(safeName)
                        .build()
                ).await()
            }.onFailure { e ->
                Log.w(TAG, "Display name update failed after signup: ${e.message}")
            }

            // Send the real Firebase verification link email immediately on sign-up
            runCatching {
                user.sendEmailVerification().await()
            }.onFailure { e ->
                Log.w(TAG, "Initial verification email send failed: ${e.message}", e)
                return Result.failure(
                    IllegalStateException(
                        "Account created, but we couldn't send the verification email yet. ${friendlyEmailAuthError(e)}"
                    )
                )
            }

            Log.d(TAG, "Created Firebase user and sent verification email for uid=${user.uid}")
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Email sign-up failed: ${e.message}", e)
            Result.failure(IllegalStateException(friendlyEmailAuthError(e)))
        }
    }

    suspend fun logInWithEmail(
        context: Context,
        email: String,
        password: String
    ): Result<FirebaseUser> {
        val auth = getFirebaseAuth(context)
        return try {
            val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
            val user = result.user
                ?: return Result.failure(IllegalStateException("Log in failed. Please try again."))
            runCatching { user.reload().await() }
            if (user.isEmailVerified) {
                runCatching { user.getIdToken(true).await() }
            }
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Email log-in failed: ${e.message}", e)
            Result.failure(IllegalStateException(friendlyEmailAuthError(e)))
        }
    }

    suspend fun sendVerificationEmail(context: Context): Result<Unit> {
        val user = getCurrentUser(context)
            ?: return Result.failure(IllegalStateException("Please sign in again to resend the verification email."))
        return try {
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Resend verification email failed: ${e.message}", e)
            Result.failure(IllegalStateException(friendlyEmailAuthError(e)))
        }
    }

    /**
     * Reloads the active Firebase user and refreshes the ID token once verified so Firestore
     * rules immediately see request.auth.token.email_verified == true.
     */
    suspend fun checkEmailVerified(context: Context): Result<Boolean> {
        val user = getCurrentUser(context)
            ?: return Result.failure(IllegalStateException("Session expired. Please log in again."))
        return try {
            user.reload().await()
            val verified = getCurrentUser(context)?.isEmailVerified == true
            if (verified) {
                runCatching { getCurrentUser(context)?.getIdToken(true)?.await() }
            }
            Result.success(verified)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Email verification reload failed: ${e.message}", e)
            Result.failure(IllegalStateException(friendlyEmailAuthError(e)))
        }
    }

    suspend fun sendPasswordResetEmail(context: Context, email: String): Result<Unit> {
        val cleaned = email.trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalStateException("Enter your email address first."))
        }
        val auth = getFirebaseAuth(context)
        return try {
            auth.sendPasswordResetEmail(cleaned).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Password reset failed: ${e.message}", e)
            Result.failure(IllegalStateException(friendlyEmailAuthError(e)))
        }
    }

    suspend fun changePassword(
        context: Context,
        email: String,
        currentPassword: String,
        newPassword: String
    ): Result<Unit> {
        val user = getCurrentUser(context)
            ?: return Result.failure(IllegalStateException("Please log out and log back in before changing your password."))
        return try {
            val credential = EmailAuthProvider.getCredential(email.trim(), currentPassword)
            user.reauthenticate(credential).await()
            user.updatePassword(newPassword).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firebase password update failed: ${e.message}", e)
            Result.failure(IllegalStateException(friendlyEmailAuthError(e)))
        }
    }

    fun signOut(context: Context) {
        runCatching { Firebase.auth.signOut() }
        runCatching {
            val authApp = FirebaseApp.getApps(context.applicationContext)
                .firstOrNull { it.name == EMAIL_AUTH_APP_NAME }
            if (authApp != null) {
                FirebaseAuth.getInstance(authApp).signOut()
            }
        }
    }

    private fun friendlyEmailAuthError(e: Throwable): String {
        val code = (e as? FirebaseAuthException)?.errorCode.orEmpty()
        val msg = e.message.orEmpty()
        val detail = msg.takeIf { it.isNotBlank() }?.let { "\nDetail: $it" }.orEmpty()

        return when {
            msg.contains("app check", ignoreCase = true) || msg.contains("appcheck", ignoreCase = true) ->
                "Firebase Console is blocking Authentication via App Check. Open App Check → APIs → Authentication and set it to Unenforced.$detail"
            code == "ERROR_OPERATION_NOT_ALLOWED" || msg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ->
                "Email/Password sign-in is disabled. Enable Email/Password in Firebase Console → Authentication → Sign-in method (gen-lang-client-0228878730)."
            e is FirebaseAuthUserCollisionException || code == "ERROR_EMAIL_ALREADY_IN_USE" ->
                "An account with this email already exists. Please log in instead."
            e is FirebaseAuthWeakPasswordException || code == "ERROR_WEAK_PASSWORD" ->
                "Password is too weak. Use at least 6 characters."
            code == "ERROR_INVALID_EMAIL" ->
                "Please enter a valid email address."
            e is FirebaseAuthInvalidUserException || code == "ERROR_USER_NOT_FOUND" ->
                "No account found with this email. Please sign up first."
            e is FirebaseAuthInvalidCredentialsException || code == "ERROR_WRONG_PASSWORD" ||
                code == "ERROR_INVALID_CREDENTIAL" ->
                "Incorrect email or password. Please try again."
            code == "ERROR_TOO_MANY_REQUESTS" || msg.contains("TOO_MANY_REQUESTS", ignoreCase = true) ||
                msg.contains("too many attempts", ignoreCase = true) ->
                "Too many attempts right now. Please wait a couple of minutes and try again."
            msg.contains("network", ignoreCase = true) ->
                "No internet connection. Please check your network and try again."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Something went wrong. Please try again."
        }
    }
}
