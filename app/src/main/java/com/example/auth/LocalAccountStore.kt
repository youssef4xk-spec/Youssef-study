package com.example.auth

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Patterns
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class LocalAccount(
    val id: String,
    val email: String,
    val username: String,
    val isEmailVerified: Boolean = false,
    val gradeOrGoal: String = "",
    val bio: String = "",
    val avatarPath: String? = null,
    val firebaseUid: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

sealed interface AuthResult {
    data class Success(val account: LocalAccount) : AuthResult
    data class Error(val message: String) : AuthResult
}

/**
 * Device-local student profile store paired with Firebase Email/Password auth.
 * Passwords are never stored in plaintext or sent to Firestore.
 */
class LocalAccountStore(private val context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    fun getCurrentAccount(): LocalAccount? {
        val currentId = prefs.getString(KEY_CURRENT_USER_ID, null) ?: return null
        return loadRecords().firstOrNull { it.account.id == currentId }?.account
    }

    fun validateSignUpInput(
        rawEmail: String,
        password: String,
        confirmPassword: String,
        rawUsername: String = ""
    ): String? {
        val email = rawEmail.trim().lowercase()
        val username = rawUsername.trim().ifBlank { email.substringBefore("@").take(40) }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return "Please enter a valid email address."
        }
        if (password.length < MIN_PASSWORD_LENGTH) {
            return "Password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        if (password != confirmPassword) {
            return "Passwords do not match. Please re-enter them."
        }
        if (username.length > MAX_USERNAME_LENGTH) {
            return "Username must be $MAX_USERNAME_LENGTH characters or fewer."
        }
        return null
    }

    fun validateLogInInput(rawEmail: String, password: String): String? {
        val email = rawEmail.trim().lowercase()
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return "Please enter a valid email address."
        }
        if (password.isEmpty()) {
            return "Please enter your password."
        }
        return null
    }

    /**
     * Links or creates a local profile record after Firebase Auth authenticates the user,
     * preserving any local avatar, goal, bio, and study data keyed by account ID.
     */
    fun syncFirebaseAccount(
        firebaseUid: String,
        rawEmail: String,
        rawDisplayName: String,
        isEmailVerified: Boolean
    ): LocalAccount {
        val email = rawEmail.trim().lowercase()
        val records = loadRecords().toMutableList()
        val existingIndex = records.indexOfFirst {
            it.account.firebaseUid == firebaseUid || it.account.email.equals(email, ignoreCase = true)
        }
        if (existingIndex >= 0) {
            val current = records[existingIndex].account
            val updated = current.copy(
                email = email.ifBlank { current.email },
                username = current.username.ifBlank {
                    rawDisplayName.trim().ifBlank { email.substringBefore("@").take(MAX_USERNAME_LENGTH) }
                },
                isEmailVerified = isEmailVerified,
                firebaseUid = firebaseUid
            )
            records[existingIndex] = records[existingIndex].copy(account = updated)
            saveRecords(records)
            prefs.edit().putString(KEY_CURRENT_USER_ID, updated.id).apply()
            return updated
        }

        val username = rawDisplayName.trim().ifBlank { email.substringBefore("@") }.take(MAX_USERNAME_LENGTH)
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val randomVerifier = ByteArray(32).also { secureRandom.nextBytes(it) }
        val account = LocalAccount(
            id = UUID.randomUUID().toString(),
            email = email,
            username = username.ifBlank { "Student" },
            isEmailVerified = isEmailVerified,
            firebaseUid = firebaseUid
        )
        records.add(
            StoredRecord(
                account = account,
                saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                hashBase64 = Base64.encodeToString(randomVerifier, Base64.NO_WRAP)
            )
        )
        saveRecords(records)
        prefs.edit().putString(KEY_CURRENT_USER_ID, account.id).apply()
        return account
    }

    fun signOut() {
        prefs.edit().remove(KEY_CURRENT_USER_ID).apply()
    }

    fun updateProfile(
        accountId: String,
        rawUsername: String,
        rawGradeOrGoal: String,
        rawBio: String
    ): AuthResult {
        val username = rawUsername.trim()
        val gradeOrGoal = rawGradeOrGoal.trim().take(MAX_GOAL_LENGTH)
        val bio = rawBio.trim().take(MAX_BIO_LENGTH)

        if (username.isEmpty()) {
            return AuthResult.Error("Username cannot be empty.")
        }
        if (username.length > MAX_USERNAME_LENGTH) {
            return AuthResult.Error("Username must be $MAX_USERNAME_LENGTH characters or fewer.")
        }

        val records = loadRecords().toMutableList()
        val index = records.indexOfFirst { it.account.id == accountId }
        if (index < 0) return AuthResult.Error("Account not found.")

        val updated = records[index].account.copy(
            username = username,
            gradeOrGoal = gradeOrGoal,
            bio = bio
        )
        records[index] = records[index].copy(account = updated)
        saveRecords(records)
        return AuthResult.Success(updated)
    }

    fun updateLocalPasswordHashIfMatched(accountId: String, newPassword: String) {
        if (newPassword.length < MIN_PASSWORD_LENGTH) return
        val records = loadRecords().toMutableList()
        val index = records.indexOfFirst { it.account.id == accountId }
        if (index < 0) return
        val newSalt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val newHash = hashPassword(newPassword, newSalt)
        records[index] = records[index].copy(
            saltBase64 = Base64.encodeToString(newSalt, Base64.NO_WRAP),
            hashBase64 = Base64.encodeToString(newHash, Base64.NO_WRAP)
        )
        saveRecords(records)
    }

    fun validatePasswordChangeInput(
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String
    ): String? {
        if (currentPassword.isEmpty()) return "Please enter your current password."
        if (newPassword.length < MIN_PASSWORD_LENGTH) {
            return "New password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        if (newPassword != confirmNewPassword) return "New passwords do not match."
        if (newPassword == currentPassword) {
            return "New password must be different from your current password."
        }
        return null
    }

    suspend fun saveAvatarFromUri(accountId: String, uri: Uri): AuthResult = withContext(Dispatchers.IO) {
        val safeId = accountId.replace(Regex("[^a-zA-Z0-9\\-]"), "")
        if (safeId.isEmpty()) return@withContext AuthResult.Error("Invalid account ID.")

        try {
            val maxDim = 512
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext AuthResult.Error("Could not read that photo.")
            }
            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= maxDim ||
                bounds.outHeight / (sampleSize * 2) >= maxDim
            ) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext AuthResult.Error("Could not read that photo.")

            val scaled = if (rawBitmap.width > maxDim || rawBitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / rawBitmap.width, maxDim.toFloat() / rawBitmap.height)
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * ratio).toInt().coerceAtLeast(1),
                    (rawBitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rawBitmap
            }

            val avatarDir = File(context.filesDir, "avatars").apply { mkdirs() }
            val destFile = File(avatarDir, "$safeId.jpg").canonicalFile
            if (!destFile.path.startsWith(avatarDir.canonicalPath + File.separator)) {
                return@withContext AuthResult.Error("Invalid avatar path.")
            }

            FileOutputStream(destFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            if (scaled !== rawBitmap) scaled.recycle()
            rawBitmap.recycle()

            val records = loadRecords().toMutableList()
            val index = records.indexOfFirst { it.account.id == accountId }
            if (index < 0) return@withContext AuthResult.Error("Account not found.")

            val updated = records[index].account.copy(avatarPath = destFile.absolutePath)
            records[index] = records[index].copy(account = updated)
            saveRecords(records)
            AuthResult.Success(updated)
        } catch (e: Exception) {
            AuthResult.Error("Failed to save profile photo: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    fun removeAvatar(accountId: String): AuthResult {
        val records = loadRecords().toMutableList()
        val index = records.indexOfFirst { it.account.id == accountId }
        if (index < 0) return AuthResult.Error("Account not found.")

        val oldPath = records[index].account.avatarPath
        if (!oldPath.isNullOrBlank()) {
            runCatching {
                val avatarDir = File(context.filesDir, "avatars").canonicalPath + File.separator
                val f = File(oldPath).canonicalFile
                if (f.path.startsWith(avatarDir) && f.exists()) f.delete()
            }
        }
        val updated = records[index].account.copy(avatarPath = null)
        records[index] = records[index].copy(account = updated)
        saveRecords(records)
        return AuthResult.Success(updated)
    }

    fun applyCloudProfile(
        accountId: String,
        displayName: String?,
        gradeOrGoal: String?,
        bio: String?
    ): LocalAccount? {
        val records = loadRecords().toMutableList()
        val index = records.indexOfFirst { it.account.id == accountId }
        if (index < 0) return null
        val cur = records[index].account
        val updated = cur.copy(
            username = displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_USERNAME_LENGTH) ?: cur.username,
            gradeOrGoal = gradeOrGoal?.trim()?.take(MAX_GOAL_LENGTH) ?: cur.gradeOrGoal,
            bio = bio?.trim()?.take(MAX_BIO_LENGTH) ?: cur.bio
        )
        if (updated == cur) return cur
        records[index] = records[index].copy(account = updated)
        saveRecords(records)
        return updated
    }

    suspend fun encodeAvatarForCloud(avatarPath: String?): String? = withContext(Dispatchers.IO) {
        if (avatarPath.isNullOrBlank()) return@withContext null
        runCatching {
            val f = File(avatarPath)
            if (!f.exists()) return@withContext null
            val raw = BitmapFactory.decodeFile(f.absolutePath) ?: return@withContext null
            val maxDim = 256
            val scaled = if (raw.width > maxDim || raw.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height)
                Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * ratio).toInt().coerceAtLeast(1),
                    (raw.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                raw
            }
            val out = java.io.ByteArrayOutputStream()
            var quality = 78
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            var b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            while (b64.length > 220_000 && quality > 35) {
                out.reset()
                quality -= 15
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
            if (scaled !== raw) scaled.recycle()
            raw.recycle()
            b64.takeIf { it.isNotEmpty() && it.length <= 245_000 }
        }.getOrNull()
    }

    suspend fun restoreAvatarFromBase64(accountId: String, base64Data: String): LocalAccount? =
        withContext(Dispatchers.IO) {
            val safeId = accountId.replace(Regex("[^a-zA-Z0-9\\-]"), "")
            if (safeId.isEmpty() || base64Data.isBlank()) return@withContext null
            runCatching {
                val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                if (bytes.isEmpty()) return@withContext null
                val avatarDir = File(context.filesDir, "avatars").apply { mkdirs() }
                val destFile = File(avatarDir, "$safeId.jpg").canonicalFile
                if (!destFile.path.startsWith(avatarDir.canonicalPath + File.separator)) {
                    return@withContext null
                }
                FileOutputStream(destFile).use { it.write(bytes) }
                val records = loadRecords().toMutableList()
                val index = records.indexOfFirst { it.account.id == accountId }
                if (index < 0) return@withContext null
                val updated = records[index].account.copy(avatarPath = destFile.absolutePath)
                records[index] = records[index].copy(account = updated)
                saveRecords(records)
                updated
            }.getOrNull()
        }

    fun loadAvatarBitmap(avatarPath: String?): Bitmap? {
        if (avatarPath.isNullOrBlank()) return null
        return runCatching {
            val avatarDir = File(context.filesDir, "avatars").canonicalPath + File.separator
            val file = File(avatarPath).canonicalFile
            if (!file.path.startsWith(avatarDir) || !file.exists()) return@runCatching null
            BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull()
    }

    private fun hashPassword(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, HASH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private data class StoredRecord(
        val account: LocalAccount,
        val saltBase64: String,
        val hashBase64: String
    )

    private fun loadRecords(): List<StoredRecord> {
        val raw = prefs.getString(KEY_ACCOUNTS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val email = obj.optString("email")
                    val salt = obj.optString("salt")
                    val hash = obj.optString("hash")
                    if (id.isBlank() || email.isBlank() || salt.isBlank() || hash.isBlank()) continue
                    add(
                        StoredRecord(
                            account = LocalAccount(
                                id = id,
                                email = email,
                                username = obj.optString("username").ifBlank { email.substringBefore("@") },
                                isEmailVerified = obj.optBoolean("isEmailVerified", false),
                                gradeOrGoal = obj.optString("gradeOrGoal"),
                                bio = obj.optString("bio"),
                                avatarPath = obj.optString("avatarPath").takeIf { it.isNotBlank() },
                                firebaseUid = obj.optString("firebaseUid").takeIf { it.isNotBlank() },
                                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                            ),
                            saltBase64 = salt,
                            hashBase64 = hash
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveRecords(records: List<StoredRecord>) {
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.account.id)
                    put("email", rec.account.email)
                    put("username", rec.account.username)
                    put("isEmailVerified", rec.account.isEmailVerified)
                    put("gradeOrGoal", rec.account.gradeOrGoal)
                    put("bio", rec.account.bio)
                    put("avatarPath", rec.account.avatarPath ?: "")
                    put("firebaseUid", rec.account.firebaseUid ?: "")
                    put("createdAtMillis", rec.account.createdAtMillis)
                    put("salt", rec.saltBase64)
                    put("hash", rec.hashBase64)
                }
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "full_mark_accounts_prefs"
        private const val KEY_ACCOUNTS_JSON = "accounts_json"
        private const val KEY_CURRENT_USER_ID = "current_user_id"
        private const val SALT_BYTES = 16
        private const val HASH_BITS = 256
        private const val PBKDF2_ITERATIONS = 65_536
        const val MIN_PASSWORD_LENGTH = 6
        const val MAX_USERNAME_LENGTH = 40
        const val MAX_GOAL_LENGTH = 80
        const val MAX_BIO_LENGTH = 200
    }
}
