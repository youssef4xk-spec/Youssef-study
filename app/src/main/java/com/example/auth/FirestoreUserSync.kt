package com.example.auth

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Automatically saves and updates safe student profile records in Firebase Firestore
 * under /users/{firebaseAuthUid} using the named database (R.string.firestore_database_id).
 * Never writes passwords, salts, or hashes to the cloud.
 */
object FirestoreUserSync {
    private const val TAG = "FirestoreUserSync"
    private const val COLLECTION_USERS = "users"

    private fun getDb(context: Context): FirebaseFirestore? {
        val phoneApp = PhoneVerificationHelper.getPhoneFirebaseApp(context) ?: return null
        val databaseId = context.getString(R.string.firestore_database_id)
        if (databaseId.isBlank()) return null
        return runCatching {
            FirebaseFirestore.getInstance(phoneApp, databaseId)
        }.onFailure { e ->
            Log.w(TAG, "Failed to initialize Firestore instance for databaseId=$databaseId", e)
        }.getOrNull()
    }

    suspend fun upsertUserProfile(
        context: Context,
        account: LocalAccount,
        providerHint: String? = null
    ): Result<String> {
        val user = PhoneVerificationHelper.getCurrentPhoneUser(context)
            ?: return Result.failure(IllegalStateException("No authenticated Firebase user to sync."))
        val uid = user.uid
        if (uid.isBlank()) {
            return Result.failure(IllegalStateException("Firebase Auth UID is blank."))
        }
        val db = getDb(context)
            ?: return Result.failure(IllegalStateException("Firestore database is not configured."))

        val safeDisplayName = account.username.trim().ifBlank { "Student" }.take(120)
        val safeEmail = account.email.trim().take(254)
        val safePhone = account.phoneNumber.trim().ifBlank { user.phoneNumber.orEmpty() }.take(30)
        val safeGoal = account.gradeOrGoal.trim().take(80)
        val safeBio = account.bio.trim().take(200)
        val provider = when (providerHint) {
            "phone", "email_phone", "google" -> providerHint
            else -> if (safeEmail.isNotBlank()) "email_phone" else "phone"
        }

        val docRef = db.collection(COLLECTION_USERS).document(uid)
        return try {
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to safeDisplayName,
                    "phoneNumber" to safePhone,
                    "isPhoneVerified" to account.isPhoneVerified,
                    "gradeOrGoal" to safeGoal,
                    "bio" to safeBio,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeEmail.isNotBlank()) {
                    updates["email"] = safeEmail
                }
                docRef.update(updates).await()
                Log.d(TAG, "Updated Firestore profile for uid=$uid")
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeDisplayName,
                    "phoneNumber" to safePhone,
                    "isPhoneVerified" to account.isPhoneVerified,
                    "gradeOrGoal" to safeGoal,
                    "bio" to safeBio,
                    "provider" to provider,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeEmail.isNotBlank()) {
                    payload["email"] = safeEmail
                }
                docRef.set(payload).await()
                Log.d(TAG, "Created Firestore profile for uid=$uid (provider=$provider)")
            }
            Result.success(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firestore user sync failed for path=$COLLECTION_USERS/$uid: ${e.message}", e)
            Result.failure(e)
        }
    }
}
