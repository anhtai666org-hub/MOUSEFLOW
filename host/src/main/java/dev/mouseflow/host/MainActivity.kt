package dev.mouseflow.host

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class MainActivity : Activity() {
    companion object { private const val PORT = 24816 }

    private lateinit var status: TextView
    private lateinit var captureArea: TextView
    private lateinit var ipText: TextView
    @Volatile private var sharing = false
    @Volatile private var server: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var writer: PrintWriter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 20, 24, 20)
        }
        status = TextView(this).apply {
            text = "MOUSEFLOW HOST 0.2.0\nSẵn sàng."
            textSize = 18f
            gravity = Gravity.CENTER
        }
        ipText = TextView(this).apply {
            text = "IP TV Box: ${localIpAddress()}\nCổng: $PORT"
            textSize = 16f
            gravity = Gravity.CENTER
        }
        val accessibilityButton = Button(this).apply {
            text = "MỞ CÀI ĐẶT TRỢ NĂNG"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val serverButton = Button(this).apply {
            text = "BẬT KẾT NỐI WI-FI"
            setOnClickListener { startServer() }
        }
        val shareButton = Button(this).apply {
            text = "BẮT ĐẦU CHUYỂN CHUỘT"
            setOnClickListener {
                if (client?.isConnected != true) {
                    status.text = "Chưa có điện thoại kết nối. Hãy kết nối Client trước."
                } else {
                    if (!sharing) {
                        if (!HostMouseCaptureService.beginSharing()) {
                            status.text = "Chưa bật quyền Trợ năng MOUSEFLOW Host. Hãy mở Cài đặt Trợ năng và bật dịch vụ trước."
                            return@setOnClickListener
                        }
                        sharing = true
                        text = "DỪNG CHUYỂN CHUỘT"
                        status.text = "Đã bật bắt chuột toàn màn hình. Đưa chuột xuống mép dưới TV để chuyển sang điện thoại."
                    } else {
                        sharing = false
                        HostMouseCaptureService.endSharing()
                        text = "BẮT ĐẦU CHUYỂN CHUỘT"
                        status.text = "Đã dừng chia sẻ chuột."
                    }
                }
            }
        }
        captureArea = TextView(this).apply {
            text = "VÙNG ĐIỀU KHIỂN TV BOX\n\nKhi bật chuyển chuột, rê chuột trong vùng này để điều khiển điện thoại. Ứng dụng cần đang mở trên TV Box."
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(18, 18, 18, 18)
            setBackgroundColor(0xFFE4EAF2.toInt())
            isFocusable = true
            setOnCapturedPointerListener { _, event ->
                if (sharing) {
                    when (event.action) {
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.getAxisValue(MotionEvent.AXIS_RELATIVE_X)
                            val dy = event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y)
                            if (dx != 0f || dy != 0f) sendPacket("M|$dx|$dy")
                        }
                        MotionEvent.ACTION_BUTTON_PRESS -> {
                            if (event.buttonState and MotionEvent.BUTTON_PRIMARY != 0) sendPacket("C")
                        }
                        MotionEvent.ACTION_SCROLL -> {
                            val wheel = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                            if (wheel != 0f) sendPacket("S|$wheel")
                        }
                    }
                }
                true
            }
        }
        root.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(ipText)
        root.addView(accessibilityButton)
        root.addView(serverButton)
        root.addView(shareButton)
        root.addView(captureArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun localIpAddress(): String {
        return try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ip = wifi.connectionInfo.ipAddress
            if (ip == 0) "Chưa có Wi-Fi" else
                (ip and 0xff).toString() + "." +
                (ip shr 8 and 0xff) + "." +
                (ip shr 16 and 0xff) + "." +
                (ip shr 24 and 0xff)
        } catch (_: Exception) { "Không xác định" }
    }

    private fun startServer() {
        if (server != null) {
            status.text = "Máy chủ Wi-Fi đang chạy tại ${localIpAddress()}:$PORT"
            return
        }
        thread(name = "MouseFlowServer") {
            try {
                val socketServer = ServerSocket(PORT)
                server = socketServer
                runOnUiThread { status.text = "Đang chờ điện thoại tại ${localIpAddress()}:$PORT" }
                while (!socketServer.isClosed) {
                    val socket = socketServer.accept()
                    client?.close()
                    client = socket
                    writer = PrintWriter(socket.getOutputStream(), true)
                    HostMouseCaptureService.attachOutput(writer)
                    runOnUiThread { status.text = "Điện thoại đã kết nối: ${socket.inetAddress.hostAddress}" }
                    try {
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line == "RETURN") {
                                HostMouseCaptureService.hostReturned()
                                runOnUiThread {
                                    status.text = "Điện thoại đã trả quyền điều khiển về TV Box. Đưa chuột xuống mép dưới để chuyển lại."
                                }
                            }
                        }
                    } catch (_: Exception) {
                    } finally {
                        writer = null
                        HostMouseCaptureService.attachOutput(null)
                        client = null
                        runOnUiThread {
                            sharing = false
                            captureArea.releasePointerCapture()
                            status.text = "Điện thoại đã ngắt kết nối."
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Lỗi máy chủ: ${e.message}" }
            }
        }
    }

    private fun sendPacket(packet: String) {
        try { synchronized(this) { writer?.println(packet) } } catch (_: Exception) { }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && sharing) {
            sharing = false
            HostMouseCaptureService.endSharing()
            status.text = "Đã dừng chuyển chuột."
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        sharing = false
        HostMouseCaptureService.endSharing()
        try { client?.close() } catch (_: Exception) { }
        try { server?.close() } catch (_: Exception) { }
        super.onDestroy()
    }
}
