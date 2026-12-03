package ru.monica.wear.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.monica.wear.model.WearState
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A corrupt vault is an error, never an empty vault. */
class VaultStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "wear-vault.v1"))
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val keyAlias = "monica-wear-vault-v1"
    @Synchronized fun read(): WearState {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return WearState().also(::write)
        try {
            val bytes = file.openRead().use { require(it.available() <= 16 * 1024 * 1024); it.readBytes() }
            require(bytes.size >= 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            return json.decodeFromString<WearState>(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size))))
        } catch (_: Exception) { throw VaultUnavailableException() }
    }
    @Synchronized fun write(state: WearState) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(true))
        val plain=json.encodeToString(state).toByteArray()
        require(plain.size<=16*1024*1024-28) { "vault_too_large" }
        val bytes = try { cipher.iv + cipher.doFinal(plain) } finally { plain.fill(0) }
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (failure: Exception) { file.failWrite(stream); throw failure }
    }
    private fun secretKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        check(create) { "vault_key_unavailable" }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
}
class VaultUnavailableException : IllegalStateException("vault_unavailable")

