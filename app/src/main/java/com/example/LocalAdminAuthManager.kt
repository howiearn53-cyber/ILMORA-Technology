package com.example

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.VisibleForTesting
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal interface LocalAdminKeyProtector {
  val modeLabel: String

  fun encrypt(plaintext: ByteArray): Pair<ByteArray, ByteArray>

  fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray
}

internal object AndroidKeystoreProtector : LocalAdminKeyProtector {
  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val KEY_ALIAS = "ilmora_local_admin_auth_aes_key_v1"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val GCM_TAG_BITS = 128

  override val modeLabel: String = "android_keystore_aes_256_gcm"

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec =
      KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }

  override fun encrypt(plaintext: ByteArray): Pair<ByteArray, ByteArray> {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val encrypted = cipher.doFinal(plaintext)
    return cipher.iv to encrypted
  }

  override fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val key =
      keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        ?: throw IllegalStateException("Android Keystore Admin credential key is unavailable.")
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
    return cipher.doFinal(ciphertext)
  }
}

object LocalAdminAuthManager {
  const val FIXED_ADMIN_USERNAME = "admin"
  private const val PREFS_NAME = "ilmora_local_admin_auth_v1"
  private const val KEY_CIPHERTEXT_B64 = "enc_payload_b64"
  private const val KEY_IV_B64 = "enc_iv_b64"
  private const val KEY_STORAGE_VERSION = "storage_version"
  private const val STORAGE_VERSION = 1

  private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
  private const val PBKDF2_ITERATIONS = 120_000
  private const val SALT_BYTES = 16
  private const val HASH_BITS = 256
  private const val GENERATED_PASSWORD_LENGTH = 16
  private const val MIN_PASSWORD_LENGTH = 8
  private const val SESSION_TTL_MS = 8L * 60L * 60L * 1000L
  private const val MAX_FAILED_ATTEMPTS = 5
  private const val LOCKOUT_DURATION_MS = 60_000L

  private const val UPPER_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ"
  private const val LOWER_CHARS = "abcdefghijkmnopqrstuvwxyz"
  private const val DIGIT_CHARS = "23456789"
  private const val SPECIAL_CHARS = "!@#\$%^&*()-_=+[]{}?"
  private const val ALL_PASSWORD_CHARS = UPPER_CHARS + LOWER_CHARS + DIGIT_CHARS + SPECIAL_CHARS

  private val secureRandom = SecureRandom()
  private val lock = Any()

  // Process-memory-only pending initial password (never written to disk or logs)
  @Volatile private var pendingGeneratedPassword: String? = null

  // Process-memory-only active Admin sessions & failed attempt throttling
  private data class SessionRecord(
    val token: String,
    val expiresAtMs: Long,
    val tokenVersion: Int,
  )

  private val activeSessions = ConcurrentHashMap<String, SessionRecord>()
  @Volatile private var failedAttemptsCount: Int = 0
  @Volatile private var lockoutUntilMs: Long = 0L

  @VisibleForTesting
  internal fun createTestKeyProtector(): LocalAdminKeyProtector {
    val rawKey = ByteArray(32).also { secureRandom.nextBytes(it) }
    val secretKey = SecretKeySpec(rawKey, "AES")
    return object : LocalAdminKeyProtector {
      override val modeLabel: String = "test_aes_256_gcm"

      override fun encrypt(plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return iv to cipher.doFinal(plaintext)
      }

      override fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
      }
    }
  }

  @VisibleForTesting
  internal fun resetVolatileStateForTests() {
    synchronized(lock) {
      pendingGeneratedPassword = null
      activeSessions.clear()
      failedAttemptsCount = 0
      lockoutUntilMs = 0L
    }
  }

  /**
   * Generates a cryptographically secure random password containing uppercase letters,
   * lowercase letters, numbers, and special characters using [SecureRandom].
   */
  fun generateStrongPassword(length: Int = GENERATED_PASSWORD_LENGTH): String {
    val targetLen = length.coerceAtLeast(12)
    val chars = CharArray(targetLen)
    // Guarantee at least 2 of each required character class
    chars[0] = UPPER_CHARS[secureRandom.nextInt(UPPER_CHARS.length)]
    chars[1] = UPPER_CHARS[secureRandom.nextInt(UPPER_CHARS.length)]
    chars[2] = LOWER_CHARS[secureRandom.nextInt(LOWER_CHARS.length)]
    chars[3] = LOWER_CHARS[secureRandom.nextInt(LOWER_CHARS.length)]
    chars[4] = DIGIT_CHARS[secureRandom.nextInt(DIGIT_CHARS.length)]
    chars[5] = DIGIT_CHARS[secureRandom.nextInt(DIGIT_CHARS.length)]
    chars[6] = SPECIAL_CHARS[secureRandom.nextInt(SPECIAL_CHARS.length)]
    chars[7] = SPECIAL_CHARS[secureRandom.nextInt(SPECIAL_CHARS.length)]
    for (i in 8 until targetLen) {
      chars[i] = ALL_PASSWORD_CHARS[secureRandom.nextInt(ALL_PASSWORD_CHARS.length)]
    }
    // Fisher-Yates shuffle with SecureRandom
    for (i in targetLen - 1 downTo 1) {
      val j = secureRandom.nextInt(i + 1)
      val tmp = chars[i]
      chars[i] = chars[j]
      chars[j] = tmp
    }
    return String(chars)
  }

  fun validatePasswordComplexity(password: String): String? {
    if (password.isEmpty() || password.trim().isEmpty()) {
      return "Admin password cannot be blank."
    }
    if (password.any { it.isWhitespace() }) {
      return "Admin password cannot contain spaces or whitespace."
    }
    if (password.length < MIN_PASSWORD_LENGTH) {
      return "Admin password must be at least $MIN_PASSWORD_LENGTH characters long."
    }
    if (!password.any { it in 'A'..'Z' }) {
      return "Admin password must include at least one uppercase letter."
    }
    if (!password.any { it in 'a'..'z' }) {
      return "Admin password must include at least one lowercase letter."
    }
    if (!password.any { it in '0'..'9' }) {
      return "Admin password must include at least one number."
    }
    if (!password.any { !it.isLetterOrDigit() }) {
      return "Admin password must include at least one special character."
    }
    return null
  }

  fun checkStatus(context: Context): String = checkStatusInternal(context, AndroidKeystoreProtector)

  internal fun checkStatusInternal(
    context: Context,
    protector: LocalAdminKeyProtector,
  ): String =
    synchronized(lock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val hasStored =
        !prefs.getString(KEY_CIPHERTEXT_B64, null).isNullOrBlank() &&
          !prefs.getString(KEY_IV_B64, null).isNullOrBlank()

      if (hasStored) {
        val loaded = runCatching { readCredentialRecord(context, protector) }
        if (loaded.isFailure) {
          return@synchronized JSONObject()
            .put("ok", false)
            .put("configured", true)
            .put("initialized", true)
            .put("setupRequired", false)
            .put("deviceLocal", true)
            .put("username", FIXED_ADMIN_USERNAME)
            .put("storageMode", protector.modeLabel)
            .put(
              "message",
              loaded.exceptionOrNull()?.localizedMessage
                ?: "Unable to unlock local Android Keystore Admin record.",
            )
            .toString()
        }
        pendingGeneratedPassword = null
        return@synchronized JSONObject()
          .put("ok", true)
          .put("configured", true)
          .put("initialized", true)
          .put("setupRequired", false)
          .put("deviceLocal", true)
          .put("username", FIXED_ADMIN_USERNAME)
          .put("storageMode", protector.modeLabel)
          .put("createdAtMs", loaded.getOrThrow().optLong("createdAtMs", 0L))
          .put("updatedAtMs", loaded.getOrThrow().optLong("updatedAtMs", 0L))
          .toString()
      }

      val generated = pendingGeneratedPassword ?: generateStrongPassword().also { pendingGeneratedPassword = it }
      JSONObject()
        .put("ok", true)
        .put("configured", true)
        .put("initialized", false)
        .put("setupRequired", true)
        .put("deviceLocal", true)
        .put("username", FIXED_ADMIN_USERNAME)
        .put("storageMode", protector.modeLabel)
        .put("generatedPassword", generated)
        .toString()
    }

  fun confirmInitialSetup(context: Context, confirmedSaved: Boolean): String =
    confirmInitialSetupInternal(context, confirmedSaved, AndroidKeystoreProtector)

  internal fun confirmInitialSetupInternal(
    context: Context,
    confirmedSaved: Boolean,
    protector: LocalAdminKeyProtector,
    nowMs: Long = System.currentTimeMillis(),
  ): String =
    synchronized(lock) {
      if (!confirmedSaved) {
        return@synchronized errorJson(
          "Please confirm that you have copied and saved the generated Admin password before continuing."
        )
      }
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      if (!prefs.getString(KEY_CIPHERTEXT_B64, null).isNullOrBlank()) {
        pendingGeneratedPassword = null
        return@synchronized errorJson(
          "Local Admin credentials are already initialized on this device. Sign in with your Admin password."
        )
      }
      val rawGenerated =
        pendingGeneratedPassword
          ?: return@synchronized errorJson(
            "Initial generated password session expired. Reopen Staff Sign In to generate a new password."
          )

      val validationErr = validatePasswordComplexity(rawGenerated)
      if (validationErr != null) {
        return@synchronized errorJson(validationErr)
      }

      return@synchronized runCatching {
          val record = buildCredentialRecord(rawGenerated, tokenVersion = 1, createdAtMs = nowMs, updatedAtMs = nowMs)
          writeCredentialRecord(context, record, protector)
          pendingGeneratedPassword = null
          failedAttemptsCount = 0
          lockoutUntilMs = 0L
          val session = issueSession(tokenVersion = 1, nowMs = nowMs)
          JSONObject()
            .put("ok", true)
            .put("initialized", true)
            .put("setupRequired", false)
            .put("deviceLocal", true)
            .put("username", FIXED_ADMIN_USERNAME)
            .put("fullName", "ILMORA Admin")
            .put("token", session.token)
            .put("expiresAtMs", session.expiresAtMs)
            .put("storageMode", protector.modeLabel)
            .put("message", "Local Admin credential secured in Android Keystore.")
            .toString()
        }
        .getOrElse { err ->
          errorJson(err.localizedMessage ?: "Failed to save local Admin credential securely.")
        }
    }

  fun authenticate(context: Context, username: String, password: String): String =
    authenticateInternal(context, username, password, AndroidKeystoreProtector)

  internal fun authenticateInternal(
    context: Context,
    username: String,
    password: String,
    protector: LocalAdminKeyProtector,
    nowMs: Long = System.currentTimeMillis(),
  ): String =
    synchronized(lock) {
      val cleanUser = username.trim().lowercase()
      if (cleanUser != FIXED_ADMIN_USERNAME) {
        return@synchronized errorJson("Admin login requires the fixed username 'admin'.")
      }

      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      if (prefs.getString(KEY_CIPHERTEXT_B64, null).isNullOrBlank()) {
        return@synchronized JSONObject()
          .put("ok", false)
          .put("setupRequired", true)
          .put("deviceLocal", true)
          .put("message", "Initial Admin setup is required on this device.")
          .toString()
      }

      if (lockoutUntilMs > nowMs) {
        val waitSec = ((lockoutUntilMs - nowMs + 999L) / 1000L).coerceAtLeast(1L)
        return@synchronized errorJson(
          "Too many failed Admin sign-in attempts. Wait ${waitSec}s before trying again."
        )
      }

      if (password.isEmpty()) {
        return@synchronized errorJson("Enter the Admin password.")
      }

      return@synchronized runCatching {
          val record = readCredentialRecord(context, protector)
          val matches = verifyPasswordAgainstRecord(password, record)
          if (!matches) {
            failedAttemptsCount++
            if (failedAttemptsCount >= MAX_FAILED_ATTEMPTS) {
              lockoutUntilMs = nowMs + LOCKOUT_DURATION_MS
              failedAttemptsCount = 0
              return@synchronized errorJson(
                "Too many failed Admin sign-in attempts. Locked for ${LOCKOUT_DURATION_MS / 1000L}s."
              )
            }
            return@synchronized errorJson("Invalid Admin password.")
          }

          failedAttemptsCount = 0
          lockoutUntilMs = 0L
          val tokenVersion = record.optInt("tokenVersion", 1).coerceAtLeast(1)
          val session = issueSession(tokenVersion = tokenVersion, nowMs = nowMs)
          JSONObject()
            .put("ok", true)
            .put("initialized", true)
            .put("setupRequired", false)
            .put("deviceLocal", true)
            .put("username", FIXED_ADMIN_USERNAME)
            .put("fullName", "ILMORA Admin")
            .put("token", session.token)
            .put("expiresAtMs", session.expiresAtMs)
            .put("storageMode", protector.modeLabel)
            .toString()
        }
        .getOrElse { err ->
          errorJson(err.localizedMessage ?: "Unable to verify local Admin credentials.")
        }
    }

  fun changePassword(
    context: Context,
    sessionToken: String,
    currentPassword: String,
    newPassword: String,
    confirmPassword: String,
  ): String =
    changePasswordInternal(
      context = context,
      sessionToken = sessionToken,
      currentPassword = currentPassword,
      newPassword = newPassword,
      confirmPassword = confirmPassword,
      protector = AndroidKeystoreProtector,
    )

  internal fun changePasswordInternal(
    context: Context,
    sessionToken: String,
    currentPassword: String,
    newPassword: String,
    confirmPassword: String,
    protector: LocalAdminKeyProtector,
    nowMs: Long = System.currentTimeMillis(),
  ): String =
    synchronized(lock) {
      val currentSession = validateSessionLocked(sessionToken, nowMs)
      if (currentSession == null) {
        return@synchronized errorJson("Active Admin session expired. Sign in again to change password.")
      }
      if (currentPassword.isEmpty()) {
        return@synchronized errorJson("Current password is required.")
      }
      val complexityError = validatePasswordComplexity(newPassword)
      if (complexityError != null) {
        return@synchronized errorJson(complexityError)
      }
      if (newPassword != confirmPassword) {
        return@synchronized errorJson("New password and confirmation do not match.")
      }
      if (newPassword == currentPassword) {
        return@synchronized errorJson("New password must differ from your current password.")
      }

      return@synchronized runCatching {
          val existing = readCredentialRecord(context, protector)
          val existingVersion = existing.optInt("tokenVersion", 1).coerceAtLeast(1)
          if (currentSession.tokenVersion != existingVersion) {
            activeSessions.remove(sessionToken)
            return@synchronized errorJson("Admin session has been invalidated. Sign in again.")
          }
          if (!verifyPasswordAgainstRecord(currentPassword, existing)) {
            return@synchronized errorJson("Current password is incorrect.")
          }

          val nextVersion = existingVersion + 1
          val createdAt = existing.optLong("createdAtMs", nowMs)
          val updatedRecord =
            buildCredentialRecord(
              rawPassword = newPassword,
              tokenVersion = nextVersion,
              createdAtMs = createdAt,
              updatedAtMs = nowMs,
            )
          writeCredentialRecord(context, updatedRecord, protector)

          // Immediately invalidate all older sessions and issue a fresh token bound to nextVersion
          activeSessions.clear()
          val rotatedSession = issueSession(tokenVersion = nextVersion, nowMs = nowMs)
          JSONObject()
            .put("ok", true)
            .put("deviceLocal", true)
            .put("username", FIXED_ADMIN_USERNAME)
            .put("token", rotatedSession.token)
            .put("expiresAtMs", rotatedSession.expiresAtMs)
            .put(
              "message",
              "Admin password updated in Android Keystore. Older password and sessions are now invalid.",
            )
            .toString()
        }
        .getOrElse { err ->
          errorJson(err.localizedMessage ?: "Failed to update local Admin password.")
        }
    }

  fun logout(sessionToken: String) {
    synchronized(lock) {
      if (sessionToken.isNotBlank()) {
        activeSessions.remove(sessionToken)
      }
    }
  }

  fun isSessionValid(sessionToken: String, nowMs: Long = System.currentTimeMillis()): Boolean =
    synchronized(lock) { validateSessionLocked(sessionToken, nowMs) != null }

  private fun validateSessionLocked(sessionToken: String, nowMs: Long): SessionRecord? {
    if (sessionToken.isBlank()) return null
    val record = activeSessions[sessionToken] ?: return null
    if (nowMs >= record.expiresAtMs) {
      activeSessions.remove(sessionToken)
      return null
    }
    return record
  }

  private fun issueSession(tokenVersion: Int, nowMs: Long): SessionRecord {
    val bytes = ByteArray(32).also { secureRandom.nextBytes(it) }
    val token = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
    val record = SessionRecord(token = token, expiresAtMs = nowMs + SESSION_TTL_MS, tokenVersion = tokenVersion)
    activeSessions[token] = record
    return record
  }

  private fun buildCredentialRecord(
    rawPassword: String,
    tokenVersion: Int,
    createdAtMs: Long,
    updatedAtMs: Long,
  ): JSONObject {
    val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
    val hash = derivePbkdf2Hash(rawPassword.toCharArray(), salt, PBKDF2_ITERATIONS)
    return JSONObject()
      .put("username", FIXED_ADMIN_USERNAME)
      .put("kdf", PBKDF2_ALGORITHM)
      .put("iterations", PBKDF2_ITERATIONS)
      .put("saltB64", Base64.encodeToString(salt, Base64.NO_WRAP))
      .put("hashB64", Base64.encodeToString(hash, Base64.NO_WRAP))
      .put("tokenVersion", tokenVersion)
      .put("createdAtMs", createdAtMs)
      .put("updatedAtMs", updatedAtMs)
  }

  private fun verifyPasswordAgainstRecord(rawPassword: String, record: JSONObject): Boolean {
    val storedUser = record.optString("username", "")
    if (storedUser != FIXED_ADMIN_USERNAME) return false
    val iterations = record.optInt("iterations", PBKDF2_ITERATIONS).coerceAtLeast(10_000)
    val saltB64 = record.optString("saltB64", "")
    val hashB64 = record.optString("hashB64", "")
    if (saltB64.isBlank() || hashB64.isBlank()) return false

    val salt = Base64.decode(saltB64, Base64.NO_WRAP)
    val expectedHash = Base64.decode(hashB64, Base64.NO_WRAP)
    val actualHash = derivePbkdf2Hash(rawPassword.toCharArray(), salt, iterations)
    return try {
      MessageDigest.isEqual(expectedHash, actualHash)
    } finally {
      actualHash.fill(0)
    }
  }

  private fun derivePbkdf2Hash(
    passwordChars: CharArray,
    salt: ByteArray,
    iterations: Int,
  ): ByteArray {
    val spec = PBEKeySpec(passwordChars, salt, iterations, HASH_BITS)
    return try {
      val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
      factory.generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
      passwordChars.fill('\u0000')
    }
  }

  private fun writeCredentialRecord(
    context: Context,
    record: JSONObject,
    protector: LocalAdminKeyProtector,
  ) {
    val plaintext = record.toString().toByteArray(StandardCharsets.UTF_8)
    val (iv, ciphertext) =
      try {
        protector.encrypt(plaintext)
      } finally {
        plaintext.fill(0)
      }
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val saved =
      prefs
        .edit()
        .putInt(KEY_STORAGE_VERSION, STORAGE_VERSION)
        .putString(KEY_IV_B64, Base64.encodeToString(iv, Base64.NO_WRAP))
        .putString(KEY_CIPHERTEXT_B64, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        .commit()
    if (!saved) {
      throw IllegalStateException("Failed to persist encrypted Admin credential.")
    }
  }

  private fun readCredentialRecord(
    context: Context,
    protector: LocalAdminKeyProtector,
  ): JSONObject {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val ivB64 = prefs.getString(KEY_IV_B64, null)
    val cipherB64 = prefs.getString(KEY_CIPHERTEXT_B64, null)
    if (ivB64.isNullOrBlank() || cipherB64.isNullOrBlank()) {
      throw IllegalStateException("Local Admin credential record not found.")
    }
    val iv = Base64.decode(ivB64, Base64.NO_WRAP)
    val ciphertext = Base64.decode(cipherB64, Base64.NO_WRAP)
    val decrypted = protector.decrypt(iv, ciphertext)
    return try {
      JSONObject(String(decrypted, StandardCharsets.UTF_8))
    } finally {
      decrypted.fill(0)
    }
  }

  private fun errorJson(message: String): String =
    JSONObject().put("ok", false).put("deviceLocal", true).put("message", message).toString()
}
