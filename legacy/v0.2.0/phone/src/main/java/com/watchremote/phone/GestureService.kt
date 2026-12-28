package com.watchremote.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent

/**
 * 无障碍服务：负责在手机上模拟滑动手势与点击（抖音切视频、小说翻页）。
 *
 * 坐标策略：优先取**当前前台窗口的内容区域**（rootInActiveWindow 的 bounds，
 * 自动排除状态栏/底部工具栏等），再按百分比计算手势坐标；
 * 窗口不可用时回退到整个屏幕尺寸。这样对非全屏 App（如带底部工具栏的小说阅读器）更准确。
 *
 * 手势派发/完成/取消与目标窗口均写入 TcpService 日志，便于诊断"没反应"的原因。
 */
class GestureService : AccessibilityService() {

    companion object {
        /** 服务实例，TcpService 通过它下发命令 */
        @Volatile
        var instance: GestureService? = null

        // —— 手势参数（可按需微调）——
        /** 滑动时长毫秒：抖音切视频建议 80~150，100ms 为快速滑动更易触发切换 */
        private const val SWIPE_DURATION_MS = 100L
        /** 点击时长毫秒：过短可能被系统忽略，100ms 更稳 */
        private const val TAP_DURATION_MS = 100L
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        TcpService.log("无障碍服务已连接")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 前台窗口变化时识别当前应用包名，推送给手表
        if (event == null) return
        try {
            val eventType = event.eventType
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
            ) {
                val pkg = event.packageName?.toString()
                    ?: runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
                if (!pkg.isNullOrBlank()) {
                    TcpService.notifyAppChanged(pkg)
                }
            }
        } catch (e: Exception) {
            // 识别失败不影响主流程
        }
    }

    override fun onInterrupt() {
        TcpService.log("无障碍服务被系统中断！")
    }

    override fun onDestroy() {
        instance = null
        TcpService.log("无障碍服务断开")
        super.onDestroy()
    }

    /** 执行一条协议命令，返回协议响应字符串 */
    fun execute(line: String): String {
        return when (val action = Protocol.parse(line)) {
            is Protocol.Action.Ping -> Protocol.RESP_PONG
            is Protocol.Action.Swipe -> {
                ensureWindowReady("SWIPE:${action.direction}")
                if (swipe(action.direction)) Protocol.RESP_OK
                else Protocol.ERR_PREFIX + "gesture-rejected"
            }
            is Protocol.Action.Page -> {
                val ok = if (action.next) {
                    ensureWindowReady("PAGE:next")
                    pageNext()
                } else {
                    ensureWindowReady("PAGE:prev")
                    pagePrev()
                }
                if (ok) Protocol.RESP_OK else Protocol.ERR_PREFIX + "gesture-rejected"
            }
            is Protocol.Action.Tap -> {
                ensureWindowReady("TAP")
                if (tapPercent("TAP", action.xPercent, action.yPercent)) Protocol.RESP_OK
                else Protocol.ERR_PREFIX + "gesture-rejected"
            }
            is Protocol.Action.Invalid -> Protocol.ERR_PREFIX + "invalid-command"
        }
    }

    /**
     * 窗口就绪检查：App 切换动画期间 rootInActiveWindow 可能为 null 或尺寸为 0，
     * 此时手势会打在错误窗口上。最多等待 600ms 让窗口稳定（调用在 TCP 工作线程，不阻塞界面）。
     */
    private fun ensureWindowReady(tag: String) {
        for (i in 0 until 4) {
            val b = getWindowBounds()
            if (b != null) {
                if (i > 0) TcpService.log("窗口就绪：$tag 等待 ${i * 200}ms 后正常")
                return
            }
            try {
                Thread.sleep(200)
            } catch (e: InterruptedException) {
                return
            }
        }
        TcpService.log("窗口未就绪：$tag 使用全屏坐标兜底")
    }

    // ---------------- 手势实现 ----------------

    /** 按方向滑动。up/down 用于抖音切换视频，left/right 用于滑动式翻页 */
    private fun swipe(direction: String): Boolean {
        val a = contentArea()
        val (x1, y1, x2, y2) = when (direction) {
            "up" -> quadrupleOf(a.left + a.width * 0.5f, a.top + a.height * 0.78f, a.left + a.width * 0.5f, a.top + a.height * 0.22f)
            "down" -> quadrupleOf(a.left + a.width * 0.5f, a.top + a.height * 0.22f, a.left + a.width * 0.5f, a.top + a.height * 0.78f)
            "left" -> quadrupleOf(a.left + a.width * 0.82f, a.top + a.height * 0.5f, a.left + a.width * 0.18f, a.top + a.height * 0.5f)
            "right" -> quadrupleOf(a.left + a.width * 0.18f, a.top + a.height * 0.5f, a.left + a.width * 0.82f, a.top + a.height * 0.5f)
            else -> return false
        }
        return dispatchSwipe("SWIPE:$direction", x1, y1, x2, y2, SWIPE_DURATION_MS)
    }

    /** 小说翻页（点击式）：点击内容区右侧中部 = 下一页 */
    private fun pageNext() = tapPercent("PAGE:next", 82, 50)

    /** 小说翻页（点击式）：点击内容区左侧中部 = 上一页 */
    private fun pagePrev() = tapPercent("PAGE:prev", 18, 50)

    /** 点击内容区百分比坐标 */
    private fun tapPercent(tag: String, xPercent: Int, yPercent: Int): Boolean {
        val a = contentArea()
        return dispatchTap(tag, a.left + a.width * xPercent / 100f, a.top + a.height * yPercent / 100f)
    }

    private fun dispatchSwipe(tag: String, x1: Float, y1: Float, x2: Float, y2: Float, duration: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchWithLog(tag, gesture)
    }

    private fun dispatchTap(tag: String, x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, TAP_DURATION_MS)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchWithLog(tag, gesture)
    }

    /** 派发手势并记录结果与目标窗口：accepted=被系统接受；onCompleted=执行完成；onCancelled=被取消 */
    private fun dispatchWithLog(tag: String, gesture: GestureDescription): Boolean {
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                TcpService.log("手势完成：$tag")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                TcpService.log("手势被取消：$tag")
            }
        }, null)
        TcpService.log("手势派发：$tag -> ${if (accepted) "已接受" else "被系统拒绝"}（${windowInfo()}）")
        return accepted
    }

    // ---------------- 内容区域与窗口信息 ----------------

    /** 内容区域：当前前台窗口的内容 bounds（自动排除状态栏/导航栏/底部工具栏），失败回退全屏 */
    private fun contentArea(): ContentArea {
        val b = getWindowBounds()
        if (b != null) return ContentArea(b.left, b.top, b.width(), b.height())
        val dm = resources.displayMetrics
        return ContentArea(0, 0, dm.widthPixels, dm.heightPixels)
    }

    private fun getWindowBounds(): Rect? {
        return try {
            val root = rootInActiveWindow ?: return null
            val rect = Rect()
            root.getBoundsInScreen(rect)
            if (rect.width() <= 0 || rect.height() <= 0) null else rect
        } catch (e: Exception) {
            null
        }
    }

    /** 目标窗口信息（用于日志诊断） */
    private fun windowInfo(): String {
        return try {
            val root = rootInActiveWindow
            if (root == null) "无窗口"
            else {
                val b = Rect()
                root.getBoundsInScreen(b)
                "窗口 ${root.packageName} [${b.left},${b.top},${b.right},${b.bottom}]"
            }
        } catch (e: Exception) {
            "窗口信息不可用"
        }
    }

    private fun quadrupleOf(a: Float, b: Float, c: Float, d: Float) = arrayOf(a, b, c, d)

    private class ContentArea(val left: Int, val top: Int, val width: Int, val height: Int)
}
