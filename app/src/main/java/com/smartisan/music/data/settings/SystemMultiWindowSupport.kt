package com.smartisan.music.data.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * [V228] 系统多窗口能力检测：开启「平板多窗口」开关时，优先使用系统自己的多窗口/自由窗口，
 * 只有在系统不支持（或当前没有处于系统多窗口）时才退回应用内 TNT 桌面（K1）。
 *
 * 判定口径：
 * - 当前 Activity 已经处于系统多窗口（分屏/自由窗口）→ 直接算「系统多窗口可用」；
 * - 否则看系统是否声明了自由窗口管理能力（`android.software.freeform_window_management`，
 *   三星 DeX / 部分大屏 ROM / 桌面模式会带这个 feature）。
 *
 * 说明：Android 16 桌面模式的公开 API 仍随版本变化，这里只用稳定信号；判定结果在配置变化
 * （进入/退出多窗口、旋转、缩放）时重新计算，不缓存到进程级。
 */
object SystemMultiWindowSupport {
    private const val FEATURE_FREEFORM_WINDOW_MANAGEMENT =
        "android.software.freeform_window_management"

    fun isSupportedOrActive(context: Context): Boolean {
        val activity = context.findActivity()
        if (activity?.isInMultiWindowMode == true) return true
        return runCatching {
            context.applicationContext.packageManager
                .hasSystemFeature(FEATURE_FREEFORM_WINDOW_MANAGEMENT)
        }.getOrDefault(false)
    }

    private tailrec fun Context.findActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }
}
