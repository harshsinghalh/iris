package app.iris.enginebridge

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import app.iris.nativecore.Store
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

private const val PROVIDER = "AndroidKeyStore"
private const val ALIAS = "iris.database.wrapping.v1"
private const val TRANSFORM = "AES/GCM/NoPadding"
private const val KEY_BYTES = 32
private const val IV_BYTES = 12
private const val TAG_BITS = 128
private const val AES_BITS = 256

private fun wrappingKey(mayCreate: Boolean): SecretKey {
    val keys = KeyStore.getInstance(PROVIDER).apply { load(null) }
    val existing = keys.getKey(ALIAS, null) as? SecretKey
    if (existing != null) return existing
    check(mayCreate) { "Device key unavailable" }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
        ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )
        .setKeySize(AES_BITS).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
    generator.init(spec)
    return generator.generateKey()
}

private fun databaseKey(root: File, database: File): ByteArray {
    val file = AtomicFile(File(root, "key.gcm"))
    val cipher = Cipher.getInstance(TRANSFORM)
    if (file.baseFile.exists()) {
        val bytes = file.readFully()
        val iv = bytes.copyOfRange(0, IV_BYTES)
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(false), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
    }
    check(!database.exists()) { "Encrypted database key unavailable" }
    val raw = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
    cipher.init(Cipher.ENCRYPT_MODE, wrappingKey(true))
    val wrapped = cipher.iv + cipher.doFinal(raw)
    val stream = file.startWrite()
    try {
        stream.write(wrapped)
        file.finishWrite(stream)
    } catch (error: java.io.IOException) {
        raw.fill(0)
        file.failWrite(stream)
        throw error
    }
    return raw
}

class PrivateStore(context: Context) {
    private val vault by lazy {
        val root = context.noBackupFilesDir
        val database = File(root, "iris.db")
        val key = databaseKey(root, database)
        try {
            Store.open(database.absolutePath, key)
        } finally {
            key.fill(0)
        }
    }

    suspend fun put(scope: String, name: String, value: String?) = withContext(Dispatchers.IO) {
        vault.put(scope, name, value)
    }

    suspend fun list(scope: String): PersistentMap<String, String> = withContext(Dispatchers.IO) {
        val rows = JSONArray(vault.list(scope))
        buildMap {
            repeat(rows.length()) { index ->
                val row = rows.getJSONArray(index)
                put(row.getString(0), row.getString(1))
            }
        }.toPersistentMap()
    }
}
