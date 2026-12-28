package com.watchremote.phone

/**
 * 行式文本协议，每条命令一行，以冒号分隔字段。
 *
 * 支持命令：
 *   SWIPE:up      从下往上滑（抖音切换下一个视频）
 *   SWIPE:down    从上往下滑（抖音切换上一个视频）
 *   SWIPE:left    从右往左滑（备用，滑动式翻页/返回）
 *   SWIPE:right   从左往右滑（备用）
 *   PAGE:next     点击屏幕右侧中部（小说下一页）
 *   PAGE:prev     点击屏幕左侧中部（小说上一页）
 *   TAP:50:50     点击屏幕指定百分比坐标（0-100）
 *   PING          心跳探测
 *   GET_APP       查询当前前台应用（返回 APP:<包名>）
 *
 * 手机端主动推送：
 *   APP:<包名>    前台应用变化时推送给手表（如 APP:com.ss.android.ugc.aweme）
 *
 * 响应：OK / PONG / APP:<包名> / ERR:<原因>
 */
object Protocol {

    const val RESP_OK = "OK"
    const val RESP_PONG = "PONG"
    const val ERR_PREFIX = "ERR:"

    sealed class Action {
        object Ping : Action()
        class Swipe(val direction: String) : Action() // up/down/left/right
        class Page(val next: Boolean) : Action()
        class Tap(val xPercent: Int, val yPercent: Int) : Action()
        object Invalid : Action()
    }

    fun parse(line: String): Action {
        val t = line.trim()
        if (t.isEmpty()) return Action.Invalid
        val parts = t.split(":")
        return when (parts[0].uppercase()) {
            "PING" -> Action.Ping
            "SWIPE" -> when (parts.getOrNull(1)?.lowercase()) {
                "up", "down", "left", "right" -> Action.Swipe(parts[1].lowercase())
                else -> Action.Invalid
            }
            "PAGE" -> when (parts.getOrNull(1)?.lowercase()) {
                "next" -> Action.Page(true)
                "prev" -> Action.Page(false)
                else -> Action.Invalid
            }
            "TAP" -> {
                val x = parts.getOrNull(1)?.toIntOrNull() ?: -1
                val y = parts.getOrNull(2)?.toIntOrNull() ?: -1
                if (x in 0..100 && y in 0..100) Action.Tap(x, y) else Action.Invalid
            }
            else -> Action.Invalid
        }
    }
}
