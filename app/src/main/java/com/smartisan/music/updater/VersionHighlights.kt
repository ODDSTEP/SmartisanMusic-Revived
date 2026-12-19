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
    const val version = "1.6.11"

    val changes: List<String> = listOf(
        "USB 独占改为自动判断：设置里直接显示「自动判断：建议开启 / 可以不开 / 未检测到 USB DAC / 播放歌曲后自动确认」，不用再自己看 DAC 屏幕或查机型。",
        "开启 USB 独占前改为居中短弹窗：一句自动判断结论 + 一条兼容性提醒（可能无声、爆音、卡顿、断续，部分骁龙 8 Gen 3 / 8 Elite 搭配某些小尾巴反馈更多），点「仍要开启」才真正打开。",
        "删除原先那段要求用户自己看 DAC 采样率判断的长文案，并补了自动判断所需的状态采集。",
    )

    val acceptance: List<String> = listOf(
        "【重点·USB 独占】插上 USB DAC 并播放一首歌：设置里 USB 独占开关下方应出现一行「自动判断：…」，与「当前歌曲采样率 / 系统输出采样率」是否一致相符（一致显示可以不开，不一致显示建议开启）。",
        "【重点·弹窗】点击 USB 独占开关打开：先弹出居中短弹窗（标题「开启 USB 独占？」），正文是一句判断结论 + 一条兼容性提醒；点「取消」开关不变，点「仍要开启」才打开。",
        "【重点·拔掉 DAC】未接 USB DAC 时开关下方应显示「自动判断：未检测到 USB DAC，暂时不用开」；没在播放时显示「播放歌曲后自动确认」。",
        "【回归】手机端仍锁竖屏；大播放页、聚合搜索、插件管理等其它页面不受影响。",
    )
}
