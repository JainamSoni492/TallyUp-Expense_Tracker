package com.example.tallyup.security

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Finds out whether the phone was last unlocked with a fingerprint, without showing anything.
 *
 * Android does not tell apps how the phone was unlocked. But when the lock screen accepts a fingerprint, the
 * system hands the secure keystore a proof of it. A key made with "usable only within [WINDOW_SECONDS] of a
 * strong biometric" can therefore be used only if a fingerprint unlock happened that recently; after a PIN,
 * pattern or password unlock the system refuses the key. Trying the key is the whole check.
 *
 * Needs Android 11 or newer (earlier versions cannot tell fingerprint from PIN) and a screen lock to be set.
 * Face unlock counts only where the phone rates it as a strong biometric.
 *
 * A small receiver tests the key the moment the phone is unlocked (while TallyUp's process is alive) and keeps
 * the answer until the screen turns off, so opening the app minutes later still gives the right answer.
 * If TallyUp was not running at unlock time, the answer comes from testing the key when the app is opened,
 * which is right only when that is within [WINDOW_SECONDS] of the unlock.
 */
object UnlockDetector {
    const val WINDOW_SECONDS = 60
    private const val ALIAS = "tallyup_fingerprint_unlock"

    /** Answer for the current unlock: true = fingerprint, false = anything else, null = not known yet. */
    @Volatile private var latched: Boolean? = null
    private var registered = false

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun canEnable(context: Context): Boolean =
        supported && (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true

    fun register(context: Context) {
        if (registered) return
        registered = true
        val app = context.applicationContext
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_USER_PRESENT -> latched = testKey()
                    Intent.ACTION_SCREEN_OFF -> latched = null
                }
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
    }

    /** True when the phone was unlocked with a fingerprint (see the class comment). Call off the main thread. */
    fun unlockedWithFingerprint(): Boolean {
        if (!supported) return false
        latched?.let { return it }
        return testKey().also { latched = it }
    }

    private fun testKey(): Boolean {
        if (!supported) return false
        return try {
            tryUse(createIfMissing = true)
        } catch (e: KeyPermanentlyInvalidatedException) {
            // Fingerprints were added/removed: the old key is dead. Make a new one and test again.
            runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
            runCatching { tryUse(createIfMissing = true) }.getOrDefault(false)
        } catch (e: Exception) {
            // UserNotAuthenticatedException (PIN/pattern unlock, or too long ago), no screen lock, or a keystore fault.
            false
        }
    }

    private fun tryUse(createIfMissing: Boolean): Boolean {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(ALIAS)) {
            if (!createIfMissing) return false
            makeKey()
        }
        val key = ks.getKey(ALIAS, null) as? SecretKey ?: return false
        // Throws UserNotAuthenticatedException unless a fingerprint unlock happened within the window.
        Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, key)
        return true
    }

    private fun makeKey() {
        if (!supported) return
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(WINDOW_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(false)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }
}
