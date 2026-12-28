package com.watchremote.phone

import android.content.Context
import android.content.pm.PackageManager
import android.util.DisplayMetrics
import rikka.shizuku.Shizuku

/**
 * Shizuku 命令执行器：以 shell 权限执行 `input` 命令注入真实触摸事件。
 *
 * 可用时优先于无障碍手势（不受 ColorOS 禁用无障碍服务影响）；
 * 无法执行时返回 null，由上层回退到无障碍手势。
 */
object ShizukuController {

    private const val REQUEST_CODE = 10086

    @Volatile
    private var displayMetrics: DisplayMetrics? = null

    fun init(context: Context) {
        displayMetrics = context.resources.displayMetrics
    }

    /** Shizuku 服务可用且已授权 */
    fun isAvailable(): Boolean = try {
        Shizuku.pingBinder() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) {
        false
    }

    /** 弹出系统授权对话框（需手机已运行 Shizuku） */
    fun requestPermission() {
        try {
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (e: Exception) {
            // Shizuku 未运行等
        }
    }

    /**
     * 执行一条协议命令（SWIPE/PAGE/TAP），返回协议响应字符串；
     * 命令类型不支持或执行异常返回 null（上层回退无障碍）。
     */
    fun execute(line: String): String? {
        val cmd = translateToInput(line) ?: return null
        return try {
            // 12.2.0 公开 API：newProcess(cmdArray, envp, workingDir)
            val process = Shizuku.newProcess(cmd, null, null)
            val exit = process.waitFor()
            if (exit == 0) Protocol.RESP_OK else Protocol.ERR_PREFIX + "shizuku-exit-$exit"
        } catch (e: Exception) {
            null
        }
    }

    /** 把协议命令翻译为 `input` shell 命令（物理像素坐标，与无障碍层一致的百分比算法） */
    private fun translateToInput(line: String): Array<String>? {
        val dm = displayMetrics ?: return null
        val w = dm.widthPixels
        val h = dm.heightPixels
        val t = line.trim()
        if (t.isEmpty()) return null
        val parts = t.split(":")
        return when (parts[0].uppercase()) {
            "SWIPE" -> {
                val d = parts.getOrNull(1)?.lowercase()
                val (x1, y1, x2, y2) = when (d) {
                    "up" -> intArrayOf(w / 2, (h * 0.78).toInt(), w / 2, (h * 0.22).toInt())
                    "down" -> intArrayOf(w / 2, (h * 0.22).toInt(), w / 2, (h * 0.78).toInt())
                    "left" -> intArrayOf((w * 0.82).toInt(), h / 2, (w * 0.18).toInt(), h / 2)
                    "right" -> intArrayOf((w * 0.18).toInt(), h / 2, (w * 0.82).toInt(), h / 2)
                    else -> return null
                }
                arrayOf(
                    "input", "swipe",
                    x1.toString(), y1.toString(),
                    x2.toString(), y2.toString(),
                    "100"
                )
            }
            "PAGE" -> when (parts.getOrNull(1)?.lowercase()) {
                "next" -> arrayOf("input", "tap", ((w * 0.82).toInt()).toString(), (h / 2).toString())
                "prev" -> arrayOf("input", "tap", ((w * 0.18).toInt()).toString(), (h / 2).toString())
                else -> null
            }
            "TAP" -> {
                val x = parts.getOrNull(1)?.toIntOrNull() ?: return null
                val y = parts.getOrNull(2)?.toIntOrNull() ?: return null
                if (x in 0..100 && y in 0..100) {
                    arrayOf(
                        "input", "tap",
                        ((w * x / 100f).toInt()).toString(),
                        ((h * y / 100f).toInt()).toString()
                    )
                } else null
            }
            else -> null
        }
    }
}
