package com.worddrill.app.daily

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class Delivery(
    val account: MailAccount,
    val generation: String,
    val day: String,
    val status: String,
    val submitting: Boolean = false,
    val uncertain: String = "",
) {
    fun updated(day: String = this.day, status: String = this.status, submitting: Boolean = false,
                uncertain: String = this.uncertain) =
        Delivery(account, generation, day, status, submitting, uncertain)
}

/** Atomic encrypted record, outside both ordinary app preferences and Android Auto Backup. */
internal object MailVault {
    private const val KEY = "study-report-v1"
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "study-mail.bin"))
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(create: Boolean): SecretKey {
        (store().getKey(KEY, null) as? SecretKey)?.let { return it }
        check(create)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return generator.generateKey()
    }

    fun read(context: Context): Delivery? {
        val bytes = try { file(context).readFully() } catch (_: java.io.FileNotFoundException) { return null }
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        val data = JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
        val account = MailAccount(data.getString("from"), data.getString("to"), data.getString("code"))
        check(account.valid)
        return Delivery(account, data.getString("generation"), data.getString("day"), data.getString("status"),
            data.getBoolean("submitting"), data.optString("uncertain"))
    }

    fun save(context: Context, item: Delivery) {
        val data = JSONObject().put("from", item.account.from).put("to", item.account.to)
            .put("code", item.account.code).put("generation", item.generation)
            .put("day", item.day).put("status", item.status).put("submitting", item.submitting)
            .put("uncertain", item.uncertain)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == 12)
        val dataBytes = cipher.iv + cipher.doFinal(data.toString().toByteArray(Charsets.UTF_8))
        val vault = file(context)
        val stream = vault.startWrite()
        try {
            stream.write(dataBytes)
            vault.finishWrite(stream)
        } catch (e: Exception) {
            vault.failWrite(stream)
            throw e
        }
    }

    fun clear(context: Context) {
        file(context).delete()
        runCatching { store().deleteEntry(KEY) }
    }
}
