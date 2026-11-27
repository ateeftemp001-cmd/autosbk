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
