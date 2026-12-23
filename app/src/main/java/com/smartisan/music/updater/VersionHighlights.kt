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
    const val version = "1.6.13"

    val changes: List<String> = listOf(
        "专辑页的网格视图与列表视图改用同一套排序（按拼音首字母 A→Z 分组、数字与符号置尾），切换视图不再改变专辑顺序。",
        "应用图标高清化：原版黑胶唱片图标重制为 512×512（保留原构图与不规则透明轮廓，唱针、红标文字与唱片沟槽更清晰）。",
    )

    val acceptance: List<String> = listOf(
        "【专辑排序】在专辑页列表视图与网格视图之间来回切换，同一批专辑的先后顺序应完全一致（以列表视图排序为准）。",
        "【图标】桌面/关于页使用高清版原版图标（若桌面图标当前选择现代款式，可在「设置 → 桌面图标」切回原版查看）。",
        "【回归】专辑可正常进入详情、播放全部，艺术家页的专辑列表顺序一致；其它播放与在线功能不受影响。",
    )
}
