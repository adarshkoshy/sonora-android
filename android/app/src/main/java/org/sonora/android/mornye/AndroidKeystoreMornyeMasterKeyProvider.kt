package org.sonora.android.mornye

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores Mornye's random master key encrypted by a non-exportable Android Keystore key.
 *
 * The encrypted blob lives in noBackupFilesDir. The plaintext master key exists only
 * long enough to cross the native bridge and is never written to disk or logged.
 */
class AndroidKeystoreMornyeMasterKeyProvider(
    context: Context,
) : MornyeMasterKeyProvider {
    private val appContext = context.applicationContext

    override suspend fun getOrCreateMasterKey(): String = withContext(Dispatchers.IO) {
        synchronized(LOCK) {
            val file = File(appContext.noBackupFilesDir, KEY_FILE)
            val wrappingKey = getOrCreateWrappingKey()
            val masterKey = if (file.isFile) {
                decryptMasterKey(file.readBytes(), wrappingKey)
            } else {
                createAndPersistMasterKey(file, wrappingKey)
            }
            try {
                Base64.encodeToString(masterKey, Base64.NO_WRAP)
            } finally {
                masterKey.fill(0)
            }
        }
    }

    private fun createAndPersistMasterKey(file: File, wrappingKey: SecretKey): ByteArray {
        val key = ByteArray(MASTER_KEY_BYTES).also(SecureRandom()::nextBytes)
        try {
            val encrypted = encryptMasterKey(key, wrappingKey)
            val parent = checkNotNull(file.parentFile) {
                "Mornye key directory is unavailable"
            }
            check(parent.exists() || parent.mkdirs()) {
                "Cannot create Mornye key directory"
            }
            val temporary = File(parent, "${file.name}.tmp")
            FileOutputStream(temporary).use { output ->
                output.write(encrypted)
                output.fd.sync()
            }
            check(temporary.renameTo(file)) {
                temporary.delete()
                "Cannot persist encrypted Mornye master key"
            }
            return key
        } catch (error: Throwable) {
            key.fill(0)
            throw error
        }
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encryptMasterKey(masterKey: ByteArray, wrappingKey: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(masterKey)
        return ByteBuffer.allocate(HEADER_BYTES + iv.size + encrypted.size)
            .put(MAGIC)
            .put(iv.size.toByte())
            .put(iv)
            .put(encrypted)
            .array()
    }

    private fun decryptMasterKey(blob: ByteArray, wrappingKey: SecretKey): ByteArray {
        require(blob.size > HEADER_BYTES + GCM_IV_BYTES) {
            "Encrypted Mornye master key is truncated"
        }
        val buffer = ByteBuffer.wrap(blob)
        val magic = ByteArray(MAGIC.size).also(buffer::get)
        require(magic.contentEquals(MAGIC)) { "Unknown Mornye master key file format" }
        val ivLength = buffer.get().toInt() and 0xff
        require(ivLength == GCM_IV_BYTES && buffer.remaining() > ivLength) {
            "Invalid Mornye master key IV"
        }
        val iv = ByteArray(ivLength).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext).also { key ->
            require(key.size == MASTER_KEY_BYTES) {
                key.fill(0)
                "Invalid Mornye master key length"
            }
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "sonora.mornye.master-key-wrap.v1"
        const val KEY_FILE = "mornye/master-key.enc"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val MASTER_KEY_BYTES = 32
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val HEADER_BYTES = 5
        val MAGIC = byteArrayOf(0x53, 0x4d, 0x4b, 0x01)
        val LOCK = Any()
    }
}
