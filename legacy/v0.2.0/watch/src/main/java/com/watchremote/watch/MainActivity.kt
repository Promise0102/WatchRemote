package com.watchremote.watch

import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 手表控制端（OPPO Watch 4 Pro，ColorOS Watch / Android 11）。
 *
 * UI 使用 Miuix（MIUI/HyperOS 风格 Compose 组件库）重构：
 * 顶部标题栏（当前前台应用 + 连接状态）、中间圆形方向键、底部功能按钮。
 *
 * 功能：前台应用识别（手机端推送 APP: 包名）→ 智能"下一个/上一个"按应用选命令；
 * 旋转表冠（滚动事件/DPAD/NAVIGATE 多通道）；断线自动重连；命令节流。
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val PORT = 8555
        const val KEY_IP = "phone_ip"
        const val DEFAULT_IP = "192.168.43.1"
        /** 命令发送最小间隔（毫秒）：防止快速连点导致手机端手势互相取消 */
        const val MIN_SEND_INTERVAL_MS = 250L
        /** 表冠旋转灵敏度：累计多少个同向步进才触发一次命令（3 = 每转三格触发一次） */
        const val CROWN_STEP_THRESHOLD = 3

        const val PKG_DOUYIN = "com.ss.android.ugc.aweme"
        const val PKG_FANQIE = "com.dragon.read"
        const val PKG_LEGADO = "io.legado.app.release"

        val COLOR_CONNECTED = Color(0xFF4CAF50)
        val COLOR_DISCONNECTED = Color(0xFFE57373)
        val COLOR_BLUE = Color(0xFF1E6FE0)
        val COLOR_BG = Color(0xFF000000)
        val COLOR_DPAD_BG = Color(0xFF1C1C22)
        val COLOR_DPAD_BORDER = Color(0xFF33333C)
        val COLOR_BTN_BG = Color(0xFF26262E)
        val COLOR_BTN_BORDER = Color(0xFF3A3A44)
        val COLOR_GRAY = Color(0xFF9AA0A6)
    }

    private val client = TcpClient(PORT)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var prefs: android.content.SharedPreferences
    private var currentIp: String = DEFAULT_IP
    private var currentAppPkg: String? = null

    // Compose 状态（跨组合持有，回调中更新触发重组）
    private val connectedState = mutableStateOf(false)
    private val appNameState = mutableStateOf("未识别")
    private val blackModeState = mutableStateOf(false)

    /** 上一次命令发送时间戳（节流用） */
    @Volatile
    private var lastSendAt = 0L

    /** 表冠同向步进计数（用于灵敏度阈值） */
    private var crownNextSteps = 0
    private var crownPrevSteps = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("conn", MODE_PRIVATE)
        currentIp = prefs.getString(KEY_IP, DEFAULT_IP) ?: DEFAULT_IP

        // ComposeView 放在表冠拦截宿主中（在 Compose 消费事件前拦截表冠输入）
        val composeView = ComposeView(this).apply {
            setContent {
                MiuixTheme {
                    MainScreen(
                        connected = connectedState.value,
                        appName = appNameState.value,
                        onUp = { sendCommand("SWIPE:up") },
                        onDown = { sendCommand("SWIPE:down") },
                        onPrev = { sendCommand("PAGE:prev") },
                        onPrevLong = { sendCommand("SWIPE:right"); vibrate() },
                        onNext = { sendCommand("PAGE:next") },
                        onNextLong = { sendCommand("SWIPE:left"); vibrate() },
                        onConnect = { toggleConnect() },
                        onConnectLong = { toggleBlackMode() },
                        onSmartNext = { sendCommand(nextCommand()) },
                        onSmartPrev = { sendCommand(prevCommand()); vibrate() },
                        onIpClick = { showIpDialog() },
                        onHelp = { showHelpDialog() },
                        blackMode = blackModeState.value,
                        onExitBlack = { exitBlackMode() }
                    )
                }
            }
        }
        setContentView(
            CrownInterceptLayout(
                this, composeView,
                { onCrownNext() },
                { onCrownPrev() },
                { onCrownPress() }
            )
        )

        // 手机端响应回调（读线程触发）
        client.onResponse = { resp ->
            mainHandler.post {
                when {
                    resp.startsWith("APP:") -> {
                        currentAppPkg = resp.removePrefix("APP:").takeIf { it != "unknown" }
                        appNameState.value = appDisplayName(currentAppPkg)
                    }
                    resp == "OK" -> vibrate()
                    resp == "PONG" -> Unit // 心跳响应，忽略
                    resp.startsWith("ERR:") ->
                        Toast.makeText(
                            this,
                            "手机端拒绝：${resp.removePrefix("ERR:")}",
                            Toast.LENGTH_LONG
                        ).show()
                }
            }
        }

        // 连接非主动断开（读线程检测到）
        client.onDisconnected = {
            mainHandler.post {
                connectedState.value = false
                Toast.makeText(this, "连接已断开，点按钮会自动重连", Toast.LENGTH_SHORT).show()
            }
        }

        connectedState.value = client.isConnected
    }

    override fun onDestroy() {
        super.onDestroy()
        client.onResponse = null
        client.onDisconnected = null
        executor.shutdownNow()
        client.disconnect()
    }

    // ---------------- 旋转表冠 -------------
    // 表冠事件由 CrownInterceptLayout（ComposeView 宿主）在 Compose 消费前拦截，
    // 回调到这里；步进计数用于灵敏度阈值。

    /** 表冠按压：黑屏模式下退出黑屏 */
    private fun onCrownPress() {
        if (blackModeState.value) {
            exitBlackMode()
        }
    }

    /** 切换黑屏模式：屏幕最低亮度保持运行，界面全黑，表冠仍可切视频/翻页 */
    private fun toggleBlackMode() {
        setBlackMode(!blackModeState.value)
        vibrate()
    }

    private fun exitBlackMode() {
        setBlackMode(false)
        vibrate()
    }

    private fun setBlackMode(black: Boolean) {
        blackModeState.value = black
        if (black) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.attributes = window.attributes.apply {
                screenBrightness = 0.01f
            }
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }

    private fun onCrownNext() {
        crownPrevSteps = 0
        if (++crownNextSteps >= CROWN_STEP_THRESHOLD) {
            crownNextSteps = 0
            sendCommand(nextCommand())
        }
    }

    private fun onCrownPrev() {
        crownNextSteps = 0
        if (++crownPrevSteps >= CROWN_STEP_THRESHOLD) {
            crownPrevSteps = 0
            sendCommand(prevCommand())
        }
    }

    // ---------------- 命令 ----------------

    /** 智能"下一个"：按当前前台应用选命令（抖音=上滑切视频，阅读类=滑动下一页） */
    private fun nextCommand(): String = when (currentAppPkg) {
        PKG_DOUYIN -> "SWIPE:up"
        PKG_FANQIE, PKG_LEGADO -> "SWIPE:left"
        else -> "SWIPE:up"
    }

    /** 智能"上一个" */
    private fun prevCommand(): String = when (currentAppPkg) {
        PKG_DOUYIN -> "SWIPE:down"
        PKG_FANQIE, PKG_LEGADO -> "SWIPE:right"
        else -> "SWIPE:down"
    }

    private fun appDisplayName(pkg: String?): String = when (pkg) {
        PKG_DOUYIN -> "抖音"
        PKG_FANQIE -> "番茄小说"
        PKG_LEGADO -> "阅读"
        null -> "未识别"
        else -> pkg.substringAfterLast('.').ifBlank { pkg }
    }

    /**
     * 后台线程发送命令。若连接已断开，先自动重连一次再发送。
     */
    private fun sendCommand(cmd: String) {
        val now = System.currentTimeMillis()
        if (now - lastSendAt < MIN_SEND_INTERVAL_MS) return
        lastSendAt = now

        executor.execute {
            var ok = client.send(cmd)
            if (!ok) {
                ok = client.connect(currentIp)
                if (ok) {
                    client.send("GET_APP")
                    client.send(cmd)
                } else {
                    mainHandler.post {
                        connectedState.value = false
                        Toast.makeText(
                            this,
                            "连接已断开，自动重连失败：请检查手机端服务与网络",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    private fun toggleConnect() {
        executor.execute {
            if (client.isConnected) {
                client.disconnect()
                mainHandler.post {
                    connectedState.value = false
                }
            } else {
                val ok = client.connect(currentIp)
                mainHandler.post {
                    if (ok) {
                        connectedState.value = true
                        Toast.makeText(this, "连接成功 $currentIp", Toast.LENGTH_SHORT).show()
                    } else {
                        connectedState.value = false
                        Toast.makeText(
                            this,
                            "连接失败：请确认手机端已启动服务、IP 正确且在同一网络",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                if (ok) {
                    client.send("GET_APP")
                }
            }
        }
    }

    // ---------------- 对话框 ----------------

    private fun showIpDialog() {
        val input = EditText(this).apply {
            setText(currentIp)
            inputType = InputType.TYPE_CLASS_TEXT
            setSelectAllOnFocus(true)
        }
        AlertDialog.Builder(this)
            .setTitle("手机 IP")
            .setMessage("输入手机端 App 显示的 IP（默认 192.168.43.1 = 手机热点网关）")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                val ip = input.text.toString().trim()
                if (ip.isNotEmpty()) {
                    currentIp = ip
                    prefs.edit().putString(KEY_IP, ip).apply()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showHelpDialog() {
        AlertDialog.Builder(this)
            .setTitle("使用说明")
            .setMessage(
                "上滑 / 下滑：抖音切下一个 / 上一个视频\n" +
                    "上一页 / 下一页（短按）：点击式翻页\n" +
                    "上一页 / 下一页（长按）：滑动式翻页\n\n" +
                    "▶ 下一个 / 长按=上一个：按当前应用自动选择\n" +
                    "旋转表冠：顺时针下一个 / 逆时针上一个\n\n" +
                    "中心按钮：连接 / 断开；长按 = 黑屏模式\n" +
                    "（黑屏模式：屏幕最低亮度、界面全黑，转表冠仍可用；点击屏幕或按压表冠退出）\n\n" +
                    "顶部应用名：设置手机 IP"
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    /** 命令执行成功时轻微振动反馈 */
    private fun vibrate() {
        val v = getSystemService(android.os.Vibrator::class.java)
        if (v != null && v.hasVibrator()) {
            v.vibrate(android.os.VibrationEffect.createOneShot(30, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}

// ---------------- Compose UI ----------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MainScreen(
    connected: Boolean,
    appName: String,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onPrev: () -> Unit,
    onPrevLong: () -> Unit,
    onNext: () -> Unit,
    onNextLong: () -> Unit,
    onConnect: () -> Unit,
    onConnectLong: () -> Unit,
    onSmartNext: () -> Unit,
    onSmartPrev: () -> Unit,
    onIpClick: () -> Unit,
    onHelp: () -> Unit,
    blackMode: Boolean,
    onExitBlack: () -> Unit
) {
    if (blackMode) {
        // 黑屏模式：全黑界面，点击任意处退出（表冠旋转仍可切视频/翻页，由拦截层处理）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { onExitBlack() }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MainActivity.COLOR_BG)
            .padding(8.dp)
    ) {
        // 顶部标题栏：左=当前前台应用（点击设置 IP），右=连接状态
        Row(
            modifier = Modifier.fillMaxWidth().height(30.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = appName,
                modifier = Modifier.weight(1f).clickable { onIpClick() },
                color = if (appName == "未识别") MainActivity.COLOR_GRAY else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (connected) "● 已连接" else "● 未连接",
                color = if (connected) MainActivity.COLOR_CONNECTED else MainActivity.COLOR_DISCONNECTED,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 圆形方向键：上滑/下滑（抖音）+ 上一页/下一页（小说）+ 中心连接
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 4.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            // 圆盘背景
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MainActivity.COLOR_DPAD_BG, CircleShape)
                    .border(1.dp, MainActivity.COLOR_DPAD_BORDER, CircleShape)
            )

            CrownButton(
                text = "上滑",
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                onClick = onUp
            )
            CrownButton(
                text = "下滑",
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                onClick = onDown
            )
            CrownButton(
                text = "上一页",
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp),
                onClick = onPrev,
                onLongClick = onPrevLong
            )
            CrownButton(
                text = "下一页",
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
                onClick = onNext,
                onLongClick = onNextLong
            )

            // 中心连接按钮（颜色随状态：蓝=待连接，绿=已连接；长按 = 黑屏模式开关）
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .align(Alignment.Center)
                    .background(if (connected) MainActivity.COLOR_CONNECTED else MainActivity.COLOR_BLUE, CircleShape)
                    .combinedClickable(onClick = onConnect, onLongClick = onConnectLong),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (connected) "断开" else "连接",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 底部功能按钮（图标）：？说明 | ▶下一个（长按=上一个）| ≡IP设置
        Row(
            modifier = Modifier.fillMaxWidth().height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 说明（问号）
            Box(
                modifier = Modifier
                    .weight(0.7f)
                    .fillMaxHeight()
                    .background(MainActivity.COLOR_BTN_BG, RoundedCornerShape(12.dp))
                    .clickable { onHelp() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "？",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(4.dp))

            // ▶ 下一个（三角形图标；长按 = 上一个）
            Box(
                modifier = Modifier
                    .weight(1.6f)
                    .fillMaxHeight()
                    .background(MainActivity.COLOR_BLUE, RoundedCornerShape(12.dp))
                    .combinedClickable(onClick = onSmartNext, onLongClick = onSmartPrev),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_next),
                    contentDescription = "下一个",
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(4.dp))

            // IP 设置（三横线菜单图标）
            Box(
                modifier = Modifier
                    .weight(0.7f)
                    .fillMaxHeight()
                    .background(MainActivity.COLOR_BTN_BG, RoundedCornerShape(12.dp))
                    .clickable { onIpClick() },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_menu),
                    contentDescription = "IP 设置",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/** 方向键按钮（短按 + 可选长按），深色圆角样式 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CrownButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(10.dp)
    val interaction: Modifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 34.dp)
            .background(MainActivity.COLOR_BTN_BG, shape)
            .border(1.dp, MainActivity.COLOR_BTN_BORDER, shape)
            .then(interaction),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = Color.White, fontSize = 11.sp)
    }
}
