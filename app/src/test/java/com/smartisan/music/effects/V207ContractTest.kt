package com.smartisan.music.effects

import com.smartisan.music.online.builtin.NoticeAudioDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V207] 真机反馈四项修复的契约测试：
 * 1. 酷我提示音识别（那段的尾缀 588957081.mp3）
 * 2. Lua→JSON 环检测（栈溢出根治的另一半）
 * 3. QQ 搜索改 zzc 签名的 musics.fcg（不再用 HTTP 500 的老接口）
 * 4. 网易扫码登录态：验证失败回退到已存 cred
 */
class V207ContractTest {
    private fun read(rel: String) = File("src/main/java/com/smartisan/music", rel).readText()

    @Test
    fun `酷我提示音可识别`() {
        assertTrue(
            "酷我固定提示音尾缀须命中",
            NoticeAudioDetector.isNotice("https://kw-bj.kuwo.cn/.../n1/69/32/588957081.mp3"),
        )
        assertTrue("大小写不敏感", NoticeAudioDetector.isNotice("HTTPS://X/588957081.MP3"))
        assertFalse("正常歌曲不得误判", NoticeAudioDetector.isNotice("https://kw-bj.kuwo.cn/resource/30106/trackmedia/M500abc.mp3"))
        assertFalse("空 URL 不判提示音", NoticeAudioDetector.isNotice(null))
    }

    @Test
    fun `Lua转JSON须有环检测`() {
        val src = read("online/plugin/PluginHostApi.kt")
        assertTrue("luaToJson 须带深度参数", src.contains("depth: Int = 0"))
        assertTrue("luaToJson 须带祖先环检测集合", src.contains("seen: MutableSet<LuaValue>"))
        assertTrue("须设深度上限", src.contains("MAX_JSON_DEPTH"))
        assertTrue("重复 table 须返回 NULL 而非递归", src.contains("if (!seen.add(t)) return JSONObject.NULL"))
    }

    @Test
    fun `QQ搜索改用zzc签名新接口`() {
        val src = read("online/builtin/BuiltinPlatformSources.kt")
        // 注释里会提到旧接口名，所以要检查它不再出现在 URL 构造里（https://c.y.qq.com/soso）
        assertFalse("不得再用 HTTP 500 的旧 GET 地址", src.contains("c.y.qq.com/soso/fcgi-bin"))
        assertTrue("须用 musics.fcg", src.contains("cgi-bin/musics.fcg"))
        assertTrue("须带 zzc 签名", src.contains("qqZzcSign"))
        assertTrue("须解析新版 body.song 结构", src.contains("optJSONObject(\"body\")?.optJSONObject(\"song\")"))
    }

    @Test
    fun `网易扫码登录验证失败须回退已存cred`() {
        val src = read("online/netease/NeteaseSource.kt")
        assertTrue("须有回退分支注释", src.contains("回退到已保存的扫码登录态"))
        assertTrue("回退时须认已存 uid", src.contains("saved.uid.isNotEmpty()"))
    }

    @Test
    fun `提示音须接入播放桥与兜底链`() {
        val bridge = read("online/OnlinePlaybackBridge.kt")
        assertTrue("播放桥须识别提示音", bridge.contains("NoticeAudioDetector.isNotice"))
        val fallback = read("online/builtin/StreamFallbackChain.kt")
        assertTrue("兜底链也须过滤提示音", fallback.contains("NoticeAudioDetector.isNotice"))
    }
}
