package com.example

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ScreenCaptureService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var btnToggle: Button? = null
    private var tvOverlayState: TextView? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var scanJob: Job? = null
    private var statusObserverJob: Job? = null

    private var screenWidth = 1080
    private var screenHeight = 1920
    private var screenDensity = 320

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            super.onStop()
            TapEngineState.setControllerActive(false)
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        resolveDisplayMetrics()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundWithProjectionType()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (overlayView == null) {
            showFloatingOverlay()
            observeOverlayStatus()
        }

        setupMediaProjection(resultCode, resultData)
        startFrameScanningLoop()

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        TapEngineState.setControllerActive(false)
        TapEngineState.clearDetectedTarget()

        scanJob?.cancel()
        statusObserverJob?.cancel()
        serviceScope.cancel()

        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.close()
        imageReader = null

        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null

        overlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
    }

    private fun startForegroundWithProjectionType() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun resolveDisplayMetrics() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            screenWidth = bounds.width()
            screenHeight = bounds.height()
            screenDensity = resources.displayMetrics.densityDpi
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            screenWidth = metrics.widthPixels
            screenHeight = metrics.heightPixels
            screenDensity = metrics.densityDpi
        }
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()

        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = projectionManager.getMediaProjection(resultCode, data) ?: run {
            stopSelf()
            return
        }
        mediaProjection = projection

        // Required on Android 14+ (API 34) before creating a VirtualDisplay
        projection.registerCallback(projectionCallback, mainHandler)

        val reader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2
        )
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "TargetTapScreenCapture",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )
    }

    private fun startFrameScanningLoop() {
        scanJob?.cancel()
        scanJob = serviceScope.launch {
            while (isActive) {
                if (!TapEngineState.isControllerActive.value) {
                    delay(35L)
                    continue
                }

                val targetBitmap = TapEngineState.getTargetBitmap(applicationContext)
                if (targetBitmap == null) {
                    TapEngineState.clearDetectedTarget()
                    delay(35L)
                    continue
                }

                val frameBitmap = captureLatestFrameBitmap()
                if (frameBitmap != null) {
                    try {
                        val match = TemplateMatcher.findTemplate(
                            screen = frameBitmap,
                            template = targetBitmap,
                            minConfidence = MATCH_CONFIDENCE_THRESHOLD
                        )
                        var finalMatch = match
                        if (finalMatch == null) {
                            for (extraBmp in MultiTargetEngine.extraBitmaps) {
                                val m2 = TemplateMatcher.findTemplate(frameBitmap, extraBmp)
                                if (m2 != null) { finalMatch = m2; break }
                            }
                        }
                        if (finalMatch != null) {
                            if (!LicenseManager.isActivated(this@ScreenCaptureService)) { TapEngineState.setControllerActive(false); stopSelf(); cancel(); return@launch }; TapEngineState.updateDetectedTarget(
                                centerX = finalMatch!!.centerX,
                                centerY = finalMatch!!.centerY,
                                confidence = finalMatch!!.confidence
                            )
                        } else {
                            TapEngineState.clearDetectedTarget()
                        }
                    } finally {
                        if (!frameBitmap.isRecycled) {
                            frameBitmap.recycle()
                        }
                    }
                }

                // Scan continuously without starving CPU
                delay(SCAN_INTERVAL_MS)
            }
        }
    }

    private fun captureLatestFrameBitmap(): Bitmap? {
        val reader = imageReader ?: return null
        val image: Image = reader.acquireLatestImage() ?: return null
        return try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * screenWidth
            val paddedWidth = screenWidth + rowPadding / pixelStride

            val paddedBitmap = Bitmap.createBitmap(
                paddedWidth,
                screenHeight,
                Bitmap.Config.ARGB_8888
            )
            paddedBitmap.copyPixelsFromBuffer(buffer)

            if (paddedWidth == screenWidth) {
                paddedBitmap
            } else {
                val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, screenWidth, screenHeight)
                paddedBitmap.recycle()
                cropped
            }
        } catch (_: Throwable) {
            null
        } finally {
            image.close()
        }
    }

    private fun showFloatingOverlay() {
        val themedContext = android.view.ContextThemeWrapper(this, R.style.Theme_MyApplication)
        val inflater = LayoutInflater.from(themedContext)
        val view = inflater.inflate(R.layout.overlay_controller, null)
        overlayView = view

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 48
            y = 180
        }

        val toggleButton = view.findViewById<Button>(R.id.btnOverlayToggle)
        val closeButton = view.findViewById<Button>(R.id.btnOverlayClose)
        val stateText = view.findViewById<TextView>(R.id.tvOverlayState)
        val dragHandle = view.findViewById<View>(R.id.overlayDragHandle)

        btnToggle = toggleButton
        tvOverlayState = stateText

        toggleButton.setOnClickListener {
            val nextActive = !TapEngineState.isControllerActive.value
            TapEngineState.setControllerActive(nextActive)
        }

        closeButton.setOnClickListener {
            TapEngineState.setControllerActive(false)
            stopSelf()
        }

        val dragListener = object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initialX + (event.rawX - initialTouchX).toInt()
                        params.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(view, params)
                        return true
                    }
                }
                return false
            }
        }

        dragHandle.setOnTouchListener(dragListener)
        stateText.setOnTouchListener(dragListener)

        windowManager.addView(view, params)
        updateToggleUi(TapEngineState.isControllerActive.value)
    }

    private fun observeOverlayStatus() {
        statusObserverJob?.cancel()
        statusObserverJob = serviceScope.launch(Dispatchers.Main) {
            launch {
                TapEngineState.isControllerActive.collectLatest { active ->
                    updateToggleUi(active)
                }
            }
            launch {
                TapEngineState.statusText.collectLatest { status ->
                    tvOverlayState?.text = status
                }
            }
        }
    }

    private fun updateToggleUi(active: Boolean) {
        val button = btnToggle ?: return
        if (active) {
            button.text = getString(R.string.overlay_stop)
            button.backgroundTintList =
                ContextCompat.getColorStateList(this, R.color.status_stop)
        } else {
            button.text = getString(R.string.overlay_start)
            button.backgroundTintList =
                ContextCompat.getColorStateList(this, R.color.status_ok)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val CHANNEL_ID = "target_tap_capture_channel"
        private const val NOTIFICATION_ID = 1001
        private const val SCAN_INTERVAL_MS = 40L
        private const val MATCH_CONFIDENCE_THRESHOLD = 0.85f
    }
}
