package dev.mouseflow.host

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executor

class MainActivity : Activity() {
    private var hid: BluetoothHidDevice? = null
    private var target: BluetoothDevice? = null
    private lateinit var status: TextView
    private lateinit var addressInput: EditText
    private lateinit var captureArea: TextView
    private var sharing = false
    private val mainExecutor = Executor { command -> runOnUiThread(command) }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            runOnUiThread {
                status.text = if (registered) "HID đã đăng ký. Hãy ghép đôi điện thoại trong Bluetooth." else "HID chưa đăng ký."
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            runOnUiThread {
                status.text = when (state) {
                    BluetoothProfile.STATE_CONNECTED -> "Đã kết nối HID: ${device.address}"
                    BluetoothProfile.STATE_CONNECTING -> "Đang kết nối HID..."
                    BluetoothProfile.STATE_DISCONNECTED -> "Đã ngắt kết nối HID."
                    else -> "Trạng thái Bluetooth: $state"
                }
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hid = proxy as BluetoothHidDevice
            val descriptor = byteArrayOf(
                0x05, 0x01, 0x09, 0x02, 0xA1.toByte(), 0x01, 0x09, 0x01,
                0xA1.toByte(), 0x00, 0x05, 0x09, 0x19, 0x01, 0x29, 0x03,
                0x15, 0x00, 0x25, 0x01, 0x95.toByte(), 0x03, 0x75, 0x01,
                0x81.toByte(), 0x02, 0x95.toByte(), 0x01, 0x75, 0x05,
                0x81.toByte(), 0x01, 0x05, 0x01, 0x09, 0x30, 0x09, 0x31,
                0x09, 0x38, 0x15, 0x81.toByte(), 0x25, 0x7F, 0x75, 0x08,
                0x95.toByte(), 0x03, 0x81.toByte(), 0x06, 0xC0.toByte(), 0xC0.toByte()
            )
            val settings = BluetoothHidDeviceAppSdpSettings(
                "MOUSEFLOW", "Cross-device mouse bridge", "MOUSEFLOW",
                BluetoothHidDevice.SUBCLASS1_COMBO, descriptor
            )
            val accepted = hid?.registerApp(settings, null, null, mainExecutor, callback) ?: false
            status.text = if (accepted) "Đang đăng ký Bluetooth HID..." else "Firmware không nhận đăng ký HID."
        }

        override fun onServiceDisconnected(profile: Int) {
            hid = null
            status.text = "Bluetooth HID đã ngắt."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 20, 24, 20)
        }
        status = TextView(this).apply {
            text = "MOUSEFLOW HOST 0.1.0\nĐang kiểm tra Bluetooth..."
            textSize = 18f
            gravity = Gravity.CENTER
        }
        addressInput = EditText(this).apply {
            hint = "Địa chỉ Bluetooth của điện thoại"
            setSingleLine(true)
        }
        val connectButton = Button(this).apply {
            text = "Kết nối điện thoại đã ghép đôi"
            setOnClickListener { connectTarget() }
        }
        val shareButton = Button(this).apply {
            text = "Bật / tắt chuyển chuột"
            setOnClickListener {
                sharing = !sharing
                if (sharing) {
                    captureArea.requestPointerCapture()
                    status.text = "ĐANG CHIA SẺ: di chuyển chuột trong vùng thử nghiệm."
                } else {
                    captureArea.releasePointerCapture()
                    status.text = "Đã tắt chia sẻ chuột."
                }
            }
        }
        captureArea = TextView(this).apply {
            text = "VÙNG THỬ CHUỘT\nBật chia sẻ rồi di chuyển chuột tại đây."
            textSize = 16f
            gravity = Gravity.CENTER
            setBackgroundColor(0xFFE4EAF2.toInt())
            isFocusable = true
            setOnCapturedPointerListener { _, event ->
                if (sharing) {
                    when (event.action) {
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.getAxisValue(MotionEvent.AXIS_RELATIVE_X).toInt()
                            val dy = event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y).toInt()
                            val wheel = event.getAxisValue(MotionEvent.AXIS_VSCROLL).toInt()
                            sendMouseReport(event.buttonState, dx, dy, wheel)
                        }
                        MotionEvent.ACTION_BUTTON_PRESS,
                        MotionEvent.ACTION_BUTTON_RELEASE,
                        MotionEvent.ACTION_SCROLL -> {
                            val wheel = if (event.action == MotionEvent.ACTION_SCROLL)
                                event.getAxisValue(MotionEvent.AXIS_VSCROLL).toInt() else 0
                            sendMouseReport(event.buttonState, 0, 0, wheel)
                        }
                    }
                }
                true
            }
        }
        root.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(addressInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(connectButton)
        root.addView(shareButton)
        root.addView(captureArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            status.text = "Thiết bị không có Bluetooth."
        } else {
            adapter.getProfileProxy(this, profileListener, BluetoothProfile.HID_DEVICE)
        }
    }

    private fun connectTarget() {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
        val address = addressInput.text.toString().trim()
        try {
            target = adapter.getRemoteDevice(address)
            val accepted = target?.let { hid?.connect(it) } ?: false
            status.text = if (accepted) "Đã gửi yêu cầu kết nối tới $address" else "Không kết nối được. Kiểm tra ghép đôi và hỗ trợ HID."
        } catch (_: IllegalArgumentException) {
            Toast.makeText(this, "Địa chỉ Bluetooth không hợp lệ.", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            status.text = "Thiếu quyền Bluetooth."
        }
    }

    private fun sendMouseReport(buttonState: Int, dx: Int, dy: Int, wheel: Int) {
        val device = target ?: return
        val service = hid ?: return
        val buttons = (if (buttonState and MotionEvent.BUTTON_PRIMARY != 0) 1 else 0) or
            (if (buttonState and MotionEvent.BUTTON_SECONDARY != 0) 2 else 0) or
            (if (buttonState and MotionEvent.BUTTON_TERTIARY != 0) 4 else 0)
        val report = byteArrayOf(
            buttons.toByte(), dx.coerceIn(-127, 127).toByte(),
            dy.coerceIn(-127, 127).toByte(), wheel.coerceIn(-127, 127).toByte()
        )
        try {
            service.sendReport(device, 0, report)
        } catch (_: SecurityException) {
            runOnUiThread { status.text = "Không có quyền gửi báo cáo HID." }
        }
    }

    override fun onDestroy() {
        try {
            hid?.unregisterApp()
            val adapter = BluetoothAdapter.getDefaultAdapter()
            val profile = hid
            if (adapter != null && profile != null) adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, profile)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
