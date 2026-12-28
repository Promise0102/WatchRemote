package com.watchremote.phone

import android.Manifest
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rikka.shizuku.Shizuku
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 手机被控端主界面（Miuix / MIUI 风格 Compose UI）。
 * 显示本机 IP、TCP 服务状态，提供启动/停止服务、无障碍入口、日志查看。
 */
class MainActivity : ComponentActivity() {

    companion object {
        val COLOR_BG = Color(0xFFF2F3F7)           // 浅灰蓝背景（Miuix 浅色风格）
        val COLOR_CARD = Color.White
        val COLOR_TEXT = Color(0xFF1A1A1A)
        val COLOR_SUB = Color(0xFF8A8A8E)
        val COLOR_PRIMARY = Color(0xFF1E6FE0)
        val COLOR_GREEN = Color(0xFF4CAF50)
        val COLOR_RED = Color(0xFFE57373)
    }

    private val ipState = mutableStateOf("本机 IP：获取中…")
    private val statusState = mutableStateOf("服务未启动")
    private val runningState = mutableStateOf(false)
    private val accessibilityState = mutableStateOf("无障碍服务：未开启")
    private val shizukuState = mutableStateOf("手势通道：Shizuku 未授权（点击下方按钮授权）")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android 13+ 通知权限（前台服务通知可见）
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        setContent {
            MiuixTheme {
                PhoneScreen(
                    ip = ipState.value,
                    status = statusState.value,
                    running = runningState.value,
                    accessibility = accessibilityState.value,
                    shizuku = shizukuState.value,
                    onStart = {
                        startService(Intent(this, TcpService::class.java))
                        refreshStatus()
                    },
                    onStop = {
                        stopService(Intent(this, TcpService::class.java))
                        statusState.value = "服务已停止"
                        runningState.value = false
                    },
                    onAccessibility = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onShizuku = {
                        ShizukuController.requestPermission()
                    },
                    onLog = { showLogDialog() }
                )
            }
        }

        ShizukuController.init(this)
        // Shizuku 授权结果回调，刷新状态
        runCatching {
            Shizuku.addRequestPermissionResultListener { _, _ ->
                runOnUiThread { refreshShizuku() }
            }
        }

        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
        TcpService.statusListener = { msg ->
            runOnUiThread {
                statusState.value = msg
                refreshStatus()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        TcpService.statusListener = null
    }

    private fun refreshAll() {
        refreshIp()
        refreshStatus()
    }

    private fun refreshIp() {
        val ips = getLocalIpv4Addresses()
        ipState.value = if (ips.isEmpty()) {
            "本机 IP：未获取到（请连接 WiFi 或开启热点）"
        } else {
            "本机 IP：${ips.joinToString("  /  ")}\n手表连接此 IP，端口 ${TcpService.PORT}"
        }
    }

    private fun refreshStatus() {
        val running = TcpService.isRunning
        runningState.value = running
        statusState.value = if (running) "服务运行中（端口 ${TcpService.PORT}）" else "服务未启动"
        accessibilityState.value =
            if (isAccessibilityServiceEnabled()) "无障碍服务：已开启 ✓"
            else "无障碍服务：未开启（点击开启）"
        refreshShizuku()
    }

    private fun refreshShizuku() {
        shizukuState.value = if (ShizukuController.isAvailable()) {
            "手势通道：Shizuku ✓（input 注入，无需无障碍）"
        } else {
            "手势通道：无障碍（Shizuku 未授权，点击按钮授权）"
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(this, GestureService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    /** 遍历网卡获取 IPv4 地址 */
    private fun getLocalIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        try {
            NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { nif ->
                if (!nif.isUp || nif.isLoopback) return@forEach
                nif.inetAddresses.toList().forEach { addr ->
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        result.add(addr.hostAddress ?: "")
                    }
                }
            }
        } catch (e: Exception) {
            // 忽略
        }
        return result
    }

    /** 弹出服务事件日志，便于排查连接问题 */
    private fun showLogDialog() {
        val logs = TcpService.logSnapshot()
        AlertDialog.Builder(this)
            .setTitle("服务日志（连接/命令/断开记录）")
            .setMessage(if (logs.isEmpty()) "暂无日志" else logs.joinToString("\n"))
            .setPositiveButton("清空") { _, _ -> TcpService.clearLog() }
            .setNegativeButton("关闭", null)
            .show()
    }
}

// ---------------- Compose UI ----------------

@Composable
private fun PhoneScreen(
    ip: String,
    status: String,
    running: Boolean,
    accessibility: String,
    shizuku: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onAccessibility: () -> Unit,
    onShizuku: () -> Unit,
    onLog: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MainActivity.COLOR_BG)
            .padding(20.dp)
    ) {
        Text(
            text = "手表遥控 · 手机端",
            color = MainActivity.COLOR_TEXT,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = ip,
            color = MainActivity.COLOR_SUB,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = status,
            color = if (running) MainActivity.COLOR_GREEN else MainActivity.COLOR_RED,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(20.dp))

        PhoneButton(text = "启动 TCP 服务", onClick = onStart, primary = true)
        Spacer(Modifier.height(10.dp))
        PhoneButton(text = "停止服务", onClick = onStop)
        Spacer(Modifier.height(10.dp))
        PhoneButton(text = "Shizuku 授权（推荐，避免无障碍被系统禁用）", onClick = onShizuku)
        Spacer(Modifier.height(10.dp))
        PhoneButton(text = accessibility, onClick = onAccessibility)
        Spacer(Modifier.height(10.dp))
        PhoneButton(text = "查看服务日志", onClick = onLog)
        Spacer(Modifier.height(10.dp))
        Text(
            text = shizuku,
            color = if (shizuku.contains("✓")) MainActivity.COLOR_GREEN else MainActivity.COLOR_SUB,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(20.dp))

        Text(
            text = "使用步骤：\n" +
                "1. 开启无障碍服务；\n" +
                "2. 启动 TCP 服务；\n" +
                "3. 手机与手表连接同一 WiFi（或手机开热点）；\n" +
                "4. 在手表 App 中输入上方显示的 IP 并连接。\n\n" +
                "⚠ 连接总是断？请在手机最近任务中把本应用下拉锁定，并在系统设置关闭本应用的省电/后台限制（OPPO：设置→电池→后台耗电管理→允许后台运行）。",
            color = MainActivity.COLOR_SUB,
            fontSize = 13.sp
        )
    }
}

/** Miuix 风格圆角按钮 */
@Composable
private fun PhoneButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(
                if (primary) MainActivity.COLOR_PRIMARY else MainActivity.COLOR_CARD,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (primary) Color.White else MainActivity.COLOR_TEXT,
            fontSize = 15.sp,
            fontWeight = if (primary) FontWeight.Bold else FontWeight.Normal
        )
    }
}
