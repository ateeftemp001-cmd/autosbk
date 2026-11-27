package com.example

import android.content.Context
import android.os.SystemClock
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object LicenseManager {
    private const val PREFS_NAME = "vt_license_prefs"
    private const val KEY_EXPIRY_ELAPSED = "expiry_elapsed_ms"
    private const val KEY_USED_SET = "used_nonces"
    private const val SECRET = "VT_ADMIN_MASTER_2026_SBK_9918"
    private const val DURATION_MS = 30L * 60L * 1000L // 30 minutes

    fun activateKey(context: Context, rawInput: String): Pair<Boolean, String> {
        val cleaned = rawInput.trim().uppercase()
        val parts = cleaned.split("-")
        if (parts.size != 3 || parts[0] != "VT" || parts[1].length != 4 || parts[2].length != 4) {
            return Pair(false, "Invalid key format (Expected VT-XXXX-YYYY)")
        }
        val nonce = parts[1]
        val providedSig = parts[2]
        if (signNonce(nonce) != providedSig) {
            return Pair(false, "Invalid activation key")
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val used = prefs.getStringSet(KEY_USED_SET, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (used.contains(nonce)) {
            return Pair(false, "Key already used! Generate a new key.")
        }

        used.add(nonce)
        val expiry = SystemClock.elapsedRealtime() + DURATION_MS
        prefs.edit()
            .putStringSet(KEY_USED_SET, used)
            .putLong(KEY_EXPIRY_ELAPSED, expiry)
            .apply()

        return Pair(true, "Activated for 30 minutes!")
    }

    fun getRemainingMs(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val expiry = prefs.getLong(KEY_EXPIRY_ELAPSED, 0L)
        if (expiry <= 0L) return 0L
        val rem = expiry - SystemClock.elapsedRealtime()
        if (rem <= 0L) {
            prefs.edit().putLong(KEY_EXPIRY_ELAPSED, 0L).apply()
            return 0L
        }
        return rem
    }

    fun isActivated(context: Context): Boolean = getRemainingMs(context) > 0L

    private fun signNonce(nonce: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SECRET.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(nonce.toByteArray(Charsets.UTF_8))
        return digest.take(2).joinToString("") { "%02X".format(it) }
    }
}
