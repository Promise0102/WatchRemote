package com.watchremote.watch

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * TCP 客户端：连接手机端 TcpService。
 *
 * 设计要点：
 *  - 独立读线程持续读取手机端响应（不阻塞 UI，也不阻塞命令发送）；
 *  - 空闲时用 PING 心跳保活（防止 WiFi 链路被系统休眠/空闲策略断开）；
 *  - 连接断开（读线程检测到 EOF/异常）通过 [onDisconnected] 回调通知上层；
 *  - [send] 只负责写入，是否执行成功由 [onResponse] 异步回调反馈。
 */
class TcpClient(private val port: Int = 8555) {

    companion object {
        /** 读超时：超过该时长没有收到任何数据就发一次心跳探测 */
        private const val READ_TIMEOUT_MS = 10_000
    }

    /** 收到手机端一行响应（如 OK / PONG / ERR:...），在读线程回调 */
    @Volatile
    var onResponse: ((String) -> Unit)? = null

    /** 连接非主动断开时回调（读线程检测到），可用于自动重连 */
    @Volatile
    var onDisconnected: (() -> Unit)? = null

    @Volatile
    var isConnected = false
        private set

    private var socket: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: PrintWriter? = null
    private var readThread: Thread? = null
    private var manualClose = false
    private val lock = Any()

    /** 连接手机，超时 5 秒 */
    fun connect(host: String): Boolean = synchronized(lock) {
        disconnectLocked()
        try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), 5000)
            s.soTimeout = READ_TIMEOUT_MS
            socket = s
            reader = s.getInputStream().bufferedReader()
            writer = PrintWriter(s.getOutputStream(), true)
            isConnected = true
            manualClose = false
            startReadThreadLocked()
            true
        } catch (e: Exception) {
            isConnected = false
            runCatching { socket?.close() }
            socket = null
            false
        }
    }

    /**
     * 发送一条命令，立即返回（不等待响应）。
     * @return true 表示命令已写入；false 表示连接不可用
     */
    fun send(cmd: String): Boolean = synchronized(lock) {
        if (!isConnected) return false
        return try {
            writer?.println(cmd)
            true
        } catch (e: Exception) {
            isConnected = false
            false
        }
    }

    fun disconnect() {
        synchronized(lock) { disconnectLocked() }
    }

    /** 主动断开：不触发 onDisconnected 回调 */
    private fun disconnectLocked() {
        manualClose = true
        isConnected = false
        runCatching { socket?.close() }
        socket = null
        reader = null
        writer = null
    }

    private fun startReadThreadLocked() {
        val r = reader ?: return
        readThread = Thread({
            try {
                while (isConnected) {
                    val line = try {
                        r.readLine()
                    } catch (e: SocketTimeoutException) {
                        // 空闲超时：发心跳保活，失败则退出循环（连接已死）
                        if (!ping()) break
                        continue
                    } catch (e: Exception) {
                        break
                    }
                    if (line == null) break // 对端关闭连接
                    onResponse?.invoke(line)
                }
            } finally {
                val wasManual = synchronized(lock) {
                    manualClose
                }
                synchronized(lock) {
                    isConnected = false
                }
                if (!wasManual) {
                    onDisconnected?.invoke()
                }
            }
        }, "tcp-read").apply { start() }
    }

    /** 发送 PING 心跳，失败表示连接已死 */
    private fun ping(): Boolean = synchronized(lock) {
        if (!isConnected) return false
        return try {
            writer?.println("PING")
            true
        } catch (e: Exception) {
            isConnected = false
            false
        }
    }
}
