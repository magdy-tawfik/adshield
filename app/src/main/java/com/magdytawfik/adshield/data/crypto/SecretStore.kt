package com.magdytawfik.adshield.data.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keys for everything this app keeps on disk.
 *
 * One AES-256 key lives in the Android keystore and never leaves it. It wraps the database
 * passphrase and the settings blob, so both are unreadable without the phone's hardware-backed
 * key: a copied file or a backup is useless on another device.
 */
object SecretStore {

    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "adshield_master_v1"
    private const val PASSPHRASE_FILE = "adshield-db.key"
    private const val PASSPHRASE_BYTES = 32
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private val lock = Any()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        return ByteArray(iv.size + body.size).also { out ->
            System.arraycopy(iv, 0, out, 0, iv.size)
            System.arraycopy(body, 0, out, iv.size, body.size)
        }
    }

    fun decrypt(blob: ByteArray): ByteArray {
        if (blob.size <= IV_BYTES) throw CorruptionException("ciphertext too short")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(GCM_TAG_BITS, blob, 0, IV_BYTES)
        )
        return cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
    }

    /**
     * Passphrase for the encrypted stats database. Generated once, then stored only in a wrapped
     * form under `noBackupFilesDir` so it never rides along in a cloud backup.
     */
    fun databasePassphrase(context: Context): ByteArray = synchronized(lock) {
        val file = File(context.noBackupFilesDir, PASSPHRASE_FILE)
        if (file.exists()) {
            runCatching { decrypt(file.readBytes()) }
                .getOrNull()
                ?.takeIf { it.size >= PASSPHRASE_BYTES }
                ?.let { return it }
        }
        val fresh = ByteArray(PASSPHRASE_BYTES).also { SecureRandom().nextBytes(it) }
        runCatching { file.writeBytes(encrypt(fresh)) }
        fresh
    }
}

/** Settings stored as one encrypted blob instead of a readable preferences file. */
class EncryptedPreferencesSerializer : Serializer<Preferences> {

    override val defaultValue: Preferences = emptyPreferences()

    override suspend fun readFrom(input: InputStream): Preferences {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        val plain = try {
            SecretStore.decrypt(bytes)
        } catch (error: Exception) {
            throw CorruptionException("settings could not be decrypted", error)
        }
        return decode(plain)
    }

    override suspend fun writeTo(t: Preferences, output: OutputStream) {
        output.write(SecretStore.encrypt(encode(t)))
    }

    private fun encode(preferences: Preferences): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            val entries = preferences.asMap().entries.toList()
            out.writeInt(entries.size)
            for ((key, value) in entries) {
                out.writeUTF(key.name)
                when (value) {
                    is Boolean -> { out.writeByte(TYPE_BOOLEAN); out.writeBoolean(value) }
                    is Int -> { out.writeByte(TYPE_INT); out.writeInt(value) }
                    is Long -> { out.writeByte(TYPE_LONG); out.writeLong(value) }
                    is Float -> { out.writeByte(TYPE_FLOAT); out.writeFloat(value) }
                    is Double -> { out.writeByte(TYPE_DOUBLE); out.writeDouble(value) }
                    is String -> { out.writeByte(TYPE_STRING); out.writeUTF(value) }
                    is Set<*> -> {
                        out.writeByte(TYPE_STRING_SET)
                        val items = value.filterIsInstance<String>()
                        out.writeInt(items.size)
                        for (item in items) out.writeUTF(item)
                    }
                    else -> { out.writeByte(TYPE_NULL) }
                }
            }
        }
        return buffer.toByteArray()
    }

    private fun decode(bytes: ByteArray): Preferences {
        val result = mutablePreferencesOf()
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val count = input.readInt()
            repeat(count) {
                val name = input.readUTF()
                when (input.readByte().toInt()) {
                    TYPE_BOOLEAN -> result[booleanPreferencesKey(name)] = input.readBoolean()
                    TYPE_INT -> result[intPreferencesKey(name)] = input.readInt()
                    TYPE_LONG -> result[longPreferencesKey(name)] = input.readLong()
                    TYPE_FLOAT -> result[floatPreferencesKey(name)] = input.readFloat()
                    TYPE_DOUBLE -> result[doublePreferencesKey(name)] = input.readDouble()
                    TYPE_STRING -> result[stringPreferencesKey(name)] = input.readUTF()
                    TYPE_STRING_SET -> {
                        val size = input.readInt()
                        val items = LinkedHashSet<String>(size)
                        repeat(size) { items.add(input.readUTF()) }
                        result[stringSetPreferencesKey(name)] = items
                    }
                    else -> Unit
                }
            }
        }
        return result
    }

    private companion object {
        const val TYPE_NULL = 0
        const val TYPE_BOOLEAN = 1
        const val TYPE_INT = 2
        const val TYPE_LONG = 3
        const val TYPE_FLOAT = 4
        const val TYPE_DOUBLE = 5
        const val TYPE_STRING = 6
        const val TYPE_STRING_SET = 7
    }
}
