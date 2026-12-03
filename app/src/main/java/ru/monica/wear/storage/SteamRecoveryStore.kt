package ru.monica.wear.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.monica.wear.steam.service.*
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Separate from the unlocked vault: a late network response can be saved after screen lock. */
class SteamRecoveryStore(context: Context) {
    private val file=AtomicFile(File(context.noBackupFilesDir,"steam-recovery.v1"))
    private val json=Json { ignoreUnknownKeys=true; encodeDefaults=true }
    @Serializable data class Journal(val epoch: String=UUID.randomUUID().toString(),val entries: List<SteamEnrollmentRecovery> = emptyList(),val retiredIds: Set<String> = emptySet())
    companion object {
        // Multiple UI/service instances must serialize read-modify-write against the same file.
        private val gate=Any()
        private const val alias="monica-wear-steam-recovery-v1"
        private const val limit=2*1024*1024
    }

    fun read(): Journal = synchronized(gate) { readLocked() }
    /** Also checks that storage is writable before starting an enrollment. */
    fun begin(allowExisting: Boolean=false): String = synchronized(gate) {
        val current=readLocked()
        check(allowExisting || current.entries.size<20) { "recovery_store_full" }
        writeLocked(current)
        current.epoch
    }
    fun save(epoch: String, record: SteamEnrollmentRecovery) = synchronized(gate) {
        require(record.id.length in 1..128 && record.steamId.matches(Regex("7656119\\d{10}")))
        require(record.guardJson.length<=256*1024 && record.accessToken.length<=64*1024 && record.userName.length<=4096)
        val current=readLocked()
        check(epoch==current.epoch && record.id !in current.retiredIds) { "recovery_epoch_expired" }
        val prior=current.entries.firstOrNull { it.id==record.id }
        require(prior==null || prior.steamId==record.steamId)
        // A late pending checkpoint cannot downgrade an already completed enrollment.
        if(prior?.stage==SteamEnrollmentStage.Ready && record.stage==SteamEnrollmentStage.Pending) return@synchronized
        val records=current.entries.filterNot { it.id==record.id }+record
        // Admission is checked before enrollment. Preserve payloads received by
        // already admitted flows even if concurrent responses cross that count.
        writeLocked(current.copy(entries=records))
    }
    fun remove(epoch: String,id: String) = synchronized(gate) {
        val current=readLocked()
        check(epoch==current.epoch)
        writeLocked(current.copy(entries=current.entries.filterNot { it.id==id },retiredIds=current.retiredIds+id))
    }
    /** Rotate rather than delete: old in-flight responses must not resurrect cleared data. */
    fun clear() = synchronized(gate) { writeLocked(Journal()) }

    private fun readLocked(): Journal {
        if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists()) return Journal()
        try {
            val bytes=file.openRead().use { require(it.available()<=limit); it.readBytes() }
            require(bytes.size in 28..limit)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
            cipher.updateAAD("steam-recovery.v1".toByteArray())
            val plain=cipher.doFinal(bytes.copyOfRange(12,bytes.size))
            try { return json.decodeFromString<Journal>(plain.toString(Charsets.UTF_8)) }
            finally { plain.fill(0) }
        } catch(_: Exception) { throw VaultUnavailableException() }
    }
    private fun writeLocked(value: Journal) {
        val plain=json.encodeToString(value).toByteArray()
        require(plain.size<=limit-28)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key(true))
        cipher.updateAAD("steam-recovery.v1".toByteArray())
        val encrypted=try { cipher.iv+cipher.doFinal(plain) } finally { plain.fill(0) }
        val stream=file.startWrite()
        try { stream.write(encrypted); file.finishWrite(stream) }
        catch(error: Exception) { file.failWrite(stream); throw error }
    }
    private fun key(create: Boolean): SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        check(create) { "recovery_key_unavailable" }
        return KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
}
