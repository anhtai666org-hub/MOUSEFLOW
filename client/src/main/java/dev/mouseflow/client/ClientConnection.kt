package dev.mouseflow.client

import java.io.PrintWriter

object ClientConnection {
    @Volatile private var writer: PrintWriter? = null
    fun attach(output: PrintWriter?) { writer = output }
    fun send(message: String) {
        try { synchronized(this) { writer?.println(message) } } catch (_: Exception) { }
    }
}