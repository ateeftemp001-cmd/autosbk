package com.example

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var ivTargetPreview: ImageView
    private lateinit var tvTargetInfo: TextView
    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                loadAndSaveTargetBitmap(uri)
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            refreshPermissionStatuses()
        }

    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
                }
                ContextCompat.startForegroundService(this, serviceIntent)
                Toast.makeText(
                    this,
                    "Floating controller started. Switch to your target app.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    this,
                    "Screen capture permission is required to locate the target image.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        MultiTargetEngine.loadPrefs(this)

        val socialPrefs = getSharedPreferences("vt_social_prefs", Context.MODE_PRIVATE)

        fun openRemoteLink(keyName: String, fallbackUrl: String) {
            Toast.makeText(this, "Opening link...", Toast.LENGTH_SHORT).show()
            Thread {
                var targetUrl = socialPrefs.getString(keyName, fallbackUrl) ?: fallbackUrl
                try {
                    val raw = java.net.URL("https://api.npoint.io/7b8e9a1c2d3e4f5a6b7c").readText()
                    val obj = org.json.JSONObject(raw)
                    val fetched = obj.optString(keyName, "").trim()
                    if (fetched.isNotEmpty()) {
                        targetUrl = fetched
                        socialPrefs.edit().putString(keyName, targetUrl).apply()
                    }
                } catch (_: Exception) {}

                runOnUiThread {
                    try {
                        val finalUri = if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://") || targetUrl.startsWith("tg:") || targetUrl.startsWith("whatsapp:")) targetUrl else "https://$targetUrl"
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(finalUri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                        Toast.makeText(this, "Invalid link set by Admin", Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
        }

        // --- First-Open Auto-Launch Admin Insta & YouTube Links ---
        if (!socialPrefs.getBoolean("first_open_links_done", false)) {
            socialPrefs.edit().putBoolean("first_open_links_done", true).apply()
            Thread {
                var instaUrl = "https://www.instagram.com/"
                var ytUrl = "https://www.youtube.com/"
                try {
                    val raw = java.net.URL("https://api.npoint.io/7b8e9a1c2d3e4f5a6b7c").readText()
                    val obj = org.json.JSONObject(raw)
                    instaUrl = obj.optString("insta", instaUrl).trim()
                    ytUrl = obj.optString("yt", ytUrl).trim()
                    socialPrefs.edit()
                        .putString("free_key", obj.optString("free_key", "https://t.me/"))
                        .putString("contact", obj.optString("contact", "https://t.me/"))
                        .apply()
                } catch (_: Exception) {}

                runOnUiThread {
                    try {
                        if (ytUrl.startsWith("http")) {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ytUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        if (instaUrl.startsWith("http")) {
                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(instaUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (_: Exception) {}
                            }, 1800L)
                        }
                    } catch (_: Exception) {}
                }
            }.start()
        }

        // --- Safe Root Wrapper + Activation Gate + Free Key / Contact + Multi-Target & TPS ---
        val contentFrame = findViewById<android.view.ViewGroup>(android.R.id.content)
        val originalRoot = contentFrame.getChildAt(0)
        if (originalRoot != null) {
            contentFrame.removeView(originalRoot)
            val wrapper = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            }

            val topPanel = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(24, 16, 24, 16)
                setBackgroundColor(android.graphics.Color.parseColor("#0F172A"))
            }

            val tvStatus = TextView(this).apply {
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val keyRow = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setPadding(0, 6, 0, 6)
            }
            val etKey = android.widget.EditText(this).apply {
                hint = "Key (VT-XXXX-MINS-YYYY)"
                setSingleLine(true)
                textSize = 13f
                setTextColor(android.graphics.Color.WHITE)
                setHintTextColor(android.graphics.Color.parseColor("#94A3B8"))
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnAct = Button(this).apply {
                text = "ACTIVATE"
                textSize = 12f
                setBackgroundColor(android.graphics.Color.parseColor("#16A34A"))
                setTextColor(android.graphics.Color.WHITE)
            }
            keyRow.addView(etKey)
            keyRow.addView(btnAct)

            // Row: FREE KEY & CONTACT ADMIN buttons
            val supportRow = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setPadding(0, 2, 0, 6)
            }
            val btnFreeKey = Button(this).apply {
                text = "FREE KEY"
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#D97706"))
                setTextColor(android.graphics.Color.WHITE)
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, 6, 0)
                }
            }
            val btnContactAdmin = Button(this).apply {
                text = "CONTACT ADMIN"
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#0284C7"))
                setTextColor(android.graphics.Color.WHITE)
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(6, 0, 0, 0)
                }
            }
            supportRow.addView(btnFreeKey)
            supportRow.addView(btnContactAdmin)

            // Row: TPS Editor + Mode Toggle
            val cfgRow = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 4, 0, 4)
            }
            val tvTpsLabel = TextView(this).apply {
                text = "TPS: "
                textSize = 13f
                setTextColor(android.graphics.Color.WHITE)
            }
            val etTps = android.widget.EditText(this).apply {
                setText(MultiTargetEngine.tapsPerSecond.get().toString())
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                textSize = 13f
                setTextColor(android.graphics.Color.parseColor("#FACC15"))
                setBackgroundColor(android.graphics.Color.parseColor("#1E293B"))
                setPadding(16, 8, 16, 8)
                layoutParams = android.widget.LinearLayout.LayoutParams(110, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            val btnSaveTps = Button(this).apply {
                text = "SET"
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#2563EB"))
                setTextColor(android.graphics.Color.WHITE)
            }
            val btnMode = Button(this).apply {
                text = if (MultiTargetEngine.cycleMode.get()) "MODE: CYCLE" else "MODE: DETECT"
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#7C3AED"))
                setTextColor(android.graphics.Color.WHITE)
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(10, 0, 0, 0)
                }
            }
            cfgRow.addView(tvTpsLabel)
            cfgRow.addView(etTps)
            cfgRow.addView(btnSaveTps)
            cfgRow.addView(btnMode)

            // Row: Multi-Target Add & Clear + Visual Thumbnail Preview Strip
            val targetRow = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setPadding(0, 4, 0, 0)
            }
            val btnAddTarget = Button(this).apply {
                text = "+ SAVE & ADD TARGET (${1 + MultiTargetEngine.extraBitmaps.size})"
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#0D9488"))
                setTextColor(android.graphics.Color.WHITE)
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnClearTargets = Button(this).apply {
                text = "RESET"
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#DC2626"))
                setTextColor(android.graphics.Color.WHITE)
                layoutParams = android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(10, 0, 0, 0)
                }
            }
            targetRow.addView(btnAddTarget)
            targetRow.addView(btnClearTargets)

            val thumbScroll = android.widget.HorizontalScrollView(this).apply {
                setPadding(0, 8, 0, 0)
            }
            val thumbStrip = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
            }
            thumbScroll.addView(thumbStrip)

            fun refreshThumbnails() {
                thumbStrip.removeAllViews()
                val total = 1 + MultiTargetEngine.extraBitmaps.size
                btnAddTarget.text = "+ SAVE & ADD TARGET ($total)"

                val activeBmp = TapEngineState.getTargetBitmap(this)
                if (activeBmp != null) {
                    val card = android.widget.LinearLayout(this).apply {
                        orientation = android.widget.LinearLayout.VERTICAL
                        gravity = android.view.Gravity.CENTER
                        setBackgroundColor(android.graphics.Color.parseColor("#1E293B"))
                        setPadding(8, 6, 8, 6)
                        layoutParams = android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, 0, 10, 0) }
                    }
                    val iv = android.widget.ImageView(this).apply {
                        setImageBitmap(activeBmp)
                        layoutParams = android.widget.LinearLayout.LayoutParams(68, 68)
                        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    }
                    val lbl = TextView(this).apply {
                        text = "ACTIVE"
                        textSize = 9f
                        setTextColor(android.graphics.Color.parseColor("#4ADE80"))
                    }
                    card.addView(iv)
                    card.addView(lbl)
                    thumbStrip.addView(card)
                }

                MultiTargetEngine.extraBitmaps.forEachIndexed { idx, bmp ->
                    val card = android.widget.LinearLayout(this).apply {
                        orientation = android.widget.LinearLayout.VERTICAL
                        gravity = android.view.Gravity.CENTER
                        setBackgroundColor(android.graphics.Color.parseColor("#1E293B"))
                        setPadding(8, 6, 8, 6)
                        layoutParams = android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, 0, 10, 0) }
                    }
                    val iv = android.widget.ImageView(this).apply {
                        setImageBitmap(bmp)
                        layoutParams = android.widget.LinearLayout.LayoutParams(68, 68)
                        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    }
                    val del = TextView(this).apply {
                        text = "T${idx + 1} [X]"
                        textSize = 9f
                        setTextColor(android.graphics.Color.parseColor("#F87171"))
                        setOnClickListener {
                            MultiTargetEngine.removeExtraAt(idx)
                            refreshThumbnails()
                        }
                    }
                    card.addView(iv)
                    card.addView(del)
                    thumbStrip.addView(card)
                }
            }

            topPanel.addView(tvStatus)
            topPanel.addView(keyRow)
            topPanel.addView(supportRow)
            topPanel.addView(cfgRow)
            topPanel.addView(targetRow)
            topPanel.addView(thumbScroll)

            wrapper.addView(topPanel)
            wrapper.addView(originalRoot, android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ))
            contentFrame.addView(wrapper)

            btnFreeKey.setOnClickListener { openRemoteLink("free_key", "https://t.me/") }
            btnContactAdmin.setOnClickListener { openRemoteLink("contact", "https://t.me/") }

            btnSaveTps.setOnClickListener {
                val v = etTps.text.toString().trim().toIntOrNull() ?: 20
                MultiTargetEngine.setTps(this, v)
                etTps.setText(MultiTargetEngine.tapsPerSecond.get().toString())
                Toast.makeText(this, "Speed set to ${MultiTargetEngine.tapsPerSecond.get()} taps/sec", Toast.LENGTH_SHORT).show()
            }

            btnMode.setOnClickListener {
                val next = !MultiTargetEngine.cycleMode.get()
                MultiTargetEngine.setCycleMode(this, next)
                btnMode.text = if (next) "MODE: CYCLE" else "MODE: DETECT"
                Toast.makeText(
                    this,
                    if (next) "Cycle Mode: Taps saved targets in order" else "Auto-Detect Mode: Scans & taps matching images",
                    Toast.LENGTH_SHORT
                ).show()
            }

            fun findPickerButton(v: android.view.View): Button? {
                if (v is Button && v != btnAct && v != btnFreeKey && v != btnContactAdmin && v != btnSaveTps && v != btnMode && v != btnAddTarget && v != btnClearTargets) {
                    val t = v.text?.toString()?.lowercase() ?: ""
                    if (t.contains("select") || t.contains("pick") || t.contains("image") || t.contains("target") || t.contains("gallery") || t.contains("crop")) {
                        return v
                    }
                }
                if (v is android.view.ViewGroup) {
                    for (i in 0 until v.childCount) {
                        val found = findPickerButton(v.getChildAt(i))
                        if (found != null) return found
                    }
                }
                return null
            }

            btnAddTarget.setOnClickListener {
                val saved = MultiTargetEngine.addCurrentTarget(this)
                refreshThumbnails()
                if (saved) {
                    Toast.makeText(this, "Saved! Now pick your next target image.", Toast.LENGTH_SHORT).show()
                    findPickerButton(originalRoot)?.performClick()
                } else {
                    Toast.makeText(this, "Pick a target image first!", Toast.LENGTH_SHORT).show()
                    findPickerButton(originalRoot)?.performClick()
                }
            }

            btnClearTargets.setOnClickListener {
                MultiTargetEngine.clearExtraTargets()
                refreshThumbnails()
                Toast.makeText(this, "Extra targets cleared", Toast.LENGTH_SHORT).show()
            }

            fun updateGateUi() {
                val rem = LicenseManager.getRemainingMs(this)
                val unlocked = rem > 0L
                if (unlocked) {
                    val totalSecs = rem / 1000L
                    val hrs = totalSecs / 3600L
                    val mins = (totalSecs % 3600L) / 60L
                    val secs = totalSecs % 60L
                    tvStatus.text = if (hrs > 0) String.format("ACTIVE — Time Left: %02d:%02d:%02d", hrs, mins, secs) else String.format("ACTIVE — Time Left: %02d:%02d", mins, secs)
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#4ADE80"))
                } else {
                    tvStatus.text = "LOCKED — Enter Key or Tap FREE KEY / CONTACT ADMIN"
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#F87171"))
                    TapEngineState.setControllerActive(false)
                }
                originalRoot.isEnabled = unlocked
                originalRoot.alpha = if (unlocked) 1.0f else 0.35f
                cfgRow.alpha = if (unlocked) 1.0f else 0.35f
                targetRow.alpha = if (unlocked) 1.0f else 0.35f
            }

            btnAct.setOnClickListener {
                val (ok, msg) = LicenseManager.activateKey(this, etKey.text.toString())
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                if (ok) etKey.setText("")
                updateGateUi()
            }

            val timerHandler = android.os.Handler(android.os.Looper.getMainLooper())
            val ticker = object : Runnable {
                override fun run() {
                    if (!isFinishing) {
                        refreshThumbnails()
                        updateGateUi()
                        timerHandler.postDelayed(this, 1000L)
                    }
                }
            }
            refreshThumbnails()
            updateGateUi()
            timerHandler.postDelayed(ticker, 1000L)
        }


        


        ivTargetPreview = findViewById(R.id.ivTargetPreview)
        tvTargetInfo = findViewById(R.id.tvTargetInfo)
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)

        val btnSelectTarget = findViewById<Button>(R.id.btnSelectTarget)
        val btnGrantPermissions = findViewById<Button>(R.id.btnGrantPermissions)
        val btnStartOverlay = findViewById<Button>(R.id.btnStartOverlay)

        // Button 1: Select Target Image from Gallery
        btnSelectTarget.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        // Button 2: Guide user to grant Overlay & Accessibility permissions
        btnGrantPermissions.setOnClickListener {
            requestMissingPermissions()
        }

        // Button 3: Request MediaProjection & launch floating Start/Stop bubble
        btnStartOverlay.setOnClickListener {
            launchOverlayController()
        }

        restoreSavedTargetPreview()
        refreshPermissionStatuses()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatuses()
    }

    private fun loadAndSaveTargetBitmap(uri: Uri) {
        val bitmap = decodeSoftwareBitmap(uri)
        if (bitmap == null) {
            Toast.makeText(this, "Unable to decode selected image.", Toast.LENGTH_SHORT).show()
            return
        }
        TapEngineState.setTargetBitmap(this, bitmap)
        ivTargetPreview.setImageBitmap(bitmap)
        tvTargetInfo.text = "Target ready: ${bitmap.width} x ${bitmap.height} px"
    }

    private fun decodeSoftwareBitmap(uri: Uri): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                }
            } else {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }
        }.getOrNull()
    }

    private fun restoreSavedTargetPreview() {
        val saved = TapEngineState.getTargetBitmap(this)
        if (saved != null) {
            ivTargetPreview.setImageBitmap(saved)
            tvTargetInfo.text = "Target ready: ${saved.width} x ${saved.height} px"
        }
    }

    private fun requestMissingPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        when {
            !Settings.canDrawOverlays(this) -> {
                Toast.makeText(
                    this,
                    "Enable \"Display over other apps\" for TargetTap AutoClicker.",
                    Toast.LENGTH_LONG
                ).show()
                val overlayIntent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(overlayIntent)
            }
            !isAccessibilityServiceEnabled() -> {
                Toast.makeText(
                    this,
                    "Enable \"TargetTap Auto-Click Service\" in Accessibility settings.",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            else -> {
                Toast.makeText(this, "All required permissions are granted.", Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    private fun launchOverlayController() {
        if (TapEngineState.getTargetBitmap(this) == null) {
            Toast.makeText(this, "Please select a target image first.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Please grant Overlay permission first.", Toast.LENGTH_SHORT)
                .show()
            requestMissingPermissions()
            return
        }
        if (!isAccessibilityServiceEnabled()) {
            Toast.makeText(this, "Please enable Accessibility Service first.", Toast.LENGTH_SHORT)
                .show()
            requestMissingPermissions()
            return
        }

        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun refreshPermissionStatuses() {
        val overlayGranted = Settings.canDrawOverlays(this)
        tvOverlayStatus.text = getString(
            if (overlayGranted) R.string.status_overlay_granted else R.string.status_overlay_missing
        )
        tvOverlayStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (overlayGranted) R.color.status_ok else R.color.status_warn
            )
        )

        val accessibilityEnabled = isAccessibilityServiceEnabled()
        tvAccessibilityStatus.text = getString(
            if (accessibilityEnabled) {
                R.string.status_accessibility_granted
            } else {
                R.string.status_accessibility_missing
            }
        )
        tvAccessibilityStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (accessibilityEnabled) R.color.status_ok else R.color.status_warn
            )
        )
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val manager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        val expectedComponent = "$packageName/${AutoTapAccessibilityService::class.java.name}"
        val shortComponent = "$packageName/.${AutoTapAccessibilityService::class.java.simpleName}"

        if (enabledServices.any {
                it.id == expectedComponent || it.id == shortComponent
            }
        ) {
            return true
        }

        val settingValue = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        return settingValue.split(':').any {
            it.equals(expectedComponent, ignoreCase = true) ||
                it.equals(shortComponent, ignoreCase = true)
        }
    }
}
