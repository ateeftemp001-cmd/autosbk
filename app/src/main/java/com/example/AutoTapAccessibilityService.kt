package com.example

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AutoTapAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var tapLoopJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        TapEngineState.setAccessibilityConnected(true)
        startTapLoop()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen analysis is driven by ScreenCaptureService via MediaProjection.
    }

    override fun onInterrupt() {
        TapEngineState.setControllerActive(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        tapLoopJob?.cancel()
        serviceScope.cancel()
        TapEngineState.setAccessibilityConnected(false)
    }

    private fun startTapLoop() {
        tapLoopJob?.cancel()
        tapLoopJob = serviceScope.launch {
            while (isActive) {
                val tickStartNs = System.nanoTime()

                if (TapEngineState.isControllerActive.value) {
                    val target = TapEngineState.getCurrentTarget()
                    if (target != null && isTargetFresh(target)) {
                        dispatchSingleTap(target.centerX, target.centerY)
                    }
                }

                // Maintain 20 taps per second (50ms interval)
                val elapsedMs = (System.nanoTime() - tickStartNs) / 1_000_000L
                val dynamicInterval = (1000L / MultiTargetEngine.tapsPerSecond.get().coerceIn(1, 50)).coerceAtLeast(15L)
                val remainingMs = (dynamicInterval - elapsedMs).coerceAtLeast(1L)
                delay(remainingMs)
            }
        }
    }

    private fun isTargetFresh(target: TargetCoordinates): Boolean {
        return System.currentTimeMillis() - target.updatedAtMs <= TARGET_STALE_TIMEOUT_MS
    }

    private fun dispatchSingleTap(x: Float, y: Float) {
        if (!LicenseManager.isActivated(this)) { TapEngineState.setControllerActive(false); return }
        if (x < 0f || y < 0f) return
        val path = Path().apply {
            moveTo(x, y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, TAP_STROKE_DURATION_MS)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()
        dispatchGesture(gesture, null, null)
    }

    companion object {
        // 50ms interval = 20 taps per second
        private const val TAP_INTERVAL_MS = 50L
        // Short 15ms stroke duration so consecutive 50ms taps never overlap
        private const val TAP_STROKE_DURATION_MS = 15L
        // Safety guard if frame scanning stalls briefly
        private const val TARGET_STALE_TIMEOUT_MS = 1500L
    }
}
