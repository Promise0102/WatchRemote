package com.watchremote.watch

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

/**
 * 表冠事件拦截宿主：作为 ComposeView 的父容器，在 Compose 消费事件**之前**
 * 拦截表冠旋转产生的滚动事件（ACTION_SCROLL）与方向键（NAVIGATE/DPAD）。
 *
 * 原因：Compose 的 AndroidComposeView 会先消费这些事件（焦点系统处理 DPAD、
 * pointer 系统处理滚动），导致 Activity 的 dispatchKeyEvent / onGenericMotionEvent
 * 收不到（它们只在 View 树不消费事件时才被回调）。此布局在 ViewGroup 分发层拦截，
 * 优先于任何子 View。
 */
class CrownInterceptLayout(
    context: Context,
    child: View,
    private val onCrownNext: () -> Unit,
    private val onCrownPrev: () -> Unit,
    private val onCrownPress: () -> Unit
) : FrameLayout(context) {

    init {
        addView(child, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** 滚动事件通道（ColorOS Watch 表冠 → ACTION_SCROLL）：在分发前拦截 */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL) {
            val v = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            val h = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
            when {
                v > 0f || h > 0f -> {
                    onCrownNext()
                    return true
                }
                v < 0f || h < 0f -> {
                    onCrownPrev()
                    return true
                }
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    /** 按键事件通道（NAVIGATE / DPAD / 表冠按压）：在 Compose 焦点系统之前拦截 */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_NAVIGATE_NEXT,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    onCrownNext()
                    return true
                }
                KeyEvent.KEYCODE_NAVIGATE_PREVIOUS,
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    onCrownPrev()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER -> {
                    // 表冠按压：用于退出黑屏模式等
                    onCrownPress()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
