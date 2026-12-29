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
 * Never writes passwords, salts, hashes, or phone numbers to the cloud.
 */
object FirestoreUserSync {
    private const val TAG = "FirestoreUserSync"
    private const val COLLECTION_USERS = "users"

    internal fun getDb(context: Context): FirebaseFirestore? {
        val authApp = EmailAuthHelper.getAuthFirebaseApp(context) ?: return null
        val databaseId = context.getString(R.string.firestore_database_id)
        if (databaseId.isBlank()) return null
        return runCatching {
            FirebaseFirestore.getInstance(authApp, databaseId)
        }.onFailure { e ->
            Log.w(TAG, "Failed to initialize Firestore instance for databaseId=$databaseId", e)
        }.getOrNull()
    }

    suspend fun upsertUserProfile(
        context: Context,
        account: LocalAccount,
        providerHint: String? = null,
        allowClearFields: Boolean = false
    ): Result<String> {
        val user = EmailAuthHelper.getCurrentUser(context)
            ?: return Result.failure(IllegalStateException("No authenticated Firebase user to sync."))
        val uid = user.uid
        if (uid.isBlank()) {
            return Result.failure(IllegalStateException("Firebase Auth UID is blank."))
        }
        val db = getDb(context)
            ?: return Result.failure(IllegalStateException("Firestore database is not configured."))

        val safeDisplayName = account.username.trim().ifBlank { user.displayName.orEmpty() }.ifBlank { "Student" }.take(120)
        val safeEmail = user.email?.trim()?.takeIf { it.isNotBlank() } ?: account.email.trim().take(254)
        val isVerified = user.isEmailVerified
        val safeGoal = account.gradeOrGoal.trim().take(80)
        val safeBio = account.bio.trim().take(200)
        val provider = when (providerHint) {
            "email", "google" -> providerHint
            else -> "email"
        }

        val docRef = db.collection(COLLECTION_USERS).document(uid)
        return try {
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val resolvedName = if (!allowClearFields && safeDisplayName == "Student") {
                    snapshot.getString("displayName")?.takeIf { it.isNotBlank() } ?: safeDisplayName
                } else {
                    safeDisplayName
                }
                val resolvedGoal = if (!allowClearFields && safeGoal.isEmpty()) {
                    snapshot.getString("gradeOrGoal").orEmpty().take(80)
                } else {
                    safeGoal
                }
                val resolvedBio = if (!allowClearFields && safeBio.isEmpty()) {
                    snapshot.getString("bio").orEmpty().take(200)
                } else {
                    safeBio
                }
                val updates = mutableMapOf<String, Any>(
                    "displayName" to resolvedName,
                    "email" to safeEmail,
                    "isEmailVerified" to isVerified,
                    "gradeOrGoal" to resolvedGoal,
                    "bio" to resolvedBio,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
                Log.d(TAG, "Updated Firestore profile for uid=$uid")
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeDisplayName,
                    "email" to safeEmail,
                    "isEmailVerified" to isVerified,
                    "gradeOrGoal" to safeGoal,
                    "bio" to safeBio,
                    "provider" to provider,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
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

    suspend fun pullUserProfile(
        context: Context,
        accountStore: LocalAccountStore,
        localAccount: LocalAccount
    ): LocalAccount? {
        val user = EmailAuthHelper.getCurrentUser(context) ?: return null
        val uid = user.uid.takeIf { it.isNotBlank() } ?: return null
        val db = getDb(context) ?: return null
        return try {
            val snap = db.collection(COLLECTION_USERS).document(uid).get().await()
            if (!snap.exists()) return null
            val displayName = snap.getString("displayName")
            val gradeOrGoal = snap.getString("gradeOrGoal")
            val bio = snap.getString("bio")
            accountStore.applyCloudProfile(
                accountId = localAccount.id,
                displayName = displayName,
                gradeOrGoal = gradeOrGoal,
                bio = bio
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firestore profile pull failed: ${e.message}", e)
            null
        }
    }
}
