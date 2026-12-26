package com.example.data.local

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Context.openAuthDataStore: DataStore<Preferences> by preferencesDataStore(name = "open_local_auth")

sealed class AuthResult {
    data class Success(val username: String) : AuthResult()
    data class Error(val messageFa: String, val lockoutRemainingSec: Long = 0L) : AuthResult()
}

/**
 * Simple device-local login store requiring zero external Secrets setup.
 * - Never embeds hardcoded usernames or passwords in source code.
 * - Stores only a salted PBKDF2WithHmacSHA256 hash (PBKDF2WithHmacSHA1 fallback on API 24-25).
 * - Uses constant-time comparison and a 30-second cooldown after 5 consecutive failed attempts.
 */
class LocalAuthStore(private val context: Context) {

    private object Keys {
        val USERNAME = stringPreferencesKey("auth_username")
        val PASSWORD_HASH = stringPreferencesKey("auth_password_hash")
        val PASSWORD_SALT = stringPreferencesKey("auth_password_salt")
        val HASH_ALGORITHM = stringPreferencesKey("auth_hash_algorithm")
        val HASH_ITERATIONS = intPreferencesKey("auth_hash_iterations")
        val FAILED_ATTEMPTS = intPreferencesKey("auth_failed_attempts")
        val LOCKOUT_UNTIL_MS = longPreferencesKey("auth_lockout_until_ms")
        val IS_SESSION_ACTIVE = booleanPreferencesKey("auth_session_active")
    }

    companion object {
        private const val MIN_USERNAME_LEN = 3
        private const val MAX_USERNAME_LEN = 32
        private const val MIN_PASSWORD_LEN = 6
        private const val MAX_PASSWORD_LEN = 128

        private const val SALT_BYTES = 16
        private const val KEY_LENGTH_BITS = 256
        private const val ITERATIONS_SHA256 = 120_000
        private const val ITERATIONS_SHA1_FALLBACK = 65_536
        private const val ALGO_SHA256 = "PBKDF2WithHmacSHA256"
        private const val ALGO_SHA1 = "PBKDF2WithHmacSHA1"

        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L
    }

    suspend fun hasCredentials(): Boolean {
        val prefs = context.openAuthDataStore.data.first()
        return !prefs[Keys.USERNAME].isNullOrBlank() &&
            !prefs[Keys.PASSWORD_HASH].isNullOrBlank() &&
            !prefs[Keys.PASSWORD_SALT].isNullOrBlank()
    }

    suspend fun isSessionActive(): Boolean {
        val prefs = context.openAuthDataStore.data.first()
        val hasCreds = !prefs[Keys.USERNAME].isNullOrBlank() &&
            !prefs[Keys.PASSWORD_HASH].isNullOrBlank() &&
            !prefs[Keys.PASSWORD_SALT].isNullOrBlank()
        return hasCreds && (prefs[Keys.IS_SESSION_ACTIVE] == true)
    }

    suspend fun getStoredUsername(): String? {
        return context.openAuthDataStore.data.first()[Keys.USERNAME]
    }

    suspend fun clearSession() {
        context.openAuthDataStore.edit { prefs ->
            prefs[Keys.IS_SESSION_ACTIVE] = false
        }
    }

    suspend fun resetCredentials() {
        context.openAuthDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    suspend fun getLockoutRemainingSec(nowMs: Long = System.currentTimeMillis()): Long {
        val lockoutUntil = context.openAuthDataStore.data.first()[Keys.LOCKOUT_UNTIL_MS] ?: 0L
        if (lockoutUntil <= nowMs) return 0L
        return ((lockoutUntil - nowMs) + 999L) / 1000L
    }

    suspend fun setInitialCredentials(
        rawUsername: String,
        password: String,
        rememberSession: Boolean = true,
    ): AuthResult {
        val username = normalizeUsername(rawUsername)
        val normalizedPassword = normalizePassword(password)
        if (username.length < MIN_USERNAME_LEN || username.length > MAX_USERNAME_LEN) {
            return AuthResult.Error("نام کاربری باید بین $MIN_USERNAME_LEN تا $MAX_USERNAME_LEN کاراکتر باشد.")
        }
        if (username.any { it.isWhitespace() }) {
            return AuthResult.Error("نام کاربری نباید فاصله داشته باشد.")
        }
        if (normalizedPassword.length < MIN_PASSWORD_LEN || normalizedPassword.length > MAX_PASSWORD_LEN) {
            return AuthResult.Error("رمز عبور باید حداقل $MIN_PASSWORD_LEN کاراکتر باشد.")
        }

        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val (algo, iterations, hashBytes) = withContext(Dispatchers.Default) {
            derivePasswordHash(normalizedPassword, salt)
        }
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(hashBytes, Base64.NO_WRAP)

        var alreadySet = false
        context.openAuthDataStore.edit { prefs ->
            if (
                !prefs[Keys.USERNAME].isNullOrBlank() &&
                !prefs[Keys.PASSWORD_HASH].isNullOrBlank() &&
                !prefs[Keys.PASSWORD_SALT].isNullOrBlank()
            ) {
                alreadySet = true
            } else {
                prefs[Keys.USERNAME] = username
                prefs[Keys.PASSWORD_SALT] = saltB64
                prefs[Keys.PASSWORD_HASH] = hashB64
                prefs[Keys.HASH_ALGORITHM] = algo
                prefs[Keys.HASH_ITERATIONS] = iterations
                prefs[Keys.FAILED_ATTEMPTS] = 0
                prefs[Keys.LOCKOUT_UNTIL_MS] = 0L
                prefs[Keys.IS_SESSION_ACTIVE] = rememberSession
            }
        }
        return if (alreadySet) {
            AuthResult.Error("قفل برنامه قبلاً تنظیم شده است. لطفاً وارد شوید.")
        } else {
            AuthResult.Success(username)
        }
    }

    suspend fun verifyCredentials(
        rawUsername: String,
        password: String,
        rememberSession: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): AuthResult {
        val prefs = context.openAuthDataStore.data.first()
        val storedUsername = prefs[Keys.USERNAME]
        val storedSaltB64 = prefs[Keys.PASSWORD_SALT]
        val storedHashB64 = prefs[Keys.PASSWORD_HASH]
        val algorithm = prefs[Keys.HASH_ALGORITHM] ?: ALGO_SHA256
        val iterations = prefs[Keys.HASH_ITERATIONS] ?: ITERATIONS_SHA256
        val failedAttempts = prefs[Keys.FAILED_ATTEMPTS] ?: 0
        val lockoutUntilMs = prefs[Keys.LOCKOUT_UNTIL_MS] ?: 0L

        if (storedUsername.isNullOrBlank() || storedSaltB64.isNullOrBlank() || storedHashB64.isNullOrBlank()) {
            return setInitialCredentials(rawUsername, password, rememberSession)
        }

        if (lockoutUntilMs > nowMs) {
            val remaining = ((lockoutUntilMs - nowMs) + 999L) / 1000L
            return AuthResult.Error(
                messageFa = "تلاش‌های ناموفق زیاد بود. لطفاً $remaining ثانیه صبر کنید.",
                lockoutRemainingSec = remaining,
            )
        }

        val username = normalizeUsername(rawUsername)
        val normalizedPassword = normalizePassword(password)
        if (username.isEmpty() || normalizedPassword.isEmpty()) {
            return AuthResult.Error("نام کاربری و رمز عبور را وارد کنید.")
        }

        val expectedHash = runCatching { Base64.decode(storedHashB64, Base64.NO_WRAP) }.getOrNull()
        val salt = runCatching { Base64.decode(storedSaltB64, Base64.NO_WRAP) }.getOrNull()
        if (expectedHash == null || salt == null) {
            return AuthResult.Error("اطلاعات ورود معتبر نیست.")
        }

        val candidateHash = withContext(Dispatchers.Default) {
            computePbkdf2(normalizedPassword, salt, algorithm, iterations)
        }

        val normalizedStoredUsername = normalizeUsername(storedUsername)
        val userMatches = MessageDigest.isEqual(
            username.toByteArray(Charsets.UTF_8),
            normalizedStoredUsername.toByteArray(Charsets.UTF_8),
        )
        val passMatches = MessageDigest.isEqual(candidateHash, expectedHash)

        return if (userMatches && passMatches) {
            context.openAuthDataStore.edit { editPrefs ->
                editPrefs[Keys.USERNAME] = normalizedStoredUsername
                editPrefs[Keys.FAILED_ATTEMPTS] = 0
                editPrefs[Keys.LOCKOUT_UNTIL_MS] = 0L
                editPrefs[Keys.IS_SESSION_ACTIVE] = rememberSession
            }
            AuthResult.Success(normalizedStoredUsername)
        } else {
            val nextFailures = failedAttempts + 1
            if (nextFailures >= MAX_FAILED_ATTEMPTS) {
                val until = nowMs + LOCKOUT_DURATION_MS
                context.openAuthDataStore.edit { editPrefs ->
                    editPrefs[Keys.FAILED_ATTEMPTS] = 0
                    editPrefs[Keys.LOCKOUT_UNTIL_MS] = until
                }
                val remaining = LOCKOUT_DURATION_MS / 1000L
                AuthResult.Error(
                    messageFa = "تلاش‌های ناموفق زیاد بود. لطفاً $remaining ثانیه صبر کنید.",
                    lockoutRemainingSec = remaining,
                )
            } else {
                context.openAuthDataStore.edit { editPrefs ->
                    editPrefs[Keys.FAILED_ATTEMPTS] = nextFailures
                }
                AuthResult.Error("نام کاربری یا رمز عبور نادرست است.")
            }
        }
    }

    private fun derivePasswordHash(password: String, salt: ByteArray): Triple<String, Int, ByteArray> {
        return try {
            Triple(
                ALGO_SHA256,
                ITERATIONS_SHA256,
                computePbkdf2(password, salt, ALGO_SHA256, ITERATIONS_SHA256),
            )
        } catch (_: NoSuchAlgorithmException) {
            Triple(
                ALGO_SHA1,
                ITERATIONS_SHA1_FALLBACK,
                computePbkdf2(password, salt, ALGO_SHA1, ITERATIONS_SHA1_FALLBACK),
            )
        }
    }

    private fun computePbkdf2(
        password: String,
        salt: ByteArray,
        algorithm: String,
        iterations: Int,
    ): ByteArray {
        val chars = password.toCharArray()
        return try {
            val spec = PBEKeySpec(chars, salt, iterations, KEY_LENGTH_BITS)
            try {
                SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val mapped = when (ch) {
                in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                '\u200B', '\u200E', '\u200F', '\uFEFF' -> continue
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun normalizeUsername(raw: String): String =
        normalizeDigits(raw).trim().lowercase(Locale.ROOT)

    private fun normalizePassword(raw: String): String =
        normalizeDigits(raw)
}
