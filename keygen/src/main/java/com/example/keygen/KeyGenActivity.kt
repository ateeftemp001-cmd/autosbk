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
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class KeyGenActivity : AppCompatActivity() {

    companion object {
        private const val SECRET = "VT_ADMIN_MASTER_2026_SBK_9918"
        private const val CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val DEFAULT_CLOUD_URL = "https://api.npoint.io/7b8e9a1c2d3e4f5a6b7c"
    }

    private var currentKey = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("vt_admin_prefs", Context.MODE_PRIVATE)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F172A"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
        }

        val title = TextView(this).apply {
            text = "VISIONTAP ADMIN PANEL"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subKey = TextView(this).apply {
            text = "1. GENERATE CUSTOM-TIME KEY (MINUTES)"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, 24, 0, 8)
        }

        val etMinutes = EditText(this).apply {
            hint = "Time in Minutes (e.g. 30, 60, 1440)"
            setText("60")
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            gravity = Gravity.CENTER
            setPadding(20, 20, 20, 20)
        }

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 12, 0, 0)
        }
        for ((label, mins) in listOf("30 Min" to "30", "1 Hour" to "60", "24 Hours" to "1440")) {
            val btn = Button(this).apply {
                text = label
                textSize = 12f
                setBackgroundColor(Color.parseColor("#334155"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(4, 0, 4, 0)
                }
                setOnClickListener { etMinutes.setText(mins) }
            }
            presetRow.addView(btn)
        }

        val keyDisplay = TextView(this).apply {
            text = "TAP GENERATE KEY"
            textSize = 19f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FACC15"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            gravity = Gravity.CENTER
            setPadding(20, 28, 20, 28)
        }

        val btnGenerate = Button(this).apply {
            text = "GENERATE & COPY KEY"
            textSize = 15f
            setBackgroundColor(Color.parseColor("#16A34A"))
            setTextColor(Color.WHITE)
        }

        // --- Section 2: Remote Link Controller ---
        val subSocial = TextView(this).apply {
            text = "2. REMOTE LINKS CONTROLLER (ALL USERS)"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#4ADE80"))
            setPadding(0, 38, 0, 8)
        }

        val etInsta = EditText(this).apply {
            hint = "First-Open Instagram Link"
            setText(prefs.getString("insta_url", "https://www.instagram.com/"))
            textSize = 13f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(18, 18, 18, 18)
        }

        val etYt = EditText(this).apply {
            hint = "First-Open YouTube Link"
            setText(prefs.getString("yt_url", "https://www.youtube.com/"))
            textSize = 13f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(18, 18, 18, 18)
        }

        val etFreeKey = EditText(this).apply {
            hint = "Free Key Button Link (e.g. TG Channel / Shortlink)"
            setText(prefs.getString("free_key_url", "https://t.me/"))
            textSize = 13f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(18, 18, 18, 18)
        }

        val etContact = EditText(this).apply {
            hint = "Contact Admin Link (e.g. https://t.me/username or https://wa.me/91...)"
            setText(prefs.getString("contact_url", "https://t.me/"))
            textSize = 13f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(18, 18, 18, 18)
        }

        val btnSaveLinks = Button(this).apply {
            text = "UPDATE LIVE LINKS FOR ALL USERS"
            textSize = 14f
            setBackgroundColor(Color.parseColor("#2563EB"))
            setTextColor(Color.WHITE)
        }

        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 12, 0, 0) }

        root.addView(title)
        root.addView(subKey)
        root.addView(etMinutes, lp)
        root.addView(presetRow)
        root.addView(keyDisplay, lp)
        root.addView(btnGenerate, lp)
        root.addView(subSocial)
        root.addView(etInsta, lp)
        root.addView(etYt, lp)
        root.addView(etFreeKey, lp)
        root.addView(etContact, lp)
        root.addView(btnSaveLinks, lp)
        scroll.addView(root)
        setContentView(scroll)

        btnGenerate.setOnClickListener {
            val mins = etMinutes.text.toString().trim().toIntOrNull()
            if (mins == null || mins <= 0 || mins > 525600) {
                Toast.makeText(this, "Enter valid minutes (1 - 525600)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            currentKey = createKey(mins)
            keyDisplay.text = currentKey
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ActivationKey", currentKey))
            Toast.makeText(this, "Copied ($mins min): $currentKey", Toast.LENGTH_SHORT).show()
        }

        btnSaveLinks.setOnClickListener {
            val insta = etInsta.text.toString().trim()
            val yt = etYt.text.toString().trim()
            val freeKey = etFreeKey.text.toString().trim()
            val contact = etContact.text.toString().trim()
            prefs.edit()
                .putString("insta_url", insta)
                .putString("yt_url", yt)
                .putString("free_key_url", freeKey)
                .putString("contact_url", contact)
                .apply()

            btnSaveLinks.isEnabled = false
            btnSaveLinks.text = "SAVING..."

            Thread {
                var ok = false
                try {
                    val payload = JSONObject().apply {
                        put("insta", insta)
                        put("yt", yt)
                        put("free_key", freeKey)
                        put("contact", contact)
                    }.toString()
                    val conn = (URL(DEFAULT_CLOUD_URL).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("Content-Type", "application/json")
                        doOutput = true
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    ok = conn.responseCode in 200..299
                } catch (_: Exception) {}

                runOnUiThread {
                    btnSaveLinks.isEnabled = true
                    btnSaveLinks.text = "UPDATE LIVE LINKS FOR ALL USERS"
                    Toast.makeText(
                        this,
                        if (ok) "All Live Links Updated!" else "Saved locally (Check internet)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }.start()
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
}
