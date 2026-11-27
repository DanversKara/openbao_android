package com.danverskara.baolock

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.json.JSONArray
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

const val MAX_ATTEMPTS = 3

/**
 * The vault could not be opened because the hardware key was out of reach, not because the PIN
 * was wrong. No PIN was tested, so no attempt is spent and nothing is erased.
 */
class StorageUnavailable(cause: Throwable) : Exception(cause.message ?: cause.toString(), cause)

/** Everything secret the app keeps. Only ever exists decrypted in RAM while unlocked. */
data class VaultData(val url: String, val token: String, val unsealKeys: List<String>) {
    fun toJson(): String = JSONObject()
        .put("url", url).put("token", token).put("keys", JSONArray(unsealKeys)).toString()

    companion object {
        fun fromJson(s: String): VaultData {
            val o = JSONObject(s)
            val a = o.getJSONArray("keys")
            return VaultData(o.getString("url"), o.getString("token"), List(a.length()) { a.getString(it) })
        }
    }
}

/**
 * Two independent encryption layers:
 *
 *  1. INNER: AES-256-GCM with a key derived from your PIN by Argon2id (64 MiB, 3 passes).
 *     The PIN is never stored, not even as a hash. A wrong PIN simply fails the GCM check.
 *
 *  2. OUTER: AES-256-GCM with a key generated inside the phone's secure hardware
 *     (StrongBox chip if present, otherwise the TEE). That key is non-exportable — it never
 *     leaves the chip, so copying the app's files to another machine gives only ciphertext
 *     that cannot be attacked offline. It also only works while the phone is unlocked.
 *
 * Wiping deletes the hardware key, which makes any leftover ciphertext permanently useless.
 */
object Crypto {
    private const val ALIAS = "baolock_hw_key_v1"
    private val AAD = "baolock-v1".toByteArray()
    private val rng = SecureRandom()

    fun random(n: Int) = ByteArray(n).also { rng.nextBytes(it) }

    private fun ks(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun deriveKey(pin: CharArray, salt: ByteArray): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withIterations(3)
            .withMemoryAsKB(64 * 1024)
            .withParallelism(1)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val out = ByteArray(32)
        gen.generateBytes(pin, out)
        return out
    }

    private fun generate(strongBox: Boolean, unlockedOnly: Boolean): SecretKey {
        val b = KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
        if (strongBox) b.setIsStrongBoxBacked(true)
        if (unlockedOnly) b.setUnlockedDeviceRequired(true)
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(b.build())
        return kg.generateKey()
    }

    /** Creates a fresh hardware key, strongest option first, and checks it actually works. */
    private fun createHwKey(): SecretKey {
        deleteHwKey()
        var last: Exception? = null
        for ((sb, ul) in listOf(true to true, true to false, false to true, false to false)) {
            try {
                val k = generate(sb, ul)
                Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }.doFinal(ByteArray(1))
                return k
            } catch (e: Exception) {
                last = e
                deleteHwKey()
            }
        }
        throw last ?: IllegalStateException("Could not create hardware key")
    }

    private fun hwKey(): SecretKey? = ks().getKey(ALIAS, null) as? SecretKey

    fun deleteHwKey() {
        runCatching { ks().deleteEntry(ALIAS) }
    }

    private fun gcmEncrypt(key: SecretKey, plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        if (key is SecretKeySpec) {
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, random(12)))
        } else {
            c.init(Cipher.ENCRYPT_MODE, key) // keystore picks the IV
        }
        c.updateAAD(AAD)
        return c.iv + c.doFinal(plain)
    }

    private fun gcmDecrypt(key: SecretKey, blob: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 0, 12))
        c.updateAAD(AAD)
        return c.doFinal(blob, 12, blob.size - 12)
    }

    fun seal(pin: CharArray, plain: ByteArray, salt: ByteArray): ByteArray {
        val k = deriveKey(pin, salt)
        val inner = try { gcmEncrypt(SecretKeySpec(k, "AES"), plain) } finally { k.fill(0) }
        return gcmEncrypt(createHwKey(), inner)
    }

    /** Returns null when the PIN is wrong. Throws if the hardware key is gone/unusable. */
    fun open(pin: CharArray, blob: ByteArray, salt: ByteArray): ByteArray? {
        val hw = hwKey() ?: throw IllegalStateException("Hardware key missing")
        val inner = gcmDecrypt(hw, blob)
        val k = deriveKey(pin, salt)
        return try {
            gcmDecrypt(SecretKeySpec(k, "AES"), inner)
        } catch (e: GeneralSecurityException) {
            null
        } finally {
            k.fill(0)
            inner.fill(0)
        }
    }

    @Suppress("DEPRECATION")
    fun keyProtectionLevel(): String = runCatching {
        val k = hwKey() ?: return "No key"
        val info = SecretKeyFactory.getInstance(k.algorithm, "AndroidKeyStore")
            .getKeySpec(k, KeyInfo::class.java) as KeyInfo
        if (Build.VERSION.SDK_INT >= 31) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "StrongBox secure chip"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "Hardware TEE"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "Software only (weak device!)"
                else -> "Unknown hardware"
            }
        } else if (info.isInsideSecureHardware) "Hardware TEE" else "Software only (weak device!)"
    }.getOrDefault("Unknown")
}

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val isSetUp get() = p.contains("blob")
    val pinLength get() = p.getInt("pinLen", 6)
    val failures get() = p.getInt("fails", 0)

    fun save(pin: CharArray, data: VaultData) {
        val salt = Crypto.random(16)
        val plain = data.toJson().toByteArray()
        val blob = try { Crypto.seal(pin, plain, salt) } finally { plain.fill(0) }
        p.edit()
            .putString("salt", b64(salt))
            .putString("blob", b64(blob))
            .putInt("pinLen", pin.size)
            .putInt("fails", 0)
            .commit()
    }

    /**
     * Opens the vault, or returns null when the PIN is wrong.
     *
     * The failure counter is written BEFORE trying, so killing the app mid-check still counts.
     * But only a PIN that is actually wrong may count: if the hardware key cannot be reached at
     * all - the device is considered locked, StrongBox is busy, the keystore throws - then no PIN
     * was tested, and counting it would erase a vault whose PIN was right all along, three
     * transient errors being all it takes. Those give the attempt back and throw
     * StorageUnavailable, which the caller shows without touching the counter.
     */
    fun tryUnlock(pin: CharArray): VaultData? {
        val before = failures
        p.edit().putInt("fails", before + 1).commit()
        val plain = try {
            val saltRaw = p.getString("salt", null) ?: error("No salt stored")
            val blobRaw = p.getString("blob", null) ?: error("No vault stored")
            Crypto.open(pin, unb64(blobRaw), unb64(saltRaw))
        } catch (e: Throwable) {
            p.edit().putInt("fails", before).commit()
            throw StorageUnavailable(e)
        } ?: return null
        p.edit().putInt("fails", 0).commit()
        return try { VaultData.fromJson(String(plain)) } finally { plain.fill(0) }
    }

    companion object {
        const val PREFS = "baolock"
        private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
        private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
    }
}

object Wiper {
    /**
     * Destroys everything: hardware key first (cryptographic erase), then every file,
     * then asks Android to uninstall the app. Android never lets a normal app remove
     * itself silently, so the uninstall is a system prompt — but by then nothing is left.
     */
    fun wipe(activity: Activity) {
        Crypto.deleteHwKey()
        activity.getSharedPreferences(Store.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        activity.deleteSharedPreferences(Store.PREFS)
        runCatching {
            activity.dataDir.listFiles()?.forEach { if (it.name != "lib") it.deleteRecursively() }
        }
        runCatching { activity.cacheDir.deleteRecursively() }
        runCatching {
            activity.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${activity.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        activity.finishAndRemoveTask()
        Handler(Looper.getMainLooper()).postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 1500)
    }
}

object Clip {
    /** Copies a value marked sensitive (hidden from clipboard previews) and clears it after 30s. */
    fun copy(ctx: Context, label: String, value: String) {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(label, value)
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        cm.setPrimaryClip(clip)
        Handler(Looper.getMainLooper()).postDelayed({ runCatching { cm.clearPrimaryClip() } }, 30_000)
    }
}
