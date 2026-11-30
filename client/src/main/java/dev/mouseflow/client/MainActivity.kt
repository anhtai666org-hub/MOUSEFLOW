package dev.mouseflow.client

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var address: EditText
    @Volatile private var socket: Socket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(26, 26, 26, 26)
        }
        root.addView(TextView(this).apply {
            text = "MOUSEFLOW CLIENT 0.2.0"
            textSize = 23f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "\nKết nối điện thoại với TV Box qua cùng mạng Wi-Fi. Bật quyền Trợ năng để hiển thị con trỏ và thực hiện thao tác chạm."
            textSize = 15f
            gravity = Gravity.CENTER
        })
        address = EditText(this).apply {
            hint = "Địa chỉ IP của TV Box (ví dụ 192.168.1.20)"
            setSingleLine(true)
            inputType = 0x00001001
        }
        val accessibilityButton = Button(this).apply {
            text = "MỞ CÀI ĐẶT TRỢ NĂNG"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val connectButton = Button(this).apply {
            text = "KẾT NỐI MOUSEFLOW HOST"
            setOnClickListener { connectToHost() }
        }
        status = TextView(this).apply {
            text = "\nTrạng thái: Chưa kết nối.\n"
            textSize = 16f
            gravity = Gravity.CENTER
        }
        root.addView(address, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(accessibilityButton)
        root.addView(connectButton)
        root.addView(status)
        setContentView(root)
    }

    private fun connectToHost() {
        val host = address.text.toString().trim()
        if (host.isBlank()) {
            status.text = "Hãy nhập IP hiển thị trên TV Box."
            return
        }
        status.text = "Đang kết nối..."
        thread(name = "MouseFlowClient") {
            try {
                val connection = Socket()
                connection.connect(InetSocketAddress(host, 24816), 5000)
                socket = connection
                ClientConnection.attach(PrintWriter(connection.getOutputStream(), true))
                runOnUiThread { status.text = "Đã kết nối! Bật Host chuyển chuột. Giữ ứng dụng này chạy nền." }
                val reader = BufferedReader(InputStreamReader(connection.getInputStream()))
                while (true) {
                    val line = reader.readLine() ?: break
                    MouseAccessibilityService.active?.processPacket(line)
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Kết nối lỗi: ${e.message}" }
            } finally {
                ClientConnection.attach(null)
                try { socket?.close() } catch (_: Exception) { }
                socket = null
                runOnUiThread {
                    if (!isFinishing) status.text = "Đã ngắt kết nối."
                }
            }
        }
    }

    override fun onDestroy() {
        try { socket?.close() } catch (_: Exception) { }
        ClientConnection.attach(null)
        super.onDestroy()
    }
}
