package com.jcm.threejd.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/** Salted PBKDF2-HMAC-SHA256. Stored as "iterations:salt:hash" (base64). */
object PasswordHasher {
    private const val ITERATIONS = 210_000

    fun hash(password: CharArray): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return "$ITERATIONS:${b64(salt)}:${b64(derive(password, salt, ITERATIONS))}"
    }

    fun verify(password: CharArray, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 3) return false
        val expected = Base64.decode(parts[2], Base64.NO_WRAP)
        val actual = derive(password, Base64.decode(parts[1], Base64.NO_WRAP), parts[0].toInt())
        return MessageDigest.isEqual(expected, actual)
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}

/**
 * Biometric unlock: a random secret is encrypted with an Android Keystore key that needs a strong
 * biometric for every use and is destroyed when a new fingerprint/face is enrolled.
 * Unlock succeeds only if BiometricPrompt's CryptoObject can decrypt that secret.
 */
object BiometricKey {
    private const val ALIAS = "threejd_unlock"
    private const val TRANSFORM = "AES/GCM/NoPadding"

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun createKey(): SecretKey {
        val builder = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(builder.build()) }.generateKey()
    }

    fun deleteKey() = runCatching { keyStore().deleteEntry(ALIAS) }

    /** Cipher for enrolling; the prompt must authenticate it before encrypt(). */
    fun encryptCipher(): Cipher {
        deleteKey()
        return Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, createKey()) }
    }

    /** Null when the key is gone or was invalidated by a new enrollment (fall back to password). */
    fun decryptCipher(blob: String): Cipher? {
        val iv = Base64.decode(blob.substringBefore(':'), Base64.NO_WRAP)
        val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: return null
        return try {
            Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        } catch (e: KeyPermanentlyInvalidatedException) {
            deleteKey(); null
        }
    }

    /** After a successful enroll prompt: returns "iv:ciphertext:sha256(secret)" to store. */
    fun seal(cipher: Cipher): String {
        val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val ct = cipher.doFinal(secret)
        val digest = MessageDigest.getInstance("SHA-256").digest(secret)
        return listOf(cipher.iv, ct, digest).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
    }

    /** After a successful unlock prompt. */
    fun open(cipher: Cipher, blob: String): Boolean = runCatching {
        val parts = blob.split(":")
        val secret = cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP))
        MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(secret), Base64.decode(parts[2], Base64.NO_WRAP))
    }.getOrDefault(false)
}
