package dev.mouseflow.host

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.io.PrintWriter
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * API 24-33 mouse capture path adapted from OpenMouse's documented legacy
 * touchable-accessibility-overlay approach. The overlay exists only while
 * MOUSEFLOW sharing is enabled.
 */
class HostMouseCaptureService : AccessibilityService() {
    companion object {
        @Volatile private var instance: HostMouseCaptureService? = null
        fun beginSharing(): Boolean = instance?.enableCapture() ?: false
        fun endSharing() { instance?.disableCapture() }
        fun hostReturned() { instance?.phoneActive = false }
        fun attachOutput(writer: PrintWriter?) { instance?.output = writer }
    }

    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var captureView: CaptureView? = null
    private var phoneActive = false
    private var lastX = Float.NaN
    private var lastY = Float.NaN
    private var screenWidth = 0
    private var screenHeight = 0

    @Volatile private var output: PrintWriter? = null
    @Volatile private var captureEnabled = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    fun attachClient(writer: PrintWriter?) { output = writer }

    private fun enableCapture(): Boolean {
        if (captureEnabled) return true
        val manager = wm ?: return false
        val metrics = resources.displayMetrics
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        val view = CaptureView()
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
            }
        }
        return try {
            manager.addView(view, params)
            captureView = view
            captureEnabled = true
            phoneActive = false
            lastX = Float.NaN
            lastY = Float.NaN
            true
        } catch (_: Exception) {
            captureView = null
            captureEnabled = false
            false
        }
    }

    private fun disableCapture() {
        captureEnabled = false
        phoneActive = false
        lastX = Float.NaN
        lastY = Float.NaN
        try { captureView?.let { wm?.removeView(it) } } catch (_: Exception) { }
        captureView = null
    }

    private fun onMouseEvent(event: MotionEvent) {
        if (!captureEnabled || !event.isFromSource(InputDevice.SOURCE_MOUSE)) return
        val x = event.rawX.coerceIn(0f, (screenWidth - 1).coerceAtLeast(0).toFloat())
        val y = event.rawY.coerceIn(0f, (screenHeight - 1).coerceAtLeast(0).toFloat())

        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE,
            MotionEvent.ACTION_MOVE -> {
                if (lastX.isNaN() || lastY.isNaN()) {
                    lastX = x; lastY = y
                } else {
                    val dx = x - lastX
                    val dy = y - lastY
                    if (phoneActive && (abs(dx) > 0.01f || abs(dy) > 0.01f)) {
                        send("M|$dx|$dy")
                    }
                    lastX = x; lastY = y
                }
                if (!phoneActive && y >= screenHeight - 3f) {
                    phoneActive = true
                    send("HANDOFF")
                    lastX = x; lastY = y
                }
            }
            MotionEvent.ACTION_SCROLL -> {
                val amount = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (phoneActive) send("S|$amount")
                else if (amount != 0f) dispatchScroll(x, y, amount)
            }
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_BUTTON_PRESS -> {
                val button = when {
                    event.buttonState and MotionEvent.BUTTON_PRIMARY != 0 -> 1
                    event.buttonState and MotionEvent.BUTTON_SECONDARY != 0 -> 2
                    event.buttonState and MotionEvent.BUTTON_TERTIARY != 0 -> 3
                    else -> 1
                }
                if (phoneActive) send("B|$button")
                else if (button == 1) dispatchTap(x, y)
                else dispatchLongPress(x, y)
            }
        }
    }

    private fun send(message: String) {
        try { synchronized(this) { output?.println(message) } } catch (_: Exception) { }
    }

    private fun dispatchTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        dispatchGesture(gesture, null, main)
    }

    private fun dispatchLongPress(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 650))
            .build()
        dispatchGesture(gesture, null, main)
    }

    private fun dispatchScroll(x: Float, y: Float, amount: Float) {
        val distance = if (amount > 0) -140f else 140f
        val path = Path().apply { moveTo(x, y); lineTo(x, y + distance) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 220))
            .build()
        dispatchGesture(gesture, null, main)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }

    override fun onDestroy() {
        disableCapture()
        output = null
        instance = null
        super.onDestroy()
    }

    private inner class CaptureView : View(this@HostMouseCaptureService) {
        init { isFocusable = false; isClickable = false }
        override fun onGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                onMouseEvent(event)
                return true
            }
            return super.onGenericMotionEvent(event)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                onMouseEvent(event)
                return true
            }
            return false
        }
    }
}
