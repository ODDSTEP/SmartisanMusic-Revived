package com.smartisan.music.online.builtin

/**
 * [V207] 平台「仅能在APP播放」提示音识别。
 *
 * 真机反馈：酷我/酷狗某些曲目播出来的不是歌，而是一段「请到XX音乐APP收听」的语音。
 * 2026-12-08 实测（listen1#1054 亦佐证）：酷我 anti.s 对这类曲目返回的仍是
 * 一个看似正常的 mp3 直链，但它是固定的提示音：
 *   - URL 尾缀恒为 `588957081.mp3`
 *   - Content-Length 恒为 181521 字节（Xing 433 帧 ≈ 11.3 秒）
 * 酷狗侧付费曲目返回空 URL（`status:0 / 需要付费`），不会给出提示音，由既有空 URL 判定兜底。
 *
 * 识别到提示音后**不尝试破解**（版权保护，且无合法途径拿真实音频），
 * 而是当作该源不可用，交回 `StreamFallbackChain` / 跨源换源去找同一首的可播版本。
 */
object NoticeAudioDetector {
    /** 酷我提示音固定文件名（大小写不敏感匹配）。 */
    private val KUWO_NOTICE_MARKERS =
        listOf(
            "588957081.mp3",
        )

    /** 股权提示音常见 URL 关键词（仅作补充，避免误杀正常曲目）。 */
    private val GENERIC_MARKERS =
        listOf(
            "/notice.",
            "notice.mp3",
            "trial.mp3",
            "only_in_app",
            "copyright_notice",
        )

    /**
     * 判断这条流 URL 是否是平台提示音而非真实歌曲。
     * 只做字符串特征匹配，零网络开销；误判代价是少播一首，漏判代价是用户听到提示音。
     */
    fun isNotice(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        // 不打日志：本方法被播放桥与兜底链在高频路径上调用，日志由调用方统一打，
        // 也避免纯 JVM 单测环境因 android.util.Log 未 mock 而抛异常。
        return KUWO_NOTICE_MARKERS.any { lower.contains(it) } ||
            GENERIC_MARKERS.any { lower.contains(it) }
    }
}
