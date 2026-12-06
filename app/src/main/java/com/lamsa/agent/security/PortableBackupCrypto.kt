package com.lamsa.agent.security

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class PortableBackupCryptoException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Serializable
data class PortableBackupEnvelope(
    val format: String = FORMAT_V1,
    val kdf: String = KDF_ALGO,
    val iterations: Int = DEFAULT_ITERATIONS,
    val cipher: String = CIPHER_ALGO,
    val saltB64: String,
    val ivB64: String,
    val ciphertextB64: String,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    companion object {
        const val FORMAT_V1 = "lamsa-portable-backup-v1"
        const val KDF_ALGO = "PBKDF2WithHmacSHA256"
        const val CIPHER_ALGO = "AES/GCM/NoPadding"
        const val DEFAULT_ITERATIONS = 210_000
    }
}

@Serializable
data class PortableApiKeyVault(
    val version: Int = 1,
    val savedAtMs: Long = System.currentTimeMillis(),
    val providerKeys: Map<String, String> = emptyMap(),
    val customEndpoints: Map<String, String> = emptyMap(),
)

/**
 * Portable AES-256-GCM + PBKDF2WithHmacSHA256 encryption for backups and the cross-device API key vault.
 *
 * Keys are derived strictly from the user's PIN / Passphrase and never bound to a single device's
 * hardware Android Keystore so users can restore cleanly after uninstalling or switching phones.
 * Secrets and passphrases are never logged and key material is cleared after use.
 */
object PortableBackupCrypto {
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val MIN_PASSPHRASE_LENGTH = 4
    private const val MIN_ITERATIONS = 10_000
    private val AAD_BYTES = "lamsa-portable-backup-v1".toByteArray(StandardCharsets.UTF_8)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val rng = SecureRandom()

    fun encrypt(
        plaintext: ByteArray,
        passphrase: CharArray,
        iterations: Int = PortableBackupEnvelope.DEFAULT_ITERATIONS,
    ): String {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            throw PortableBackupCryptoException("Passphrase or PIN must be at least $MIN_PASSPHRASE_LENGTH characters.")
        }
        if (iterations < MIN_ITERATIONS) {
            throw PortableBackupCryptoException("PBKDF2 iterations must be at least $MIN_ITERATIONS.")
        }
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val derivedKey = deriveKey(passphrase, salt, iterations)
        return try {
            val cipher = Cipher.getInstance(PortableBackupEnvelope.CIPHER_ALGO)
            val keySpec = SecretKeySpec(derivedKey, "AES")
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD_BYTES)
            val ciphertext = cipher.doFinal(plaintext)
            val envelope = PortableBackupEnvelope(
                iterations = iterations,
                saltB64 = Base64.getEncoder().encodeToString(salt),
                ivB64 = Base64.getEncoder().encodeToString(iv),
                ciphertextB64 = Base64.getEncoder().encodeToString(ciphertext),
            )
            json.encodeToString(envelope)
        } catch (e: GeneralSecurityException) {
            throw PortableBackupCryptoException("Encryption failed.", e)
        } finally {
            derivedKey.fill(0)
        }
    }

    fun encryptText(
        plaintext: String,
        passphrase: String,
        iterations: Int = PortableBackupEnvelope.DEFAULT_ITERATIONS,
    ): String {
        val chars = passphrase.toCharArray()
        return try {
            encrypt(plaintext.toByteArray(StandardCharsets.UTF_8), chars, iterations)
        } finally {
            chars.fill('\u0000')
        }
    }

    fun decrypt(envelopeJson: String, passphrase: CharArray): ByteArray {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            throw PortableBackupCryptoException("Invalid passphrase or PIN.")
        }
        val envelope = try {
            json.decodeFromString<PortableBackupEnvelope>(envelopeJson)
        } catch (e: Exception) {
            throw PortableBackupCryptoException("Backup payload is not a valid encrypted envelope.", e)
        }
        if (envelope.format != PortableBackupEnvelope.FORMAT_V1 ||
            envelope.kdf != PortableBackupEnvelope.KDF_ALGO ||
            envelope.cipher != PortableBackupEnvelope.CIPHER_ALGO
        ) {
            throw PortableBackupCryptoException("Unsupported backup encryption format: ${envelope.format}")
        }
        if (envelope.iterations < MIN_ITERATIONS) {
            throw PortableBackupCryptoException("Refusing weak PBKDF2 iteration count.")
        }
        val salt = decodeBase64(envelope.saltB64, "salt")
        val iv = decodeBase64(envelope.ivB64, "iv")
        val ciphertext = decodeBase64(envelope.ciphertextB64, "ciphertext")
        if (salt.size != SALT_BYTES || iv.size != IV_BYTES || ciphertext.size < GCM_TAG_BITS / 8) {
            throw PortableBackupCryptoException("Malformed cryptographic parameters in backup envelope.")
        }
        val derivedKey = deriveKey(passphrase, salt, envelope.iterations)
        return try {
            val cipher = Cipher.getInstance(PortableBackupEnvelope.CIPHER_ALGO)
            val keySpec = SecretKeySpec(derivedKey, "AES")
            cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD_BYTES)
            cipher.doFinal(ciphertext)
        } catch (e: GeneralSecurityException) {
            throw PortableBackupCryptoException("Decryption failed: wrong PIN/passphrase or tampered backup.", e)
        } finally {
            derivedKey.fill(0)
        }
    }

    fun decryptText(envelopeJson: String, passphrase: String): String {
        val chars = passphrase.toCharArray()
        return try {
            String(decrypt(envelopeJson, chars), StandardCharsets.UTF_8)
        } finally {
            chars.fill('\u0000')
        }
    }

    fun encryptApiKeyVault(
        vault: PortableApiKeyVault,
        passphrase: String,
        iterations: Int = PortableBackupEnvelope.DEFAULT_ITERATIONS,
    ): String {
        val payload = json.encodeToString(vault)
        return encryptText(payload, passphrase, iterations)
    }

    fun decryptApiKeyVault(envelopeJson: String, passphrase: String): PortableApiKeyVault {
        val raw = decryptText(envelopeJson, passphrase)
        return try {
            json.decodeFromString<PortableApiKeyVault>(raw)
        } catch (e: Exception) {
            throw PortableBackupCryptoException("Decrypted API key vault JSON is malformed.", e)
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(PortableBackupEnvelope.KDF_ALGO).generateSecret(spec).encoded
        } catch (e: GeneralSecurityException) {
            throw PortableBackupCryptoException("Key derivation failed.", e)
        } finally {
            spec.clearPassword()
        }
    }

    private fun decodeBase64(raw: String, field: String): ByteArray = try {
        Base64.getDecoder().decode(raw)
    } catch (e: IllegalArgumentException) {
        throw PortableBackupCryptoException("Invalid base64 in $field.", e)
    }
}
