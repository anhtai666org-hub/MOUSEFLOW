package dev.mouseflow.client

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
        }
        root.addView(TextView(this).apply {
            text = "MOUSEFLOW CLIENT 0.1.0"
            textSize = 22f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "\nBƯỚC THỬ NGHIỆM\n\n1. Mở cài đặt Bluetooth trên điện thoại.\n2. Ghép đôi với MOUSEFLOW từ TV Box nếu thiết bị xuất hiện.\n3. Nhập địa chỉ Bluetooth của điện thoại vào MOUSEFLOW Host.\n\nĐây là ứng dụng hướng dẫn ban đầu. Con trỏ hệ thống được nhận qua kết nối Bluetooth HID, không phải con trỏ vẽ bên trong ứng dụng."
            textSize = 16f
            gravity = Gravity.CENTER
        })
        setContentView(root)
    }
}
