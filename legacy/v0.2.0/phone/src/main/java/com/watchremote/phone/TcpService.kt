package com.watchremote.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

/**
 * 前台 TCP 服务：监听固定端口，接收手表的控制命令，
 * 转发给 [GestureService] 执行，并把响应回传给手表。
 *
 * 稳定性：监听线程意外退出后自动重启（自愈）；事件写入环形日志供诊断。
 */
class TcpService : Service() {

    companion object {
        const val PORT = 8555
        private const val NOTIF_ID = 1001
        private const val CHANNEL_ID = "watch_remote_tcp"
        private const val MAX_LOG = 40

        /** 状态监听（MainActivity 用于刷新 UI，回调在主线程） */
        @Volatile
        var statusListener: ((String) -> Unit)? = null

        @Volatile
        var isRunning = false

        /** 当前前台应用包名（由 GestureService 识别，推送给手表） */
        @Volatile
        var currentApp: String? = null

        /** 已连接手表的输出流（用于主动推送） */
        private val clientWriters: MutableList<BufferedWriter> = Collections.synchronizedList(mutableListOf())

        /** 前台应用变化时调用：记录并推送给所有已连接的手表 */
        fun notifyAppChanged(pkg: String?) {
            if (pkg == currentApp) return
            currentApp = pkg
            pushApp()
        }

        private fun pushApp() {
            val msg = "APP:${currentApp ?: "unknown"}"
            synchronized(clientWriters) {
                val it = clientWriters.iterator()
                while (it.hasNext()) {
                    val w = it.next()
                    try {
                        w.write(msg + "\n")
                        w.flush()
                    } catch (e: Exception) {
                        it.remove()
                    }
                }
            }
        }

        // ---------------- 事件日志 ----------------
        private val logList: MutableList<String> = Collections.synchronizedList(mutableListOf())

        fun log(message: String) {
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            logList.add("$time  $message")
            if (logList.size > MAX_LOG) logList.removeAt(0)
        }

        fun logSnapshot(): List<String> = synchronized(logList) { ArrayList(logList) }

        fun clearLog() {
            synchronized(logList) { logList.clear() }
            log("日志已清空")
        }
    }

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    /** 服务是否被主动停止（停止后不再自愈） */
    @Volatile
    private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopping = false
        startForeground(NOTIF_ID, buildNotification())
        startServer()
        return START_STICKY
    }

    private fun startServer() {
        if (isRunning) return
        isRunning = true
        log("服务启动，端口 $PORT")
        postStatus("服务已启动，端口 $PORT")
        acceptThread = Thread({
            try {
                val server = ServerSocket(PORT)
                serverSocket = server
                while (!Thread.currentThread().isInterrupted) {
                    val socket = try {
                        server.accept()
                    } catch (e: Exception) {
                        break // 服务关闭
                    }
                    handleClient(socket)
                }
            } catch (e: Exception) {
                log("服务异常：${e.message}")
                postStatus("服务异常：${e.message}")
            } finally {
                isRunning = false
                // 自愈：非主动停止时 2 秒后重新监听
                if (!stopping) {
                    log("服务异常退出，2 秒后自动重启")
                    Thread.sleep(2000)
                    if (!stopping) startServer()
                }
            }
        }, "tcp-accept").apply { start() }
    }

    private fun handleClient(socket: Socket) {
        Thread({
            var writer: BufferedWriter? = null
            try {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val w = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
                writer = w
                clientWriters.add(w)
                log("手表已连接")
                postStatus("手表已连接")
                // 连接后立即告知当前前台应用
                runCatching {
                    w.write("APP:${currentApp ?: "unknown"}\n")
                    w.flush()
                }
                while (true) {
                    val line = reader.readLine() ?: break
                    log("收到命令：$line")
                    // GET_APP 查询当前前台应用（不经过手势服务）
                    if (line.trim().equals("GET_APP", ignoreCase = true)) {
                        w.write("APP:${currentApp ?: "unknown"}\n")
                        w.flush()
                        continue
                    }
                    // 双模式：Shizuku 优先（input 注入，无需无障碍），失败/不可用回退无障碍手势
                    val resp = if (ShizukuController.isAvailable()) {
                        ShizukuController.execute(line)
                            ?: GestureService.instance?.execute(line)
                            ?: Protocol.ERR_PREFIX + "shizuku-and-accessibility-unavailable"
                    } else {
                        GestureService.instance?.execute(line)
                            ?: Protocol.ERR_PREFIX + "accessibility-not-enabled"
                    }
                    w.write(resp + "\n")
                    w.flush()
                    log("返回响应：$resp")
                }
            } catch (e: Exception) {
                log("连接异常：${e.message ?: e.javaClass.simpleName}")
            } finally {
                writer?.let { clientWriters.remove(it) }
                log("手表连接断开")
                postStatus("服务已启动，端口 $PORT")
                runCatching { socket.close() }
            }
        }, "tcp-client").start()
    }

    override fun onDestroy() {
        stopping = true
        isRunning = false
        acceptThread?.interrupt()
        runCatching { serverSocket?.close() }
        log("服务停止")
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    // ---------------- 通知 ----------------

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "TCP 服务",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "手表遥控 TCP 服务运行中" }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("手表遥控服务运行中")
            .setContentText("端口 $PORT，等待手表连接")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun postStatus(msg: String) {
        statusListener?.let { l ->
            val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
            mainHandler.post { l(msg) }
        }
    }
}
