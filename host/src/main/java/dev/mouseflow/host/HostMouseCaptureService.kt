package dev.mouseflow.host

import android.accessibilityservice.AccessibilityService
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
        fun hostReturned() { instance?.restoreEdgeTrigger() }
        fun attachOutput(writer: PrintWriter?) { instance?.output = writer }
    }

    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var captureView: CaptureView? = null
    private var captureParams: WindowManager.LayoutParams? = null
    private var phoneActive = false
    private var edgeArmed = true
    private var lastX = Float.NaN
    private var lastY = Float.NaN
    private var screenWidth = 0
    private var screenHeight = 0
    private var edgeHeight = 8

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
        edgeHeight = (8f * resources.displayMetrics.density).toInt().coerceAtLeast(4)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            edgeHeight,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            y = (screenHeight - edgeHeight).coerceAtLeast(0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
            }
        }
        return try {
            manager.addView(view, params)
            captureView = view
            captureParams = params
            captureEnabled = true
            phoneActive = false
            edgeArmed = true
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
        captureParams = null
    }

    private fun expandToFullScreen() {
        val params = captureParams ?: return
        params.width = WindowManager.LayoutParams.MATCH_PARENT
        params.height = WindowManager.LayoutParams.MATCH_PARENT
        params.x = 0
        params.y = 0
        try { captureView?.let { wm?.updateViewLayout(it, params) } } catch (_: Exception) { }
    }

    private fun restoreEdgeTrigger() {
        phoneActive = false
        edgeArmed = false
        lastX = Float.NaN
        lastY = Float.NaN
        val params = captureParams ?: return
        params.width = WindowManager.LayoutParams.MATCH_PARENT
        params.height = edgeHeight
        params.x = 0
        params.y = (screenHeight - edgeHeight).coerceAtLeast(0)
        try { captureView?.let { wm?.updateViewLayout(it, params) } } catch (_: Exception) { }
    }

    private fun onMouseEvent(event: MotionEvent) {
        if (!captureEnabled || !event.isFromSource(InputDevice.SOURCE_MOUSE)) return
        val x = event.rawX.coerceIn(0f, (screenWidth - 1).coerceAtLeast(0).toFloat())
        val y = event.rawY.coerceIn(0f, (screenHeight - 1).coerceAtLeast(0).toFloat())

        if (!phoneActive) {
            if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) edgeArmed = true
            if (edgeArmed && (event.actionMasked == MotionEvent.ACTION_HOVER_ENTER ||
                    event.actionMasked == MotionEvent.ACTION_HOVER_MOVE) &&
                y >= screenHeight - edgeHeight - 1f) {
                edgeArmed = false
                phoneActive = true
                lastX = x
                lastY = y
                expandToFullScreen()
                send("HANDOFF")
            }
            return
        }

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

            }
            MotionEvent.ACTION_SCROLL -> {
                val amount = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                send("S|$amount")
            }
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_BUTTON_PRESS -> {
                val button = when {
                    event.buttonState and MotionEvent.BUTTON_PRIMARY != 0 -> 1
                    event.buttonState and MotionEvent.BUTTON_SECONDARY != 0 -> 2
                    event.buttonState and MotionEvent.BUTTON_TERTIARY != 0 -> 3
                    else -> 1
                }
                send("B|$button")
            }
        }
    }

    private fun send(message: String) {
        try { synchronized(this) { output?.println(message) } } catch (_: Exception) { }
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
        // Mouse hover events are dispatched through onHoverEvent on Android Views.
        // Handling them here is essential for the bottom-edge handoff trigger.
        override fun onHoverEvent(event: MotionEvent): Boolean {
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                onMouseEvent(event)
                return true
            }
            return super.onHoverEvent(event)
        }

        // Keep generic motion handling for wheel/scroll and device-specific mouse events.
        override fun onGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.isFromSource(InputDevice.SOURCE_MOUSE) &&
                event.actionMasked == MotionEvent.ACTION_SCROLL) {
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
