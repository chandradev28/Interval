package com.chandradev.interval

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

// Separate from the backed-up watch history. Only ciphertext is written to disk.
internal class ProviderVault(context: Context) {
    private val folder = context.noBackupFilesDir
    private val alias = "interval.provider.keys.1"
    private fun file(name: String) = AtomicFile(File(folder, "auth-$name"))

    fun contains(provider: Provider) = file(provider.name).baseFile.isFile

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec)
            generateKey()
        }
    }

    fun put(provider: Provider, credential: Credential) = store(provider.name, credential)

    fun store(name: String, credential: Credential) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(name.toByteArray())
        val payload = JSONObject().put("key", credential.key).put("pin", credential.pin)
            .toString().toByteArray()
        check(cipher.iv.size == 12)
        val encrypted = cipher.iv + cipher.doFinal(payload)
        val target = file(name)
        val stream = target.startWrite()
        try {
            stream.write(encrypted)
            target.finishWrite(stream)
        } catch (error: Exception) {
            target.failWrite(stream)
            throw error
        }
    }

    fun read(provider: Provider): Credential = load(provider.name)

    fun load(name: String): Credential {
        val bytes = file(name).readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        cipher.updateAAD(name.toByteArray())
        val obj = JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
        return Credential(obj.getString("key"), obj.optString("pin"))
    }

    fun erase(name: String) = file(name).delete()

    fun delete(provider: Provider) {
        file(provider.name).delete()
        check(!contains(provider))
    }
}
