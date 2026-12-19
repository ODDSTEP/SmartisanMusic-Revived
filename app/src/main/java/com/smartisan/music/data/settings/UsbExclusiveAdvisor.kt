package com.smartisan.music.data.settings

/**
 * [V226] USB 独占「自动判断」纯逻辑。
 *
 * 用户在设置里不需要自己判断采样率/机型：本对象用可观测的两个数做判断——
 *  · trackRateHz：当前歌曲送进 AudioTrack 的采样率（AudioOutputMonitor.spec）
 *  · systemRateHz：系统默认混音输出采样率（AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE）
 * 两者不同 → 系统混音器会发生重采样（SRC），建议开 USB 独占；
 * 两者相同 → 当前歌曲不会被重采样，可以不开；
 * 未接 DAC / 未播放 / 读不到系统采样率 → 如实给出对应提示，不硬猜。
 *
 * 注意：这是由「系统上报的默认输出采样率」推出的判断；个别厂商系统自带自适应采样率时
 * 该属性可能仍报 48kHz，因此文案只写“建议/可以不开”，不写“必须”。
 */
enum class UsbExclusiveAdvice {
    NO_DAC,
    NOT_PLAYING,
    NO_NEED,
    RECOMMENDED,
    UNKNOWN,
}

data class UsbExclusiveVerdict(
    val advice: UsbExclusiveAdvice,
    val trackRateHz: Int = 0,
    val systemRateHz: Int = 0,
) {
    val needOpen: Boolean get() = advice == UsbExclusiveAdvice.RECOMMENDED
}

/** 采样率显示：48000 → "48kHz"，44100 → "44.1kHz"，96000 → "96kHz"。 */
fun formatSampleRateKhz(rateHz: Int): String {
    if (rateHz <= 0) return "—"
    val khz = rateHz / 1000.0
    val text =
        if (kotlin.math.abs(khz - kotlin.math.round(khz)) < 0.05) {
            kotlin.math.round(khz).toLong().toString()
        } else {
            ((kotlin.math.round(khz * 10) / 10.0)).toString()
        }
    return text + "kHz"
}

object UsbExclusiveAdvisor {
    fun evaluate(
        hasUsbDac: Boolean,
        trackRateHz: Int,
        systemRateHz: Int,
    ): UsbExclusiveVerdict {
        if (!hasUsbDac) return UsbExclusiveVerdict(UsbExclusiveAdvice.NO_DAC)
        if (trackRateHz <= 0) {
            return UsbExclusiveVerdict(
                advice = UsbExclusiveAdvice.NOT_PLAYING,
                trackRateHz = 0,
                systemRateHz = systemRateHz.coerceAtLeast(0),
            )
        }
        if (systemRateHz <= 0) {
            return UsbExclusiveVerdict(
                advice = UsbExclusiveAdvice.UNKNOWN,
                trackRateHz = trackRateHz,
                systemRateHz = 0,
            )
        }
        val advice =
            if (trackRateHz == systemRateHz) UsbExclusiveAdvice.NO_NEED
            else UsbExclusiveAdvice.RECOMMENDED
        return UsbExclusiveVerdict(advice, trackRateHz, systemRateHz)
    }
}
