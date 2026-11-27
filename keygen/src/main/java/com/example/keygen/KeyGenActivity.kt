package com.example.keygen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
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
            text = "Enter time in minutes (e.g. 30 = 30m, 60 = 1h, 1440 = 1 day)"
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 28)
        }

        val etMinutes = EditText(this).apply {
            hint = "Time in Minutes (e.g. 60)"
            setText("30")
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#6B7280"))
            setBackgroundColor(Color.parseColor("#1F2937"))
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
        }

        // Quick Preset Row: 30 Min | 1 Hour | 24 Hours
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val presets = listOf("30 Min" to "30", "1 Hour" to "60", "24 Hours" to "1440")
        for ((label, mins) in presets) {
            val btn = Button(this).apply {
                text = label
                textSize = 12f
                setBackgroundColor(Color.parseColor("#374151"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(6, 0, 6, 0)
                }
                setOnClickListener { etMinutes.setText(mins) }
            }
            presetRow.addView(btn)
        }

        val keyDisplay = TextView(this).apply {
            text = "TAP GENERATE BELOW"
            textSize = 20f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FACC15"))
            setBackgroundColor(Color.parseColor("#1F2937"))
            gravity = Gravity.CENTER
            setPadding(24, 32, 24, 32)
        }

        val btnGenerate = Button(this).apply {
            text = "GENERATE KEY"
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
        ).apply { setMargins(0, 20, 0, 0) }

        root.addView(title)
        root.addView(subtitle)
        root.addView(etMinutes, lp)
        root.addView(presetRow, lp)
        root.addView(keyDisplay, lp)
        root.addView(btnGenerate, lp)
        root.addView(btnCopy, lp)
        setContentView(root)

        btnGenerate.setOnClickListener {
            val mins = etMinutes.text.toString().trim().toIntOrNull()
            if (mins == null || mins <= 0 || mins > 525600) {
                Toast.makeText(this, "Enter valid minutes (1 to 525600)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            currentKey = createKey(mins)
            keyDisplay.text = currentKey
            copyToClipboard(currentKey, mins)
        }

        btnCopy.setOnClickListener {
            if (currentKey.isNotEmpty()) {
                copyToClipboard(currentKey, null)
            } else {
                Toast.makeText(this, "Generate a key first", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun createKey(minutes: Int): String {
        val rng = SecureRandom()
        val nonce = (1..4).map { CHARS[rng.nextInt(CHARS.length)] }.joinToString("")
        val sig = signPayload("$nonce:$minutes")
        return "VT-$nonce-$minutes-$sig"
    }

    private fun signPayload(payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SECRET.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
        return digest.take(2).joinToString("") { "%02X".format(it) }
    }

    private fun copyToClipboard(text: String, mins: Int?) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ActivationKey", text))
        val msg = if (mins != null) "Copied ($mins min key): $text" else "Copied: $text"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
