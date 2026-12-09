package com.ryderdavid.hermes.data.backup

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts and decrypts a [ConfigBackup] with a passphrase, byte-compatible
 * with the Flutter client's `ConfigBackupCodec`:
 *
 * - key: PBKDF2-HMAC-SHA256 over the passphrase's UTF-8 bytes (not trimmed),
 *   16-byte random salt, 210 000 iterations by default, 32-byte key;
 * - cipher: AES-256-GCM, 12-byte random nonce, 128-bit tag, no associated data;
 * - envelope: compact JSON
 *   `{"format":"hermes-android-config-encrypted","version":1,
 *     "kdf":{"algorithm":"pbkdf2-hmac-sha256","iterations":N,"salt":b64},
 *     "cipher":{"algorithm":"aes-256-gcm","nonce":b64,"ciphertext":b64,"mac":b64}}`
 *   with standard, padded base64; the GCM tag travels apart from the
 *   ciphertext in `mac` (Java appends it, so it is split off and re-joined);
 * - plaintext: the UTF-8 JSON of [ConfigBackup.toJson].
 *
 * PBKDF2 is computed here over javax.crypto.Mac rather than through a
 * SecretKeyFactory, because Android providers have differed in how they turn
 * a char[] password into bytes; doing it by hand pins UTF-8 everywhere.
 */
object ConfigBackupCodec {
    const val ENVELOPE_FORMAT = "hermes-android-config-encrypted"
    const val ENVELOPE_VERSION = 1
    const val DEFAULT_ITERATIONS = 210_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val SALT_LENGTH = 16
    private const val NONCE_LENGTH = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = TAG_BITS / 8
    private val BYTE_ORDER_MARK = Char(0xFEFF).toString()

    private val random = SecureRandom()

    fun encrypt(backup: ConfigBackup, passphrase: String, iterations: Int = DEFAULT_ITERATIONS): String {
        if (passphrase.isBlank()) throw ConfigBackupException(BackupMessages.EMPTY_PASSPHRASE)
        if (iterations < 1 || iterations > MAX_ITERATIONS) throw ConfigBackupException(BackupMessages.CANNOT_PROTECT)
        val salt = ByteArray(SALT_LENGTH).also(random::nextBytes)
        val nonce = ByteArray(NONCE_LENGTH).also(random::nextBytes)
        return encryptWith(BackupJson.encodeToString(JsonObject.serializer(), backup.toJson()), passphrase, iterations, salt, nonce)
    }

    /** The deterministic core of [encrypt], for test vectors. */
    internal fun encryptWith(plaintextJson: String, passphrase: String, iterations: Int, salt: ByteArray, nonce: ByteArray): String {
        val key = deriveKey(passphrase, salt, iterations)
        val sealed = try {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
                doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
            }
        } catch (_: Exception) {
            throw ConfigBackupException(BackupMessages.CANNOT_PROTECT)
        }
        val ciphertext = sealed.copyOfRange(0, sealed.size - TAG_BYTES)
        val mac = sealed.copyOfRange(sealed.size - TAG_BYTES, sealed.size)
        val b64 = Base64.getEncoder()
        val envelope = buildJsonObject {
            put("format", ENVELOPE_FORMAT)
            put("version", ENVELOPE_VERSION)
            put("kdf", buildJsonObject {
                put("algorithm", "pbkdf2-hmac-sha256")
                put("iterations", iterations)
                put("salt", b64.encodeToString(salt))
            })
            put("cipher", buildJsonObject {
                put("algorithm", "aes-256-gcm")
                put("nonce", b64.encodeToString(nonce))
                put("ciphertext", b64.encodeToString(ciphertext))
                put("mac", b64.encodeToString(mac))
            })
        }
        return BackupJson.encodeToString(JsonObject.serializer(), envelope)
    }

    fun decrypt(armored: String, passphrase: String): ConfigBackup {
        val plaintext = decryptToJson(armored, passphrase)
        val json = try {
            BackupJson.parseToJsonElement(plaintext) as JsonObject
        } catch (_: Exception) {
            throw ConfigBackupException(BackupMessages.DAMAGED)
        }
        return ConfigBackup.fromJson(json)
    }

    /** Opens the envelope and returns the inner JSON text. */
    internal fun decryptToJson(armored: String, passphrase: String): String {
        val envelope = try {
            BackupJson.parseToJsonElement(armored.trim().removePrefix(BYTE_ORDER_MARK)) as JsonObject
        } catch (_: Exception) {
            throw ConfigBackupException(BackupMessages.NOT_A_BACKUP)
        }
        if (envelope["format"].stringOrNull() != ENVELOPE_FORMAT) throw ConfigBackupException(BackupMessages.NOT_A_BACKUP)
        val version = envelope["version"].intOrNull()
        if (version == null || version < 1 || version > ENVELOPE_VERSION) throw ConfigBackupException(BackupMessages.TOO_NEW)

        val iterations: Int
        val salt: ByteArray
        val nonce: ByteArray
        val ciphertext: ByteArray
        val mac: ByteArray
        try {
            val kdf = envelope["kdf"] as JsonObject
            val cipher = envelope["cipher"] as JsonObject
            if (kdf["algorithm"].stringOrNull() != "pbkdf2-hmac-sha256" || cipher["algorithm"].stringOrNull() != "aes-256-gcm") {
                throw ConfigBackupException(BackupMessages.UNSUPPORTED_SCHEME)
            }
            iterations = kdf["iterations"].intOrNull() ?: throw IllegalArgumentException("iterations")
            salt = b64(kdf["salt"])
            nonce = b64(cipher["nonce"])
            ciphertext = b64(cipher["ciphertext"])
            mac = b64(cipher["mac"])
        } catch (e: ConfigBackupException) {
            throw e
        } catch (_: Exception) {
            throw ConfigBackupException(BackupMessages.DAMAGED)
        }
        // An untrusted file must not be able to ask for unbounded key stretching.
        if (iterations < 1 || iterations > MAX_ITERATIONS) throw ConfigBackupException(BackupMessages.DAMAGED)

        val key = deriveKey(passphrase, salt, iterations)
        val plain = try {
            if (nonce.isEmpty() || mac.size != TAG_BYTES) throw AEADBadTagException()
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
                doFinal(ciphertext + mac)
            }
        } catch (_: Exception) {
            // Wrong passphrase and tampering are indistinguishable by design: both fail the tag.
            throw ConfigBackupException(BackupMessages.WRONG_PASSPHRASE)
        }
        return try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(plain)).toString()
        } catch (_: Exception) {
            throw ConfigBackupException(BackupMessages.DAMAGED)
        }
    }

    private fun b64(element: kotlinx.serialization.json.JsonElement?): ByteArray {
        val text = (element as JsonPrimitive).also { require(it.isString) }.content
        return try {
            Base64.getDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            Base64.getUrlDecoder().decode(text)
        }
    }

    /** PBKDF2-HMAC-SHA256 (RFC 8018) with a single 32-byte output block. */
    internal fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val password = passphrase.toByteArray(Charsets.UTF_8)
        // No backup can have an empty passphrase (encrypt refuses blank ones), and
        // SecretKeySpec rejects an empty key, so an empty one is simply wrong.
        if (password.isEmpty()) throw ConfigBackupException(BackupMessages.WRONG_PASSPHRASE)
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        val u = mac.doFinal()
        val out = u.copyOf()
        repeat(iterations - 1) {
            mac.update(u)
            mac.doFinal(u, 0)
            for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
        }
        return out
    }
}
