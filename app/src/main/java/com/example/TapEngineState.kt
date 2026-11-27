package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicReference

data class TargetCoordinates(
    val centerX: Float,
    val centerY: Float,
    val confidence: Float,
    val updatedAtMs: Long
)

object TapEngineState {

    private const val TEMPLATE_FILE_NAME = "target_template.png"

    private val targetBitmapRef = AtomicReference<Bitmap?>(null)
    private val targetCoordinatesRef = AtomicReference<TargetCoordinates?>(null)

    private val _isControllerActive = MutableStateFlow(false)
    val isControllerActive: StateFlow<Boolean> = _isControllerActive.asStateFlow()

    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    private val _statusText = MutableStateFlow("Idle")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    fun setTargetBitmap(context: Context, bitmap: Bitmap) {
        val softwareBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        targetBitmapRef.set(softwareBitmap)
        saveBitmapToInternalStorage(context.applicationContext, softwareBitmap)
    }

    fun getTargetBitmap(context: Context): Bitmap? {
        targetBitmapRef.get()?.let { existing ->
            if (!existing.isRecycled) return existing
        }
        val loaded = loadBitmapFromInternalStorage(context.applicationContext)
        if (loaded != null) {
            targetBitmapRef.set(loaded)
        }
        return loaded
    }

    fun setControllerActive(active: Boolean) {
        _isControllerActive.value = active
        if (!active) {
            targetCoordinatesRef.set(null)
            _statusText.value = "Paused"
        } else {
            _statusText.value = "Scanning..."
        }
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _isAccessibilityConnected.value = connected
    }

    fun updateDetectedTarget(centerX: Float, centerY: Float, confidence: Float) {
        targetCoordinatesRef.set(
            TargetCoordinates(
                centerX = centerX,
                centerY = centerY,
                confidence = confidence,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        _statusText.value = "Tapping (${centerX.toInt()}, ${centerY.toInt()})"
    }

    fun clearDetectedTarget() {
        targetCoordinatesRef.set(null)
        if (_isControllerActive.value) {
            _statusText.value = "Scanning..."
        }
    }

    fun getCurrentTarget(): TargetCoordinates? = targetCoordinatesRef.get()

    private fun saveBitmapToInternalStorage(context: Context, bitmap: Bitmap) {
        runCatching {
            val file = File(context.filesDir, TEMPLATE_FILE_NAME)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
    }

    private fun loadBitmapFromInternalStorage(context: Context): Bitmap? {
        val file = File(context.filesDir, TEMPLATE_FILE_NAME)
        if (!file.exists()) return null
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }
}
