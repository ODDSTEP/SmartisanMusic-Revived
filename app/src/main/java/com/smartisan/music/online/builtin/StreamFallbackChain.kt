package com.smartisan.music.online.builtin

import android.content.Context
import com.smartisan.music.diagnostics.AppLog
import com.smartisan.music.online.OnlineCredentialStore
import com.smartisan.music.online.OnlineHttpClient
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.OnlineTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.random.Random

/**
 * [V203·仿玉宁熙取流链] 单源取流失败后的「多线路兜底」。
 *
 * ## 为什么是现在这个样子（对 lx-玉宁熙-Pro v1.2.2 的逆向结论）
 * 把脚本放进 Node、mock 掉 `globalThis.lx` 后逐平台触发 `musicUrl`，抓到的真实请求是：
 *
 * | 平台 | 脚本实际请求 |
 * |------|--------------|
 * | 酷狗 | `yy.zddyr.top/lx/api` → `music.xn--q35am7h.site` → `mcp.nianxinxz.com/kg.php` → `music.haitangw.cc/kgqq1/kg.php`（4 条串行） |
 * | 酷我 | `nmobi.kuwo.cn/mobi.s?type=convert_url_with_sign`（官方车载接口） |
 * | QQ   | `tang.api.s01s.cn/music_open_api.php` → `metingapi.nanorocky.top`（Meting 协议） |
 * | 网易 | 本地校验 id 后走平台接口 |
 * | 咪咕 | 本地校验 id 后走平台接口 |
 *
 * 也就是说，它的「原理」不是某个神秘签名，而是**同一平台准备多条解析线路，逐条试，
 * 任一条拿到 http(s) 直链就返回；全失败才报错**。脚本里还带 20 分钟缓存、6~8 秒单线超时。
 *
 * 但实测（2026-12-08）它内置的酷狗 4 条线路已全部失效：
 * `zddyr` 空响应、`xn--` 返回空数组、`nianxinxz` 返回 `url: "None"`、`haitangw` 404。
 * 所以「照抄那几个网址」没有意义，必须把同一套架构**改编**成我们自己的线路：
 *
 * 1. **平台官方备用接口**（内置、无需配置、不依赖第三方服务器）
 * 2. **用户自定义中转线路**（设置里一行一个 URL 模板，可随时替换，仿玉宁熙的可插拔思路）
 *
 * ## 线路顺序
 * 网易：旧版 player/url → `song/media/outer` 外链（128k，无需登录）
 * 酷我：`antiserver` → `nmobi convert_url_with_sign`（玉宁熙同款官方车载接口）
 * QQ：`musicu.fcg` 的 `vkey.GetVkeyServer/CgiGetVkey`（M500/C400/F000 三档逐个试）
 * 其它源：直接走自定义中转
 *
 * 所有结果缓存 20 分钟（与玉宁熙的 CACHE_TTL 一致），避免每次点同一首都重新握手。
 */
object StreamFallbackChain {
    private const val TAG = "StreamFallback"
    private const val CACHE_TTL_MS = 20 * 60 * 1000L
    private const val MAX_CACHE = 64

    /** 一条可用线路的结果。 */
    data class Hit(
        val url: String,
        val label: String,
        val mime: String = "audio/mpeg",
    )

    private data class Entry(val at: Long, val hit: Hit)

    private val cache =
        object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Entry>?,
            ): Boolean = size > MAX_CACHE
        }

    /**
     * 依次尝试该平台的备用线路，再尝试用户自定义中转。
     * 返回 null 表示「所有线路都没拿到直链」，由上层继续跨源换歌。
     */
    suspend fun resolve(context: Context, track: OnlineTrack, quality: Int): Hit? {
        val key = "${track.sourceId}|${track.id}|$quality"
        synchronized(cache) {
            cache[key]?.let {
                if (System.currentTimeMillis() - it.at < CACHE_TTL_MS) return it.hit
                cache.remove(key)
            }
        }
        val hit =
            withContext(Dispatchers.IO) {
                val builtin =
                    when (track.sourceId) {
                        "netease" -> resolveNetease(context, track)
                        "kuwo" -> resolveKuwo(track)
                        "qqmusic" -> resolveQq(context, track)
                        else -> null
                    }
                val usable = builtin?.takeIf { !NoticeAudioDetector.isNotice(it.url) }
                usable ?: resolveCustom(context, track, quality)
                    ?.takeIf { !NoticeAudioDetector.isNotice(it.url) }
            }
        if (hit != null) {
            synchronized(cache) { cache[key] = Entry(System.currentTimeMillis(), hit) }
            AppLog.i(TAG, "兜底命中 ${track.sourceId}「${track.title}」via ${hit.label}")
        } else {
            AppLog.w(TAG, "兜底未命中 ${track.sourceId}「${track.title}」")
        }
        return hit
    }

    // ============================== 网易云 ==============================

    private suspend fun resolveNetease(context: Context, track: OnlineTrack): Hit? {
        val id = track.id.substringBefore(',').trim()
        if (id.isEmpty() || id.any { !it.isDigit() }) return null

        // 线路 1：旧版 player/url（不走 eAPI 加密，部分曲目仍返回 320k）
        // [V208·只让试听根治] 旧实现这条 GET 没带登录 Cookie，即便用户扫码登录成功，
        // 网易仍按游客身份返回 30 秒试听（真机日志铁证 dur=30040ms）。
        // 这里补上已保存的 MUSIC_U Cookie，让兜底线路也以登录身份取完整版。
        val loginCookie =
            OnlineCredentialStore.load(context, "netease_cred")
                ?.let { runCatching { JSONObject(it).optString("cookie") }.getOrNull() }
                ?.takeIf { it.isNotBlank() && (it.contains("MUSIC_U") || it.contains("__csrf")) }
        run {
            val url =
                "https://music.163.com/api/song/enhance/player/url" +
                    "?ids=%5B$id%5D&br=320000"
            val headers =
                if (loginCookie != null) listOf("Cookie: $loginCookie") else emptyList()
            val resp =
                OnlineHttpClient.get(url, headers = headers, referer = "https://music.163.com/")
                    as? OnlineResult.Success ?: return@run
            val data =
                runCatching { JSONObject(resp.data.body).optJSONArray("data") }.getOrNull()
                    ?: return@run
            val playUrl = data.optJSONObject(0)?.optString("url").orEmpty()
            if (playUrl.startsWith("http")) {
                return Hit(
                    playUrl.replaceFirst("http://", "https://"),
                    "网易旧接口",
                    "audio/mpeg",
                )
            }
        }

        // 线路 2：官方外链（128k，无需登录；无版权时返回 JSON 而不是音频，用 HEAD 先验）
        val outer = "https://music.163.com/song/media/outer/url?id=$id.mp3"
        if (probeAudio(outer, referer = "https://music.163.com/")) {
            return Hit(outer, "网易外链", "audio/mpeg")
        }
        return null
    }

    // ============================== 酷我 ==============================

    private suspend fun resolveKuwo(track: OnlineTrack): Hit? {
        val rid = track.id.removePrefix("MUSIC_").substringBefore(',').trim()
        if (rid.isEmpty()) return null

        // 线路 1：antiserver（纯文本 URL，主源已用，这里再试一次防止主源临时抖动）
        run {
            val url =
                "https://antiserver.kuwo.cn/anti.s?type=convert_url" +
                    "&rid=MUSIC_$rid&format=mp3&response=url"
            val resp =
                OnlineHttpClient.get(url, referer = "https://www.kuwo.cn/")
                    as? OnlineResult.Success ?: return@run
            val text = resp.data.body.trim()
            if (text.startsWith("http")) {
                return Hit(text.replaceFirst("http://", "https://"), "酷我 antiserver", "audio/mpeg")
            }
        }

        // 线路 2：玉宁熙同款官方车载接口（convert_url_with_sign）。
        // user/loginUid 是客户端随机账号，脚本每次调用都会换一组，这里同样随机。
        run {
            val user = Random.nextLong(100_000_000L, 999_999_999L)
            val uid = Random.nextLong(1_000_000_000L, 3_999_999_999L)
            val url =
                "https://nmobi.kuwo.cn/mobi.s?f=web" +
                    "&source=kwplayercar_ar_6.0.0.9_B_jiakong_vh.apk" +
                    "&type=convert_url_with_sign&rid=MUSIC_$rid&br=320kmp3" +
                    "&user=$user&loginUid=$uid"
            val resp =
                OnlineHttpClient.get(
                    url,
                    headers = listOf("User-Agent: okhttp/3.12.13"),
                    referer = "https://www.kuwo.cn/",
                ) as? OnlineResult.Success ?: return@run
            val data =
                runCatching { JSONObject(resp.data.body).optJSONObject("data") }.getOrNull()
                    ?: return@run
            val playUrl = data.optString("url").orEmpty()
            if (playUrl.startsWith("http")) {
                return Hit(
                    playUrl.replaceFirst("http://", "https://"),
                    "酷我车载",
                    "audio/mpeg",
                )
            }
        }
        return null
    }

    // ============================== QQ 音乐 ==============================

    /**
     * QQ 的 vkey 流程：`musicu.fcg` → `vkey.GetVkeyServer/CgiGetVkey`。
     * 不需要登录，但 guid 必须是 10 位数字；filename 决定音质档：
     * `M500` = 128k mp3、`C400` = 128k m4a、`F000` = flac（无版权/付费时 purl 为空）。
     * 返回的 sip 常是 http://，Android 9+ 会被明文策略拦截，统一升成 https://。
     */
    private suspend fun resolveQq(context: android.content.Context, track: OnlineTrack): Hit? {
        val mid = track.id.substringBefore(',').trim()
        if (mid.isEmpty()) return null
        val guid = Random.nextLong(1_000_000_000L, 9_999_999_999L).toString()
        // [V214] 已登录用户：从 QQ Cookie 读 uin，让 vkey 以登录态请求，拿到会员/已购完整版。
        val qqCookie = com.smartisan.music.online.OnlineCredentialStore.load(context, "builtin_cookie_qqmusic")
        val qqUin = qqCookie?.split(';')?.map { it.trim() }
            ?.firstOrNull { it.startsWith("uin=", ignoreCase = true) }
            ?.substringAfter('=', "")?.trim()?.removePrefix("o").orEmpty()
        val loggedIn = !qqUin.isNullOrEmpty()
        val candidates =
            listOf(
                // [V205·逆向小熊猫] M800 是 QQ 的 320k mp3 档（旧实现只试了 128k）
                "M800$mid.mp3" to "audio/mpeg",
                "M500$mid.mp3" to "audio/mpeg",
                "C400$mid.m4a" to "audio/mp4",
                "F000$mid.flac" to "audio/flac",
            )
        for ((filename, mime) in candidates) {
            val payload =
                JSONObject().apply {
                    put(
                        "req_0",
                        JSONObject().apply {
                            put("module", "vkey.GetVkeyServer")
                            put("method", "CgiGetVkey")
                            put(
                                "param",
                                JSONObject().apply {
                                    put("guid", guid)
                                    put("songmid", JSONArray().put(mid))
                                    put("songtype", JSONArray().put(0))
                                    put("filename", JSONArray().put(filename))
                                    put("uin", if (loggedIn) qqUin else "0")
                                    put("loginflag", if (loggedIn) 1 else 0)
                                    put("platform", "20")
                                },
                            )
                        },
                    )
                    put(
                        "comm",
                        JSONObject().apply {
                            put("uin", if (loggedIn) qqUin?.toLongOrNull() ?: 0L else 0L)
                            put("format", "json")
                            put("ct", 24)
                            put("cv", 0)
                        },
                    )
                }
            val url =
                "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" +
                    URLEncoder.encode(payload.toString(), "UTF-8")
            val resp =
                OnlineHttpClient.get(
                    url,
                    headers = qqCookie?.let { listOf("Cookie: $it") } ?: emptyList(),
                    referer = "https://y.qq.com/",
                ) as? OnlineResult.Success ?: continue
            val root = runCatching { JSONObject(resp.data.body) }.getOrNull() ?: continue
            val data = root.optJSONObject("req_0")?.optJSONObject("data") ?: continue
            val info = data.optJSONArray("midurlinfo")?.optJSONObject(0) ?: continue
            val purl = info.optString("purl").orEmpty()
            if (purl.isEmpty()) continue
            val sip =
                data.optJSONArray("sip")?.optString(0).orEmpty()
                    .ifEmpty { "https://ws.stream.qqmusic.qq.com/" }
            val full =
                (sip.trimEnd('/') + "/" + purl.trimStart('/'))
                    .replaceFirst("http://", "https://")
            return Hit(full, "QQ vkey", mime)
        }
        return null
    }

    // ============================== 自定义中转 ==============================

    private suspend fun resolveCustom(
        context: Context,
        track: OnlineTrack,
        quality: Int,
    ): Hit? {
        val lines = TransitLineStore.lines(context)
        if (lines.isEmpty()) return null
        val referer =
            when (track.sourceId) {
                "netease" -> "https://music.163.com/"
                "kuwo" -> "https://www.kuwo.cn/"
                "qqmusic" -> "https://y.qq.com/"
                "kugou" -> "https://www.kugou.com/"
                else -> null
            }
        for ((index, raw) in lines.withIndex()) {
            val label = "中转#${index + 1}"
            // 两种写法都支持：
            //   ① 完整模板  https://host/api?source={platform}&id={id}
            //   ② 服务器根地址 http://host:9763|API_KEY
            //      按 lx-music-api-server 标准协议自动拼 `/url/{kg|kw|tx|wy|mg}/{id}/{quality}`，
            //      `|` 后面是可选 X-Request-Key（梓澄公益源等自建服务器都用这个协议）。
            val parts = raw.split("|", limit = 2)
            val base = parts[0].trim()
            val apiKey = parts.getOrNull(1)?.trim().orEmpty()
            val urls = ArrayList<String>(2)
            if (!base.contains("{")) {
                val root = base.trimEnd('/')
                urls +=
                    "$root/url/${lxSourceKey(track.sourceId)}/" +
                        "${track.id.substringBefore(',')}/128k"
            }
            runCatching { expand(base, track, quality) }.getOrNull()
                ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?.let { if (it !in urls) urls += it }
            if (urls.isEmpty()) continue
            val headers = if (apiKey.isEmpty()) emptyList() else listOf("X-Request-Key: $apiKey")
            for (url in urls) {
                // ① 多数 Meting/中转是 302 直达音频：HEAD 一次就知道
                if (probeAudio(url, headers = headers, referer = referer)) return Hit(url, label)
                // ② 返回 JSON / 纯文本的接口：GET 后递归找第一个 http 字符串
                val resp =
                    OnlineHttpClient.get(url, headers = headers, referer = referer)
                        as? OnlineResult.Success ?: continue
                val found = findUrl(resp.data.body) ?: continue
                if (found.startsWith("http://") || found.startsWith("https://")) {
                    return Hit(found.replaceFirst("http://", "https://"), label)
                }
            }
        }
        return null
    }

    /** 我们内部的 sourceId → lx-music-api-server 的源 key。 */
    private fun lxSourceKey(sourceId: String): String =
        when (sourceId) {
            "kugou" -> "kg"
            "kuwo" -> "kw"
            "qqmusic" -> "tx"
            "netease" -> "wy"
            "migu" -> "mg"
            else -> sourceId
        }

    /** 把模板里的占位符替换成当前曲目参数；title/artist 做 URL 编码。 */
    private fun expand(template: String, track: OnlineTrack, quality: Int): String =
        template
            .replace("{platform}", track.sourceId)
            .replace("{id}", track.id.substringBefore(','))
            .replace("{title}", URLEncoder.encode(track.title, "UTF-8"))
            .replace("{artist}", URLEncoder.encode(track.artist, "UTF-8"))
            .replace("{album}", URLEncoder.encode(track.album, "UTF-8"))
            .replace("{quality}", quality.toString())

    /** 在任意 JSON 结构里递归找第一个 http(s) 字符串（深度 ≤ 4，避免异常嵌套）。 */
    private fun findUrl(body: String): String? {
        val text = body.trim()
        if (text.startsWith("http://") || text.startsWith("https://")) return text
        if (!text.startsWith("{") && !text.startsWith("[")) return null
        return runCatching {
            val node: Any = if (text.startsWith("{")) JSONObject(text) else JSONArray(text)
            walkForUrl(node, 0)
        }.getOrNull()
    }

    private fun walkForUrl(node: Any?, depth: Int): String? {
        if (depth > 4 || node == null) return null
        when (node) {
            is String -> return node.takeIf {
                it.startsWith("http://") || it.startsWith("https://")
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walkForUrl(node.opt(i), depth + 1)?.let { return it }
                }
            }
            is JSONObject -> {
                // 常见字段优先，避免先遍历到封面/歌词地址
                for (key in listOf("url", "musicUrl", "play_url", "playUrl", "src", "link")) {
                    val v = node.optString(key)
                    if (v.startsWith("http://") || v.startsWith("https://")) return v
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    walkForUrl(node.opt(keys.next()), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    /** HEAD 探测：Content-Type 是音频、或 Content-Length 足够大，才认为这条线路可播。 */
    private suspend fun probeAudio(
        url: String,
        headers: List<String> = emptyList(),
        referer: String? = null,
    ): Boolean {
        val resp =
            OnlineHttpClient.head(url, headers = headers, referer = referer)
                as? OnlineResult.Success ?: return false
        val headers = resp.data.headers
        fun header(name: String): String =
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value?.firstOrNull().orEmpty()
        val type = header("Content-Type").lowercase()
        val length = header("Content-Length").toLongOrNull() ?: 0L
        return type.startsWith("audio/") ||
            type.startsWith("application/octet-stream") ||
            length > 100_000L
    }
}

/**
 * [V203] 自定义取流中转线路的本地存储（仿玉宁熙脚本的「可换源地址」）。
 *
 * 支持两种写法（V205）：
 * 1. 完整 URL 模板，占位符 `{platform}` `{id}` `{title}` `{artist}` `{album}` `{quality}`：
 *    `https://example.com/api?source={platform}&id={id}&br={quality}`
 * 2. LX 音源服务器根地址（lx-music-api-server 标准）：
 *    `http://host:9763|API_KEY` —— App 自动拼 `/url/{kg|kw|tx|wy|mg}/{id}/{quality}`，
 *    `|` 后为可选的 `X-Request-Key`。梓澄公益源这类自建服务器就是这套协议。
 *
 * 不内置任何第三方地址：公益站寿命不可控（实测玉宁熙的 4 条酷狗线路、梓澄/聚合v3/
 * 野花/野草/六音/肥猫/示例源全部失效），内置死地址只会让「全部线路失败」看起来像 App 的 bug。
 */
object TransitLineStore {
    private const val PREF = "online_transit"
    private const val KEY = "lines"

    fun raw(context: Context): String =
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY, "").orEmpty()

    fun lines(context: Context): List<String> =
        raw(context).lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("://") }
            .toList()

    fun save(context: Context, text: String) {
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, text.trim()).apply()
    }
}
