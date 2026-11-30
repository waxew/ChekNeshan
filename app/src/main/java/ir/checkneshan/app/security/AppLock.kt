package ir.checkneshan.app.security

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal fun digestPassword(password: CharArray, salt: ByteArray, rounds: Int): ByteArray {
    val input = PBEKeySpec(password, salt, rounds, 256)
    return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(input).encoded }
    finally { input.clearPassword() }
}

class AppLock(private val context: Context) {
    private val prefs = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE)
    private val alias = "checkneshan_biometric"
    val configured get() = prefs.contains("verifier")
    val biometric get() = prefs.getBoolean("biometric", false)

    fun change(password: CharArray) {
        require(password.size in 6..128)
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val verifier = digestPassword(password, salt, 600_000)
        try {
            check(prefs.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("verifier", Base64.encodeToString(verifier, Base64.NO_WRAP))
                .remove("failures").remove("lockWall").remove("lockElapsed").commit())
        } finally { verifier.fill(0) }
    }

    @Synchronized fun verify(password: CharArray): Boolean {
        require(password.size <= 128)
        if (remainingSeconds() > 0) return false
        val salt = Base64.decode(prefs.getString("salt", null) ?: return false, Base64.NO_WRAP)
        val expected = Base64.decode(prefs.getString("verifier", null) ?: return false, Base64.NO_WRAP)
        val actual = digestPassword(password, salt, 600_000)
        val match = try { MessageDigest.isEqual(expected, actual) }
        finally { expected.fill(0); actual.fill(0) }
        if (match) resetAttempts() else {
            val failures = (prefs.getInt("failures", 0) + 1).coerceAtMost(20)
            val delay = if (failures >= 4) (5L shl (failures - 4).coerceAtMost(6)) * 1000 else 0L
            prefs.edit().putInt("failures", failures).putLong("lockWall", System.currentTimeMillis() + delay)
                .putLong("lockElapsed", SystemClock.elapsedRealtime() + delay).putInt("boot", bootCount()).apply()
        }
        return match
    }

    fun remainingSeconds(): Long {
        val wall = prefs.getLong("lockWall", 0) - System.currentTimeMillis()
        val boot = bootCount()
        val monotonic = if (boot >= 0 && boot == prefs.getInt("boot", -1))
            prefs.getLong("lockElapsed", 0) - SystemClock.elapsedRealtime() else 0
        val remaining = maxOf(wall, monotonic).coerceIn(0, 320_000)
        return (remaining + 999) / 1000
    }
    private fun bootCount() = android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
    private fun resetAttempts() { prefs.edit().remove("failures").remove("lockWall").remove("lockElapsed").apply() }

    private fun androidKeys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun prepareBiometrics(): Cipher {
        androidKeys().deleteEntry(alias)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        generator.init(spec.build())
        generator.generateKey()
        return biometricCipher()
    }

    fun biometricCipher(): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, androidKeys().getKey(alias, null)) }

    fun biometricAccepted(cipher: Cipher, enabling: Boolean) {
        cipher.doFinal(byteArrayOf(1))
        if (enabling) prefs.edit().putBoolean("biometric", true).apply()
        resetAttempts()
    }

    fun clearBiometrics() {
        prefs.edit().remove("biometric").apply()
        runCatching { androidKeys().deleteEntry(alias) }
    }

    fun disable() {
        clearBiometrics()
        check(prefs.edit().clear().commit())
    }
}
