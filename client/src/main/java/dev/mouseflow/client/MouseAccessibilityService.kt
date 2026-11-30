package dev.mouseflow.client

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlin.math.roundToInt

class MouseAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var active: MouseAccessibilityService? = null
        fun sendReturn() { active?.returnToHost() }
    }

    private lateinit var windowManager: WindowManager
    private var pointer: PointerView? = null
    private lateinit var params: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var px = 0f
    private var py = 0f
    private var returned = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        px = metrics.widthPixels / 2f
        py = metrics.heightPixels / 2f
        pointer = PointerView()
        params = WindowManager.LayoutParams(
            34, 34,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = px.roundToInt()
            y = py.roundToInt()
        }
        try { windowManager.addView(pointer, params) } catch (_: Exception) { }
    }

    fun processPacket(packet: String) {
        handler.post {
            when {
                packet.startsWith("M|") -> {
                    val parts = packet.split("|")
                    if (parts.size >= 3) {
                        val dx = parts[1].toFloatOrNull() ?: 0f
                        val dy = parts[2].toFloatOrNull() ?: 0f
                        movePointer(dx, dy)
                    }
                }
                packet == "C" -> clickAtPointer()
                packet.startsWith("S|") -> {
                    val amount = packet.substringAfter("|").toFloatOrNull() ?: 0f
                    scrollAtPointer(amount)
                }
            }
        }
    }

    private fun movePointer(dx: Float, dy: Float) {
        val metrics = resources.displayMetrics
        px = (px + dx).coerceIn(0f, (metrics.widthPixels - 34).toFloat())
        py = (py + dy).coerceIn(0f, (metrics.heightPixels - 34).toFloat())
        if (px <= 1f && !returned) {
            returned = true
            returnToHost()
            return
        }
        if (px > 40f) returned = false
        params.x = px.roundToInt()
        params.y = py.roundToInt()
        try { pointer?.let { windowManager.updateViewLayout(it, params) } } catch (_: Exception) { }
    }

    private fun clickAtPointer() {
        val path = Path().apply { moveTo(px + 17f, py + 17f) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun scrollAtPointer(amount: Float) {
        val path = Path().apply {
            moveTo(px + 17f, py + 17f)
            lineTo(px + 17f, py + 17f - if (amount > 0) 130f else -130f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 220))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun returnToHost() {
        if (returned) return
        returned = true
        ClientConnection.send("RETURN")
        handler.post {
            px = resources.displayMetrics.widthPixels - 45f
            params.x = px.roundToInt()
            try { pointer?.let { windowManager.updateViewLayout(it, params) } } catch (_: Exception) { }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }

    override fun onInterrupt() { }

    override fun onDestroy() {
        active = null
        try { pointer?.let { windowManager.removeView(it) } } catch (_: Exception) { }
        pointer = null
        super.onDestroy()
    }

    private inner class PointerView : View(this@MouseAccessibilityService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1976D2.toInt()
            style = Paint.Style.FILL
        }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawCircle(width / 2f, height / 2f, 12f, paint)
            canvas.drawCircle(width / 2f, height / 2f, 12f, border)
        }
    }
}
