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
    val phoneNumber: String = "",
    val isPhoneVerified: Boolean = false,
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
 * Device-local email/password account & profile store.
 * Passwords are never stored in plaintext: each account uses a unique 16-byte random salt
 * with PBKDF2WithHmacSHA256 (65,536 iterations) and constant-time digest comparison.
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
        if (loadRecords().any { it.account.email.equals(email, ignoreCase = true) }) {
            return "An account with this email already exists. Please log in instead."
        }
        return null
    }

    fun signUp(
        rawEmail: String,
        password: String,
        confirmPassword: String,
        rawUsername: String = "",
        rawPhoneNumber: String = "",
        isPhoneVerified: Boolean = false,
        firebaseUid: String? = null
    ): AuthResult {
        val validationError = validateSignUpInput(rawEmail, password, confirmPassword, rawUsername)
        if (validationError != null) return AuthResult.Error(validationError)

        val email = rawEmail.trim().lowercase()
        val phoneNumber = rawPhoneNumber.trim()
        val username = rawUsername.trim().ifBlank { email.substringBefore("@").take(40) }
        if (phoneNumber.isEmpty()) {
            return AuthResult.Error("Phone number is required.")
        }

        val records = loadRecords().toMutableList()

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val hash = hashPassword(password, salt)
        val account = LocalAccount(
            id = UUID.randomUUID().toString(),
            email = email,
            username = username,
            phoneNumber = phoneNumber,
            isPhoneVerified = isPhoneVerified && phoneNumber.isNotBlank(),
            firebaseUid = firebaseUid
        )
        records.add(
            StoredRecord(
                account = account,
                saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                hashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP)
            )
        )
        saveRecords(records)
        prefs.edit().putString(KEY_CURRENT_USER_ID, account.id).apply()
        return AuthResult.Success(account)
    }

    /**
     * Signs into an existing account matching a Firebase-verified E.164 phone number,
     * or creates a new local profile tied to that verified phone number.
     */
    fun signInOrCreateWithVerifiedPhone(
        e164Phone: String,
        rawUsername: String = "",
        firebaseUid: String? = null
    ): AuthResult {
        val phone = e164Phone.trim()
        if (phone.isEmpty()) {
            return AuthResult.Error("Verified phone number is missing.")
        }

        val records = loadRecords().toMutableList()
        val existingIndex = records.indexOfFirst { it.account.phoneNumber == phone }
        if (existingIndex >= 0) {
            val updated = records[existingIndex].account.copy(
                isPhoneVerified = true,
                firebaseUid = firebaseUid ?: records[existingIndex].account.firebaseUid
            )
            records[existingIndex] = records[existingIndex].copy(account = updated)
            saveRecords(records)
            prefs.edit().putString(KEY_CURRENT_USER_ID, updated.id).apply()
            return AuthResult.Success(updated)
        }

        val suffix = phone.takeLast(4)
        val username = rawUsername.trim().ifBlank { "Student $suffix" }.take(MAX_USERNAME_LENGTH)
        val randomSalt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        // Non-loginable random digest since phone auth accounts authenticate via SMS OTP
        val randomSecret = ByteArray(32).also { secureRandom.nextBytes(it) }
        val account = LocalAccount(
            id = UUID.randomUUID().toString(),
            email = "",
            username = username,
            phoneNumber = phone,
            isPhoneVerified = true,
            firebaseUid = firebaseUid
        )
        records.add(
            StoredRecord(
                account = account,
                saltBase64 = Base64.encodeToString(randomSalt, Base64.NO_WRAP),
                hashBase64 = Base64.encodeToString(randomSecret, Base64.NO_WRAP)
            )
        )
        saveRecords(records)
        prefs.edit().putString(KEY_CURRENT_USER_ID, account.id).apply()
        return AuthResult.Success(account)
    }

    fun logIn(rawEmail: String, password: String): AuthResult {
        val email = rawEmail.trim().lowercase()
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return AuthResult.Error("Please enter a valid email address.")
        }
        if (password.isEmpty()) {
            return AuthResult.Error("Please enter your password.")
        }

        val record = loadRecords().firstOrNull { it.account.email.equals(email, ignoreCase = true) }
            ?: return AuthResult.Error("Invalid email or password.")

        val salt = runCatching { Base64.decode(record.saltBase64, Base64.NO_WRAP) }.getOrNull()
            ?: return AuthResult.Error("Account record is corrupted.")
        val expectedHash = runCatching { Base64.decode(record.hashBase64, Base64.NO_WRAP) }.getOrNull()
            ?: return AuthResult.Error("Account record is corrupted.")
        val candidateHash = hashPassword(password, salt)

        if (!MessageDigest.isEqual(candidateHash, expectedHash)) {
            return AuthResult.Error("Invalid email or password.")
        }

        prefs.edit().putString(KEY_CURRENT_USER_ID, record.account.id).apply()
        return AuthResult.Success(record.account)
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

    fun changePassword(
        accountId: String,
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String
    ): AuthResult {
        if (currentPassword.isEmpty()) {
            return AuthResult.Error("Please enter your current password.")
        }
        if (newPassword.length < MIN_PASSWORD_LENGTH) {
            return AuthResult.Error("New password must be at least $MIN_PASSWORD_LENGTH characters.")
        }
        if (newPassword != confirmNewPassword) {
            return AuthResult.Error("New passwords do not match.")
        }
        if (newPassword == currentPassword) {
            return AuthResult.Error("New password must be different from your current password.")
        }

        val records = loadRecords().toMutableList()
        val index = records.indexOfFirst { it.account.id == accountId }
        if (index < 0) return AuthResult.Error("Account not found.")

        val record = records[index]
        val salt = runCatching { Base64.decode(record.saltBase64, Base64.NO_WRAP) }.getOrNull()
            ?: return AuthResult.Error("Unable to verify current password.")
        val expectedHash = runCatching { Base64.decode(record.hashBase64, Base64.NO_WRAP) }.getOrNull()
            ?: return AuthResult.Error("Unable to verify current password.")
        if (!MessageDigest.isEqual(hashPassword(currentPassword, salt), expectedHash)) {
            return AuthResult.Error("Current password is incorrect.")
        }

        val newSalt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val newHash = hashPassword(newPassword, newSalt)
        records[index] = record.copy(
            saltBase64 = Base64.encodeToString(newSalt, Base64.NO_WRAP),
            hashBase64 = Base64.encodeToString(newHash, Base64.NO_WRAP)
        )
        saveRecords(records)
        return AuthResult.Success(record.account)
    }

    suspend fun saveAvatarFromUri(accountId: String, uri: Uri): AuthResult = withContext(Dispatchers.IO) {
        val safeId = accountId.replace(Regex("[^a-zA-Z0-9\\-]"), "")
        if (safeId.isEmpty()) return@withContext AuthResult.Error("Invalid account ID.")

        try {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext AuthResult.Error("Could not read that photo.")

            val maxDim = 512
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
                    val phoneNumber = obj.optString("phoneNumber")
                    val salt = obj.optString("salt")
                    val hash = obj.optString("hash")
                    if (id.isBlank() || (email.isBlank() && phoneNumber.isBlank()) || salt.isBlank() || hash.isBlank()) continue
                    add(
                        StoredRecord(
                            account = LocalAccount(
                                id = id,
                                email = email,
                                username = obj.optString("username").ifBlank {
                                    if (email.isNotBlank()) email.substringBefore("@") else "Student ${phoneNumber.takeLast(4)}"
                                },
                                phoneNumber = phoneNumber,
                                isPhoneVerified = obj.optBoolean("isPhoneVerified", false),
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
                    put("phoneNumber", rec.account.phoneNumber)
                    put("isPhoneVerified", rec.account.isPhoneVerified)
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
