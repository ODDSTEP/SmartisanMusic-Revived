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
    const val version = "1.6.12"

    val changes: List<String> = listOf(
        "修复 1.6.11 起「点击设置直接闪退」的问题（USB 独占自动判断弹窗文案格式化索引写错导致）。",
        "USB 独占自动判断、开启前弹窗与兼容性提醒保持 1.6.11 行为不变。",
    )

    val acceptance: List<String> = listOf(
        "【回归·必测】点开「设置」应正常进入，不闪退；滑动到「输出」区能看到 USB 独占自动判断结论。",
        "【USB 独占】未接 DAC 时开关关→开会弹自动判断结论 + 兼容性提醒，确认后才开启；接 DAC 播放后结论按采样率变化。",
        "【回归】手机仍锁竖屏，底部导航与 1.6.10 一致；其它在线/播放功能不受影响。",
    )
}
