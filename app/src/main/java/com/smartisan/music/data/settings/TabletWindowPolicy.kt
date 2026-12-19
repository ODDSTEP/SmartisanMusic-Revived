package com.smartisan.music.data.settings

/**
 * [V228] 大屏横屏的窗口形态（由「设置 → 平板多窗口」开关 + 系统多窗口能力共同决定）。
 *
 * 判定顺序（用户拍板）：
 * 1. 非大屏横屏（手机竖屏 / 窄窗口）→ [PHONE]，保持现状（底部导航 + 竖屏布局）。
 * 2. 多窗口开关「关」→ [SIDE_RAIL]（K2）：侧边导航轨单窗口。
 * 3. 多窗口开关「开」且系统本身支持/正处于自由窗口 → [SYSTEM_MULTI_WINDOW]：
 *    优先交给系统管理窗口（App 不再画自己的桌面）。
 * 4. 多窗口开关「开」但系统不支持自由窗口 → [APP_TNT]（K1）：应用内 TNT 桌面。
 */
enum class TabletWindowMode {
    PHONE,
    SIDE_RAIL,
    SYSTEM_MULTI_WINDOW,
    APP_TNT,
}

object TabletWindowPolicy {
    /**
     * 平板/PC 多窗口 UI 开关。
     * [V229] 1.6.11 安卓版发布时曾为 false（只发手机版 USB 独占更新）；
     * [1.6.12 修复版] 安卓手机版只修 USB 弹窗闪退，平板/PC UI 由独立应用「锤子音乐 HD」承接，此处保持关闭。
     */
    const val UI_ENABLED = false

    /** 大屏横屏断点：Material Expanded（>=840dp 且宽度大于高度）。 */
    const val WIDE_MIN_WIDTH_DP = 840

    fun isWideLandscape(widthDp: Int, heightDp: Int): Boolean =
        widthDp >= WIDE_MIN_WIDTH_DP && widthDp > heightDp

    fun resolve(
        widthDp: Int,
        heightDp: Int,
        multiWindowEnabled: Boolean,
        systemMultiWindowSupported: Boolean,
    ): TabletWindowMode {
        if (!isWideLandscape(widthDp, heightDp)) return TabletWindowMode.PHONE
        if (!multiWindowEnabled) return TabletWindowMode.SIDE_RAIL
        return if (systemMultiWindowSupported) {
            TabletWindowMode.SYSTEM_MULTI_WINDOW
        } else {
            TabletWindowMode.APP_TNT
        }
    }

    /**
     * 是否使用侧边导航轨（K2 的导航形态）。
     * 系统多窗口模式下，应用在系统给的窗口里运行，导航同样用侧轨，避免宽窗口底部栏被拉散。
     * APP_TNT 的桌面自带 Dock，不使用侧轨。
     */
    fun usesSideRail(mode: TabletWindowMode): Boolean =
        mode == TabletWindowMode.SIDE_RAIL || mode == TabletWindowMode.SYSTEM_MULTI_WINDOW
}
