package com.smartisan.music.updater

/**
 * [V178] 「当前版本」行点击后展示的版本说明。
 *
 * 只放**本版面向用户的变化** + **建议验收的点**，不写内部实现细节（那些在 CHANGELOG/文档）。
 * 发版时必须同步改这里；`V178ContractTest` 会强制 [version] == BuildConfig.VERSION_NAME，
 * 忘了改会直接测试失败，避免"版本号涨了、说明还是旧的"。
 */
internal object VersionHighlights {
    /** 与 app/build.gradle.kts 的 versionName 必须一致（有契约测试兜底）。 */
    const val version = "1.6.7"

    val changes: List<String> = listOf(
        "新增「开源致谢」：设置 → 关于 → 开源致谢，可查看本项目所站的所有上游项目与许可说明。",
        "补全致谢署名：明确致谢直接上游 Mangi-11/SmartisanMusic-Revived，以及 LX Music（聚合搜索/换源思路、QQ 与咪咕签名均移植自该项目）。",
        "延续上一版修复：登录不再报 stack size、QQ 搜索恢复、网易试听根治、付费歌自动换源、酷我提示音跳过。",
    )

    val acceptance: List<String> = listOf(
        "【重点·致谢】设置 → 关于 → 开源致谢：弹窗能打开，正文列出 Mangi-11、LX Music 等上游项目，底部按钮可在浏览器查看完整致谢。",
        "【回归·登录】更多 → 在线音乐 → 酷狗扫码登录、Apple Music 登录：不再报 stack size 9231KB。",
        "【回归·搜索】QQ 音乐源搜「王菲」应有结果；网易扫码登录后播版权歌不再是 30 秒试听。",
        "【回归】16:9 手机的唱盘触摸、打碟手感、底栏「聚合搜索」图标与其它项齐平且选中变红。",
    )
}
