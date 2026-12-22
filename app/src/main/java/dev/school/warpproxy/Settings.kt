package dev.school.warpproxy

import android.content.Context
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.MasterKey
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

sealed interface Status {
    data object Stopped : Status
    data object Starting : Status
    data object Running : Status
    data class Error(val message: String) : Status
}

object ProxyState {
    val status = MutableStateFlow<Status>(Status.Stopped)
    val log = MutableStateFlow<List<String>>(emptyList())

    fun addLog(line: String) {
        log.value = (log.value + line).takeLast(60)
    }
}

class SecureStore(private val ctx: Context) {
    private val masterKey = MasterKey.Builder(ctx)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val vault = File(ctx.filesDir, "awg.conf.enc")

    fun hasConfig() = vault.exists()

    fun saveConfig(config: ByteArray) {
        vault.delete()
        EncryptedFile.Builder(
            ctx,
            vault,
            masterKey,
            EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB,
        ).build().openFileOutput().use { it.write(config) }
    }

    fun loadConfig(): ByteArray? {
        if (!vault.exists()) return null
        return EncryptedFile.Builder(
            ctx,
            vault,
            masterKey,
            EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB,
        ).build().openFileInput().use { it.readBytes() }
    }
}
