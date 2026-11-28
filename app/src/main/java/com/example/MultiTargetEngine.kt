package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

object MultiTargetEngine {
    val tapsPerSecond = AtomicInteger(20)
    val cycleMode = AtomicBoolean(false)
    val extraBitmaps = CopyOnWriteArrayList<Bitmap>()
    val savedPoints = CopyOnWriteArrayList<PointF>()
    private val cycleIndex = AtomicInteger(0)

    fun loadPrefs(context: Context) {
        val p = context.getSharedPreferences("vt_engine_prefs", Context.MODE_PRIVATE)
        tapsPerSecond.set(p.getInt("tps", 20).coerceIn(1, 50))
        cycleMode.set(p.getBoolean("cycle_mode", false))
    }

    fun setTps(context: Context, tps: Int) {
        val clamped = tps.coerceIn(1, 50)
        tapsPerSecond.set(clamped)
        context.getSharedPreferences("vt_engine_prefs", Context.MODE_PRIVATE)
            .edit().putInt("tps", clamped).apply()
    }

    fun setCycleMode(context: Context, enabled: Boolean) {
        cycleMode.set(enabled)
        context.getSharedPreferences("vt_engine_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("cycle_mode", enabled).apply()
    }

    fun addCurrentTarget(context: Context): Boolean {
        val bmp = TapEngineState.getTargetBitmap(context) ?: return false
        extraBitmaps.add(bmp.copy(Bitmap.Config.ARGB_8888, false))
        val cur = TapEngineState.getCurrentTarget()
        if (cur != null) {
            savedPoints.add(PointF(cur.centerX, cur.centerY))
        }
        return true
    }

    fun removeExtraAt(index: Int) {
        if (index in extraBitmaps.indices) extraBitmaps.removeAt(index)
        if (index in savedPoints.indices) savedPoints.removeAt(index)
        cycleIndex.set(0)
    }

    fun clearExtraTargets() {
        extraBitmaps.clear()
        savedPoints.clear()
        cycleIndex.set(0)
    }

    fun getNextCyclePoint(fallback: TargetCoordinates?): PointF? {
        val list = ArrayList<PointF>()
        if (fallback != null) list.add(PointF(fallback.centerX, fallback.centerY))
        list.addAll(savedPoints)
        if (list.isEmpty()) return null
        val idx = Math.abs(cycleIndex.getAndIncrement()) % list.size
        return list[idx]
    }
}
