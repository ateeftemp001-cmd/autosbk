package com.example.keygen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class KeyGenActivity : AppCompatActivity() {

    companion object {
        private const val SECRET = "VT_ADMIN_MASTER_2026_SBK_9918"
        private const val CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }

    private var currentKey = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.parseColor("#111827"))
        }

        val title = TextView(this).apply {
            text = "ADMIN KEY GENERATOR"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Generates independent 30-Min activation keys.\nNew keys will NOT cancel previously active keys."
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 40)
        }

        val keyDisplay = TextView(this).apply {
            text = "TAP GENERATE BELOW"
            textSize = 24f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FACC15"))
            setBackgroundColor(Color.parseColor("#1F2937"))
            gravity = Gravity.CENTER
            setPadding(32, 36, 32, 36)
        }

        val btnGenerate = Button(this).apply {
            text = "GENERATE 30-MIN KEY"
            textSize = 16f
            setBackgroundColor(Color.parseColor("#16A34A"))
            setTextColor(Color.WHITE)
        }

        val btnCopy = Button(this).apply {
            text = "COPY KEY"
            textSize = 15f
            setBackgroundColor(Color.parseColor("#2563EB"))
            setTextColor(Color.WHITE)
        }

        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 24, 0, 0) }

        root.addView(title)
        root.addView(subtitle)
        root.addView(keyDisplay, lp)
        root.addView(btnGenerate, lp)
        root.addView(btnCopy, lp)
        setContentView(root)

        btnGenerate.setOnClickListener {
            currentKey = createKey()
            keyDisplay.text = currentKey
            copyToClipboard(currentKey)
        }

        btnCopy.setOnClickListener {
            if (currentKey.isNotEmpty()) {
                copyToClipboard(currentKey)
            } else {
                Toast.makeText(this, "Generate a key first", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun createKey(): String {
        val rng = SecureRandom()
        val nonce = (1..4).map { CHARS[rng.nextInt(CHARS.length)] }.joinToString("")
        val sig = signNonce(nonce)
        return "VT-$nonce-$sig"
    }

    private fun signNonce(nonce: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SECRET.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(nonce.toByteArray(Charsets.UTF_8))
        return digest.take(2).joinToString("") { "%02X".format(it) }
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ActivationKey", text))
        Toast.makeText(this, "Copied: $text", Toast.LENGTH_SHORT).show()
    }
}
