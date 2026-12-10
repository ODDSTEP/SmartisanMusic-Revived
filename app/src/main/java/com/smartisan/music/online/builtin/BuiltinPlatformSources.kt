package com.smartisan.music.online.builtin

import android.content.Context
import android.util.Base64
import com.smartisan.music.diagnostics.AppLog
import com.smartisan.music.online.LoginState
import com.smartisan.music.online.OnlineCollection
import com.smartisan.music.online.OnlineCredentialStore
import com.smartisan.music.online.OnlineHttpClient
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.OnlineSearchResult
import com.smartisan.music.online.OnlineSource
import com.smartisan.music.online.OnlineTrack
import com.smartisan.music.online.PageResult
import com.smartisan.music.online.QrCheckResult
import com.smartisan.music.online.QrSession
import com.smartisan.music.online.SourceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

/**
 * [V197·内置平台源] 酷狗/酷我/QQ/咪咕 四个平台的原生 Kotlin 适配器。
 *
 * ## 为什么要有这一层（对 lx-music 的 1:1 学习结论）
 * lx-music 的「聚合搜索」本质是：**各平台搜索由 App 内置适配器完成（纯 HTTP，不需要登录、
 * 不需要装任何源）**，而取流才靠用户导入的源脚本（其 v1.9.x 连内置取流实现都注释掉了，
 * 只剩 `global.lx.apis[source]`）。社区"好用的源"（如用户提供的玉宁熙 Pro）实际是把请求
 * 转发到作者自建的中转服务器（脚本内只有 api-v2.yuafeng.cn 一个业务域名）。
 *
 * 我们照"搜索内置"这一半 1:1 实现，并把**能自研的取流也内置**（酷狗 m 站、酷我 antiserver
 * 均为无签名接口，实测可返回真实 URL），做到"不登录、不装源、不依赖第三方服务器也能搜能播"。
 * QQ/咪咕 的官方取流需要签名/听审，暂返回明确错误，由聚合页的"同曲自动换源"兜底。
 *
 * ## 与插件源的关系
 * 这些源是**原生源**（Kotlin 直连），注册时按平台 key 顶掉同平台的 Lua 插件源
 * （`SourceRegistry.register` 的原生优先规则），因此设置里那个 StackOverflow 的
 * lazer.kugou 不再影响可用性；插件体系本身保留，供用户继续装别的源。
 */
abstract class BuiltinPlatformSource(protected val appContext: Context) : OnlineSource {

    protected val TAG: String = "BuiltinSource"

    /** 原生源自身的能力（搜索/取流）。登录/收藏夹等由同平台影子插件补齐。 */
    protected abstract val baseCapabilities: Set<OnlineSource.Capability>

    /**
     * [V198] 能力 = 原生基础能力 ∪ 同平台被顶掉插件的能力。
     * 用 getter 动态计算：插件在原生源之后注册也能生效，UI 读取时拿到的是最新并集。
     */
    override val capabilities: Set<OnlineSource.Capability>
        get() = baseCapabilities + (shadow()?.capabilities ?: emptySet())

    /** 同平台被顶掉的插件（登录态/收藏夹的真正提供者）；没有则为 null。 */
    protected fun shadow(): OnlineSource? = SourceRegistry.shadowFor(sourceId)

    /**
     * [V214·登录自己的账号播付费歌] 登录优先级：
     * - 有影子插件 → 用插件真实的扫码/Cookie/登录态（保留用户原有入口）
     * - 无插件但本源声明 LOGIN_COOKIE → 用基类通用 Cookie 凭据（用户粘贴自己的 VIP Cookie，
     *   取流时带上，播放已购/VIP 歌曲。合规：只用用户自己的账号，不内置共享会员 token）
     * - 其它 → 未登录
     */
    override suspend fun loginState(): OnlineResult<LoginState> {
        shadow()?.let { return it.loginState() }
        if (OnlineSource.Capability.LOGIN_COOKIE !in capabilities) return OnlineResult.Success(LoginState(false))
        val cookie = savedCookie()
        return if (cookie.isNullOrEmpty()) OnlineResult.Success(LoginState(false))
        else OnlineResult.Success(LoginState(true, nickname = "已登录账号"))
    }

    override suspend fun logout() {
        val s = shadow()
        if (s != null) {
            s.logout()
        } else {
            OnlineCredentialStore.clear(appContext, CRED_KEY_COOKIE)
        }
    }

    override suspend fun loginCookie(cookie: String): OnlineResult<LoginState> {
        shadow()?.let { return it.loginCookie(cookie) }
        if (OnlineSource.Capability.LOGIN_COOKIE !in capabilities) {
            return OnlineResult.Error("${displayName}暂不支持 Cookie 登录")
        }
        val trimmed = cookie.trim()
        if (trimmed.isEmpty()) return OnlineResult.Error("Cookie 不能为空")
        // 宽松策略：用户从官方客户端/网页复制的完整 Cookie 即视为有效；
        // 真正生效与否由取流接口判定（无效 Cookie 会取流失败并提示）。
        OnlineCredentialStore.save(appContext, CRED_KEY_COOKIE, trimmed)
        return OnlineResult.Success(LoginState(true, nickname = "已登录账号"))
    }

    /** 本平台保存的用户 Cookie（取流时用）。影子插件存在时插件自己管理，这里只读基类凭据。 */
    protected fun savedCookie(): String? =
        OnlineCredentialStore.load(appContext, CRED_KEY_COOKIE).takeIf { it?.isNotEmpty() == true }

    /** 从用户粘贴的 Cookie 串里取某个字段值（大小写不敏感）。 */
    protected fun cookieValue(name: String): String {
        val cookie = savedCookie() ?: return ""
        return cookie.split(';').map { it.trim() }
            .firstOrNull { it.startsWith("$name=", ignoreCase = true) }
            ?.substringAfter('=', "")?.trim().orEmpty()
    }

    /** 取流请求要带的 Cookie 头（用户已登录时）。未登录返回空 list。 */
    protected fun cookieHeader(): List<String> =
        savedCookie()?.let { listOf("Cookie: $it") } ?: emptyList()

    private val CRED_KEY_COOKIE: String get() = "builtin_cookie_$sourceId"

    override suspend fun qrKey(): OnlineResult<QrSession> =
        shadow()?.qrKey() ?: OnlineResult.Error("${displayName}暂不支持扫码登录（未安装该平台插件）")

    override suspend fun qrCheck(key: String): OnlineResult<QrCheckResult> =
        shadow()?.qrCheck(key)
            ?: OnlineResult.Error("${displayName}暂不支持扫码登录（未安装该平台插件）")

    override suspend fun playlists(page: Int): OnlineResult<PageResult<OnlineCollection>> =
        shadow()?.playlists(page) ?: OnlineResult.Success(PageResult(emptyList(), hasMore = false))

    override suspend fun collectionTracks(
        collectionId: String,
        page: Int,
        keyword: String,
    ): OnlineResult<PageResult<OnlineTrack>> =
        shadow()?.collectionTracks(collectionId, page, keyword)
            ?: OnlineResult.Success(PageResult(emptyList(), hasMore = false))

    override suspend fun favorites(page: Int): OnlineResult<PageResult<OnlineTrack>> =
        shadow()?.favorites(page) ?: OnlineResult.Success(PageResult(emptyList(), hasMore = false))

    override suspend fun lyrics(track: OnlineTrack): OnlineResult<List<String>> =
        shadow()?.lyrics(track) ?: OnlineResult.Error("${displayName}暂未内置歌词")

    protected fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** [V204] MD5 十六进制小写（咪咕搜索签名用）。 */
    protected fun md5Hex(text: String): String =
        java.security.MessageDigest.getInstance("MD5")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * [V207·逆向 lx-music tx/utils/crypto.js] QQ 新版搜索的 zzc 签名。
     * sha1(payload) → 按固定下标取两串 + 20 字节异或后 base64（去掉 /+=）→ zzc 前缀 + 全小写。
     * 旧 `client_search_cp` 实测 HTTP 500，新 `musics.fcg` 带此签名可正常返回。
     */
    protected fun qqZzcSign(text: String): String {
        val hash =
            java.security.MessageDigest.getInstance("SHA-1")
                .digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        fun pick(indexes: IntArray) =
            indexes.joinToString("") { i -> if (i < hash.length) hash[i].toString() else "" }
        val part1 = pick(intArrayOf(23, 14, 6, 36, 16, 40, 7, 19))
        val part2 = pick(intArrayOf(16, 1, 32, 12, 19, 27, 8, 5))
        val scramble =
            intArrayOf(89, 39, 179, 150, 218, 82, 58, 252, 177, 52, 186, 123, 120, 64, 242, 133, 143, 161, 121, 179)
        val bytes =
            ByteArray(scramble.size) { i ->
                (scramble[i] xor hashCodeByte(hash, i)).toByte()
            }
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP).replace(Regex("[/+=]"), "")
        return ("zzc$part1$b64$part2").lowercase()
    }

    private fun hashCodeByte(hash: String, index: Int): Int =
        hash.substring(index * 2, index * 2 + 2).toInt(16)

    /** 形如 32 位十六进制且不全为 0 的 hash 才有效（酷狗结果里常出现 "0000..." 占位）。 */
    protected fun isValidHash(hash: String?): Boolean =
        hash != null && hash.length >= 20 && hash.any { it != '0' }

    /** [V204] 把 LRC 文本剥成纯歌词行（去掉时间戳与 `[ar:]` 这类元数据）。 */
    protected fun parseLrcLines(lrc: String): List<String> =
        lrc.lineSequence()
            .map { it.replace(Regex("^\\[\\d{2}:\\d{2}(\\.\\d+)?\\]"), "").trim() }
            .filter { it.isNotEmpty() && !Regex("^[a-zA-Z]{1,8}:").containsMatchIn(it) }
            .toList()

    protected fun logW(message: String) = AppLog.w("BuiltinSource", "${sourceId}: $message")
}

// ============================== 酷狗 ==============================

/**
 * 酷狗音乐（内置）。
 *
 * - 搜索：`songsearch.kugou.com/song_search_v2`（Web 端公开接口，无签名）
 * - 取流：`https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=`（实测返回 sharefs CDN 直链）
 *   —— 必须用 HTTPS：`network_security_config` 按最小权限只放行了 music.163.com，
 *   任何 http:// 请求都会被系统以 CLEARTEXT not permitted 拦截（真机日志实证）。
 * - 音质：搜索结果同时给 FileHash(128k) / HQFileHash(320k) / SQFileHash(无损) / ResFileHash(Hi-Res)，
 *   把这些 hash 按优先级编码进 [OnlineTrack.id]（逗号分隔），取流时依次尝试，全失败才算失败。
 */
class KugouSource(appContext: Context) : BuiltinPlatformSource(appContext) {
    override val sourceId: String = "kugou"
    override val displayName: String = "酷狗音乐"
    // [V214] 支持用户粘贴自己的 VIP/会员 Cookie 登录，取流时带上以播已购/VIP 歌曲。
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH, OnlineSource.Capability.LOGIN_COOKIE)

    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext OnlineResult.Success(OnlineSearchResult())
            val url =
                "https://songsearch.kugou.com/song_search_v2?keyword=${enc(query)}" +
                    "&page=${page + 1}&pagesize=30&platform=WebFilter&userid=0&clientver=2000" +
                    "&iscorrection=1&privilege_filter=0&filter=10"
            val resp =
                when (val r = OnlineHttpClient.get(url, referer = "https://www.kugou.com/")) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
                    is OnlineResult.Success -> r.data
                }
            runCatching {
                val root = JSONObject(resp.body)
                val lists = root.optJSONObject("data")?.optJSONArray("lists")
                val tracks = ArrayList<OnlineTrack>(lists?.length() ?: 0)
                for (i in 0 until (lists?.length() ?: 0)) {
                    val o = lists!!.optJSONObject(i) ?: continue
                    val title = o.optString("SongName").trim()
                    if (title.isEmpty()) continue
                    val res = o.optString("ResFileHash")
                    val sq = o.optString("SQFileHash")
                    val hq = o.optString("HQFileHash")
                    val std = o.optString("FileHash")
                    val hashes =
                        listOf(res, sq, hq, std).filter { isValidHash(it) }.distinct()
                    if (hashes.isEmpty()) continue
                    val hiRes = isValidHash(res)
                    tracks +=
                        OnlineTrack(
                            id = hashes.joinToString(","),
                            title = title,
                            artist = o.optString("SingerName").ifEmpty { "未知" },
                            album = o.optString("AlbumName"),
                            artworkUrl =
                                o.optString("Image")
                                    .takeIf { it.startsWith("http") }
                                    ?.replace("{size}", "400"),
                            durationMs = o.optLong("Duration") * 1000L,
                            sourceId = sourceId,
                            // 粗略位深：有 Hi-Res 版 → 24；有无损(SQ)或高品 → 16。只做列表标识。
                            bitDepthHint = if (hiRes) 24 else 16,
                            hiRes = hiRes,
                        )
                }
                AppLog.i(TAG, "酷狗搜索「$query」返回 ${tracks.size} 条（原始 ${lists?.length() ?: 0}）")
                OnlineResult.Success(OnlineSearchResult(tracks = tracks))
            }.getOrElse {
                logW("搜索解析失败: ${it.message}")
                OnlineResult.Error("酷狗结果解析失败")
            }
        }

    override suspend fun stream(track: OnlineTrack, quality: Int): OnlineResult<OnlineTrack> =
        withContext(Dispatchers.IO) {
            val hashes = track.id.split(",").filter { isValidHash(it) }
            // [V201·取流可观测] 旧实现取流过程零日志，真机失败只能看到一句"暂无可用音源"，
            // 无法区分是 hash 无效、接口拒绝、还是要付费。这里逐个 hash 打点。
            AppLog.i(TAG, "酷狗取流开始: ${track.title} hash数=${hashes.size}")
            for (hash in hashes) {
                val url = "https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=$hash"
                val resp =
                    when (val r = OnlineHttpClient.get(url, headers = cookieHeader(), referer = "https://www.kugou.com/")) {
                        is OnlineResult.Error -> {
                            AppLog.w(TAG, "酷狗取流 ${hash.take(8)} 请求失败: ${r.reason}")
                            continue
                        }
                        is OnlineResult.Success -> r.data
                    }
                val json = runCatching { JSONObject(resp.body) }.getOrNull()
                if (json == null) {
                    AppLog.w(TAG, "酷狗取流 ${hash.take(8)} 响应非 JSON")
                    continue
                }
                val playUrl = json.optString("url")
                AppLog.i(
                    TAG,
                    "酷狗取流 ${hash.take(8)} http=${resp.code} " +
                        "url=${if (playUrl.isEmpty()) "空" else playUrl.take(48)} " +
                        "privilege=${json.optString("privilege")} " +
                        "err=${json.optString("error").ifEmpty { json.optString("errmsg") }}",
                )
                if (playUrl.startsWith("http")) {
                    return@withContext OnlineResult.Success(
                        track.copy(
                            // 酷狗 m 站直链不需要 Referer；显式清空避免把 www.kugou.com 带给 sharefs CDN。
                            streamUrl = playUrl,
                            headers = emptyList(),
                            streamMime = "audio/mpeg",
                        ),
                    )
                }
            }
            // [V205·逆向「無名」音源] gateway /v5/url 是酷狗官方 Android 客户端的取流接口，
            // 比 m 站 getSongInfo 更正规（m 站是网页兜底，随时可能收紧）。
            // 签名算法来自 `無名v0.0.3.js`：参数按 key 排序后**无分隔符**拼接再 md5，
            // 前后各加盐 `OIlwieks28dk2k092lksi2UIkp`；key 参数 = md5(hash + 固定盐)。
            for (hash in hashes) {
                val v5 = kugouV5(hash)
                if (v5 != null) {
                    AppLog.i(TAG, "酷狗 v5 取流命中 ${hash.take(8)}: ${v5.take(48)}")
                    return@withContext OnlineResult.Success(
                        track.copy(
                            streamUrl = v5,
                            headers = emptyList(),
                            streamMime = "audio/mpeg",
                        ),
                    )
                }
            }
            OnlineResult.Error("酷狗该曲目暂无可用免费音源（可能需付费或无版权）")
        }

    /** 酷狗 gateway v5/url 签名取流；失败返回 null，由上层继续试下一个 hash。 */
    private suspend fun kugouV5(hash: String): String? {
        val params =
            linkedMapOf(
                "album_id" to "0",
                "userid" to cookieValue("userid").ifEmpty { cookieValue("kg_userid") }.ifEmpty { "0" },
                "area_code" to "1",
                "hash" to hash,
                "module" to "",
                "mid" to "123456",
                "appid" to "1005",
                "ssa_flag" to "is_fromtrack",
                "clientver" to "10086",
                "vipType" to "6",
                "ptype" to "0",
                // [V214] 已登录用户：把 Cookie 里的 token/userid 填入签名参数，服务端据此放行 VIP 歌曲。
                "token" to cookieValue("token"),
                "auth" to cookieValue("auth"),
                "mtype" to "0",
                "album_audio_id" to "0",
                "behavior" to "play",
                "clienttime" to (System.currentTimeMillis() / 1000).toString(),
                "pid" to "2",
                "key" to md5Hex(hash + "57ae12eb6890223e355ccfcb74edf70d10051234560"),
                "dfid" to "-",
                "pidversion" to "3001",
                "quality" to "128",
            )
        val keys = params.keys.sorted()
        val noSep = keys.joinToString("") { "$it=${params[it]}" }
        val withSep = keys.joinToString("&") { "$it=${params[it]}" }
        val signature = md5Hex("OIlwieks28dk2k092lksi2UIkp$noSep" + "OIlwieks28dk2k092lksi2UIkp")
        val url = "https://gateway.kugou.com/v5/url?$withSep&signature=$signature"
        val resp =
            when (val r =
                OnlineHttpClient.get(
                    url,
                    headers =
                        listOf(
                            "User-Agent: Android712-AndroidPhone-8983-18-0-NetMusic-wifi",
                            "KG-THash: 3e5ec6b",
                            "KG-Rec: 1",
                            "KG-RC: 1",
                            "x-router: tracker.kugou.com",
                        ) + cookieHeader(),
                )
            ) {
                is OnlineResult.Error -> {
                    AppLog.w(TAG, "酷狗 v5 请求失败: ${r.reason}")
                    return null
                }
                is OnlineResult.Success -> r.data
            }
        val root = runCatching { JSONObject(resp.body) }.getOrNull() ?: return null
        if (root.optInt("status") != 1) {
            AppLog.w(TAG, "酷狗 v5 ${hash.take(8)} status=${root.optInt("status")} ${root.optString("errmsg")}")
            return null
        }
        val playUrl = root.optJSONArray("url")?.optString(0).orEmpty()
        return playUrl.takeIf { it.startsWith("http") }?.replaceFirst("http://", "https://")
    }

    /**
     * [V204·逆向 lx-music] 酷狗歌词：`lyrics.kugou.com/search` 找候选（id + accesskey），
     * 再 `lyrics.kugou.com/download` 取 base64 的 LRC。两步都是公开接口、不需要登录。
     * 旧实现完全依赖影子插件的 `getLyric`，插件没装/崩了就没歌词。
     */
    override suspend fun lyrics(track: OnlineTrack): OnlineResult<List<String>> =
        withContext(Dispatchers.IO) {
            val hash = track.id.split(",").firstOrNull { isValidHash(it) } ?: ""
            if (hash.isEmpty()) return@withContext OnlineResult.Error("酷狗曲目 hash 无效")
            val searchUrl =
                "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc" +
                    "&keyword=${enc(track.title)}&hash=$hash" +
                    "&timelength=${track.durationMs}&lrctxt=1"
            val searchResp =
                when (val r =
                    OnlineHttpClient.get(searchUrl, referer = "https://www.kugou.com/")) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Success(emptyList())
                    is OnlineResult.Success -> r.data
                }
            val candidate =
                runCatching {
                    JSONObject(searchResp.body).optJSONArray("candidates")?.optJSONObject(0)
                }.getOrNull() ?: return@withContext OnlineResult.Success(emptyList())
            val id = candidate.optString("id")
            val accessKey = candidate.optString("accesskey")
            if (id.isEmpty() || accessKey.isEmpty()) {
                return@withContext OnlineResult.Success(emptyList())
            }
            val dlUrl =
                "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id" +
                    "&accesskey=$accessKey&fmt=lrc&charset=utf8"
            val dlResp =
                when (val r =
                    OnlineHttpClient.get(dlUrl, referer = "https://www.kugou.com/")) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Success(emptyList())
                    is OnlineResult.Success -> r.data
                }
            val encoded =
                runCatching { JSONObject(dlResp.body).optString("content") }.getOrNull().orEmpty()
            if (encoded.isEmpty()) return@withContext OnlineResult.Success(emptyList())
            val lrc =
                runCatching {
                    String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                }.getOrNull().orEmpty()
            OnlineResult.Success(parseLrcLines(lrc))
        }
}

// ============================== 酷我 ==============================

/**
 * 酷我音乐（内置）。
 *
 * - 搜索：`search.kuwo.cn/r.s`（移动端公开接口，`rformat=json`；沙箱海外 IP 返回空，
 *   国内网络正常，真机需复测）
 * - 取流：`https://antiserver.kuwo.cn/anti.s?type=convert_url&rid=MUSIC_{id}&format=mp3&response=url`
 *   返回**纯文本 URL**（不是 JSON），实测可拿到 kw-bj.kuwo.cn 的真实 mp3 地址。
 * - 音质：搜索结果 `N_MINFO` 里 bitrate 4000=flac24bit、2000=flac、320/128=有损。
 */
class KuwoSource(appContext: Context) : BuiltinPlatformSource(appContext) {
    override val sourceId: String = "kuwo"
    override val displayName: String = "酷我音乐"
    // [V214] 支持用户粘贴自己的 VIP/会员 Cookie 登录，取流时带上以播已购/VIP 歌曲。
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH, OnlineSource.Capability.LOGIN_COOKIE)

    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext OnlineResult.Success(OnlineSearchResult())
            val url =
                "https://search.kuwo.cn/r.s?client=kt&all=${enc(query)}&pn=$page&rn=30" +
                    "&uid=794762570&ver=kwplayer_ar_9.2.2.1&vipver=1&show_copyright_off=1" +
                    "&newver=1&ft=music&cluster=0&strategy=2012&encoding=utf8&rformat=json" +
                    "&vermerge=1&mobi=1&issubtitle=1"
            val resp =
                when (val r =
                    OnlineHttpClient.get(url, referer = "https://www.kuwo.cn/")) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
                    is OnlineResult.Success -> r.data
                }
            runCatching {
                val root = JSONObject(resp.body)
                val list = root.optJSONArray("abslist")
                val tracks = ArrayList<OnlineTrack>(list?.length() ?: 0)
                for (i in 0 until (list?.length() ?: 0)) {
                    val o = list!!.optJSONObject(i) ?: continue
                    val title = o.optString("SONGNAME").trim()
                    if (title.isEmpty()) continue
                    val rid = o.optString("MUSICRID").removePrefix("MUSIC_")
                    if (rid.isEmpty()) continue
                    val minfo = o.optString("N_MINFO")
                    val hiRes = minfo.contains("bitrate:4000")
                    val lossless = minfo.contains("bitrate:2000")
                    tracks +=
                        OnlineTrack(
                            id = rid,
                            title = title,
                            artist =
                                o.optString("ARTIST").replace("&", "、").ifEmpty { "未知" },
                            album = o.optString("ALBUM"),
                            durationMs = o.optLong("DURATION") * 1000L,
                            sourceId = sourceId,
                            bitDepthHint = if (hiRes) 24 else 16,
                            hiRes = hiRes || lossless,
                        )
                }
                AppLog.i(TAG, "酷我搜索「$query」返回 ${tracks.size} 条")
                OnlineResult.Success(OnlineSearchResult(tracks = tracks))
            }.getOrElse {
                logW("搜索解析失败: ${it.message}")
                OnlineResult.Error("酷我结果解析失败")
            }
        }

    override suspend fun stream(track: OnlineTrack, quality: Int): OnlineResult<OnlineTrack> =
        withContext(Dispatchers.IO) {
            val rid = track.id.removePrefix("MUSIC_")
            if (rid.isEmpty()) return@withContext OnlineResult.Error("酷我曲目 id 无效")
            val url =
                "https://antiserver.kuwo.cn/anti.s?type=convert_url&rid=MUSIC_$rid" +
                    "&format=mp3&response=url"
            val resp =
                when (val r =
                    OnlineHttpClient.get(url, headers = cookieHeader(), referer = "https://www.kuwo.cn/")) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
                    is OnlineResult.Success -> r.data
                }
            val text = resp.body.trim()
            if (text.startsWith("http")) {
                OnlineResult.Success(
                    track.copy(streamUrl = text, headers = emptyList(), streamMime = "audio/mpeg"),
                )
            } else {
                OnlineResult.Error("酷我该曲目暂无可用音源（可能需付费或无版权）")
            }
        }

    /**
     * [V204·逆向 lx-music] 酷我歌词：`m.kuwo.cn/newh5/singles/songinfoandlrc?musicId={rid}`，
     * 返回 `data.lrclist[].lineLyric`，天然逐行、无时间戳，直接映射 `List<String>`。
     */
    override suspend fun lyrics(track: OnlineTrack): OnlineResult<List<String>> =
        withContext(Dispatchers.IO) {
            val rid = track.id.removePrefix("MUSIC_").substringBefore(',').trim()
            if (rid.isEmpty()) return@withContext OnlineResult.Error("酷我曲目 id 无效")
            val url = "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=$rid"
            val resp =
                when (val r =
                    OnlineHttpClient.get(url, referer = "https://www.kuwo.cn/")) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Success(emptyList())
                    is OnlineResult.Success -> r.data
                }
            val list =
                runCatching {
                    JSONObject(resp.body).optJSONObject("data")?.optJSONArray("lrclist")
                }.getOrNull() ?: return@withContext OnlineResult.Success(emptyList())
            val lines = ArrayList<String>(list.length())
            for (i in 0 until list.length()) {
                val line = list.optJSONObject(i)?.optString("lineLyric").orEmpty().trim()
                if (line.isNotEmpty()) lines += line
            }
            OnlineResult.Success(lines)
        }
}

// ============================== QQ 音乐 ==============================

/**
 * QQ 音乐（内置，仅搜索）。
 *
 * [V207] 搜索改用 `u.y.qq.com/cgi-bin/musics.fcg` + zzc 签名（旧 `client_search_cp`
 * 真机实测 HTTP 500）。取流仍走 `musicu.fcg` 的 vkey，由 StreamFallbackChain 提供。
 */
class QQMusicSource(appContext: Context) : BuiltinPlatformSource(appContext) {
    override val sourceId: String = "qqmusic"
    override val displayName: String = "QQ音乐"
    // [V214] 支持用户粘贴自己的 VIP/会员 Cookie 登录，取流时带上以播已购/VIP 歌曲。
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH, OnlineSource.Capability.LOGIN_COOKIE)

    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext OnlineResult.Success(OnlineSearchResult())
            // [V207·QQ搜索500根治] 旧 client_search_cp 实测 HTTP 500（真机截图同款）。
            // 换 LX v2.12.7 在用的 `u.y.qq.com/cgi-bin/musics.fcg` + zzc 签名 POST。
            val payload =
                JSONObject().apply {
                    put(
                        "comm",
                        JSONObject().apply {
                            put("_channelid", "0")
                            put("_os_version", "6.2.9200-2")
                            put("ct", "19")
                            put("cv", "2151")
                            put("guid", "1F70E520B2EAA7D25E11760783C53CA9")
                            put("patch", "118")
                            put("tmeAppID", "qqmusic")
                            put("tmeLoginType", 0)
                            put("uin", "0")
                            put("wid", "7223299733393904640")
                        },
                    )
                    put(
                        "music.search.SearchCgiService",
                        JSONObject().apply {
                            put("module", "music.search.SearchCgiService")
                            put("method", "DoSearchForQQMusicDesktop")
                            put(
                                "param",
                                JSONObject().apply {
                                    put("grp", 1)
                                    put("num_per_page", 30)
                                    put("page_num", page + 1)
                                    put("query", query)
                                    put("remoteplace", "txt.newclient.top")
                                    put("search_type", 0)
                                    put("searchid", System.currentTimeMillis().toString())
                                },
                            )
                        },
                    )
                }.toString()
            val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
            val url = "https://u.y.qq.com/cgi-bin/musics.fcg?sign=${qqZzcSign(payload)}"
            val resp =
                when (val r =
                    OnlineHttpClient.post(
                        url,
                        body,
                        headers = listOf("User-Agent: QQMusic 14090508(android 12)"),
                        referer = "https://y.qq.com/",
                    )
                ) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
                    is OnlineResult.Success -> r.data
                }
            runCatching {
                val root = JSONObject(resp.body)
                val service = root.optJSONObject("music.search.SearchCgiService")
                    ?: root.optJSONObject("req")
                val song =
                    service?.optJSONObject("data")?.optJSONObject("body")?.optJSONObject("song")
                        ?: root.optJSONObject("data")?.optJSONObject("song")
                val list = song?.optJSONArray("list")
                val tracks = ArrayList<OnlineTrack>(list?.length() ?: 0)
                for (i in 0 until (list?.length() ?: 0)) {
                    val o = list!!.optJSONObject(i) ?: continue
                    // 老接口 client_search_cp 是扁平字段（songmid/songname/albummid/sizeflac），
                    // 新接口是嵌套字段（mid/title/album.mid/file.size_flac）——两种都兼容。
                    val title =
                        o.optString("title").ifEmpty { o.optString("songname") }.trim()
                    val mid = o.optString("mid").ifEmpty { o.optString("songmid") }
                    if (title.isEmpty() || mid.isEmpty()) continue
                    val singers = o.optJSONArray("singer")
                    val artist =
                        buildString {
                            for (s in 0 until (singers?.length() ?: 0)) {
                                val name = singers!!.optJSONObject(s)?.optString("name").orEmpty()
                                if (name.isNotEmpty()) {
                                    if (isNotEmpty()) append("、")
                                    append(name)
                                }
                            }
                        }.ifEmpty { "未知" }
                    val albumObj = o.optJSONObject("album")
                    val albumName =
                        albumObj?.optString("name").orEmpty().ifEmpty { o.optString("albumname") }
                    val albumMid =
                        albumObj?.optString("mid").orEmpty().ifEmpty { o.optString("albummid") }
                    val file = o.optJSONObject("file")
                    val hasFlac =
                        (file?.optLong("size_flac") ?: o.optLong("sizeflac")) > 0L
                    val hasHiRes =
                        (file?.optLong("size_hires") ?: o.optLong("sizehires")) > 0L
                    tracks +=
                        OnlineTrack(
                            id = mid,
                            title = title,
                            artist = artist,
                            album = albumName,
                            artworkUrl =
                                albumMid.takeIf { it.isNotEmpty() }?.let {
                                    "https://y.gtimg.cn/music/photo_new/T002R500x500M000$it.jpg"
                                },
                            durationMs = o.optLong("interval") * 1000L,
                            sourceId = sourceId,
                            bitDepthHint = if (hasHiRes) 24 else 16,
                            hiRes = hasHiRes,
                        )
                }
                AppLog.i(TAG, "QQ音乐搜索「$query」返回 ${tracks.size} 条")
                OnlineResult.Success(OnlineSearchResult(tracks = tracks))
            }.getOrElse {
                logW("搜索解析失败: ${it.message}")
                OnlineResult.Error("QQ音乐结果解析失败")
            }
        }

    override suspend fun stream(track: OnlineTrack, quality: Int): OnlineResult<OnlineTrack> =
        OnlineResult.Error("QQ音乐取流需官方签名，本版未内置；将自动切换到其它源")
}

// ============================== 咪咕 ==============================

/**
 * 咪咕音乐（内置，仅搜索）。
 *
 * 搜索用 `app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do`（移动端公开接口）。
 * 取流需听审签名（mrc 加密），本轮同样交给「同曲自动换源」兜底。
 */
class MiguSource(appContext: Context) : BuiltinPlatformSource(appContext) {
    override val sourceId: String = "migu"
    override val displayName: String = "咪咕音乐"
    // [V214] 支持用户粘贴自己的 VIP/会员 Cookie 登录，取流时带上以播已购/VIP 歌曲。
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH, OnlineSource.Capability.LOGIN_COOKIE)

    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext OnlineResult.Success(OnlineSearchResult())
            // lx v1.9.4 实际在用的 v3 搜索（app.c.nf 那套已不稳）：返回 songResultData.resultList
            val switch =
                """{"song":1,"album":0,"singer":0,"tagSong":1,"mvSong":0,"bestShow":1,"songlist":0,"lyricSong":0}"""
            val url =
                "https://jadeite.migu.cn/music_search/v3/search/searchAll?isCorrect=0&isCopyright=1" +
                    "&searchSwitch=${enc(switch)}&pageSize=30&text=${enc(query)}" +
                    "&pageNo=${page + 1}&sort=0&sid=USS"
            // [V204·逆向 lx-music] 咪咕 v3 搜索不是裸接口：必须带 deviceId/timestamp/sign/channel
            // 四个头，否则服务端直接返 `{"code":"411","info":"参数异常"}`（旧实现真机/沙箱都这样）。
            // 签名算法取自 lx-music `mg/musicSearch.js` 的 createSignature：
            //   md5(搜索词 + signatureMd5 + "yyapp2d16148780a1dcc7408e06336b98cfd50" + deviceId + 毫秒时间戳)
            val time = System.currentTimeMillis().toString()
            val deviceId = "963B7AA0D21511ED807EE5846EC87D20"
            val signatureMd5 = "6cdc72a439cef99a3418d2a78aa28c73"
            val sign =
                md5Hex(
                    query + signatureMd5 +
                        "yyapp2d16148780a1dcc7408e06336b98cfd50" + deviceId + time,
                )
            val resp =
                when (val r =
                    OnlineHttpClient.get(
                        url,
                        headers =
                            listOf(
                                "uiVersion: A_music_3.6.1",
                                "deviceId: $deviceId",
                                "timestamp: $time",
                                "sign: $sign",
                                "channel: 0146921",
                                "User-Agent: Mozilla/5.0 (Linux; U; Android 11.0.0; zh-cn; MI 11 " +
                                    "Build/OPR1.170623.032) AppleWebKit/534.30 (KHTML, like Gecko) " +
                                    "Version/4.0 Mobile Safari/534.30",
                            ),
                        referer = "https://music.migu.cn/",
                    )
                ) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
                    is OnlineResult.Success -> r.data
                }
            runCatching {
                val root = JSONObject(resp.body)
                val result = root.optJSONObject("songResultData")
                val list = result?.optJSONArray("resultList")
                val tracks = ArrayList<OnlineTrack>(list?.length() ?: 0)
                for (i in 0 until (list?.length() ?: 0)) {
                    val o = list!!.optJSONObject(i) ?: continue
                    val title = o.optString("name").trim()
                    // [V204] 取流接口 listen-url 要的是 copyrightId（如 60054701991），
                    // 不是 songId（如 155545）。旧实现优先 songId → 取流永远查不到。
                    val id = o.optString("copyrightId").ifEmpty { o.optString("songId") }
                    if (title.isEmpty() || id.isEmpty()) continue
                    // v3 字段：singerList（不是 singers）、album 是字符串、duration 秒。
                    val singers = o.optJSONArray("singerList") ?: o.optJSONArray("singers")
                    val artist =
                        buildString {
                            for (s in 0 until (singers?.length() ?: 0)) {
                                val name =
                                    singers!!.optJSONObject(s)?.optString("name").orEmpty()
                                if (name.isNotEmpty()) {
                                    if (isNotEmpty()) append("、")
                                    append(name)
                                }
                            }
                        }.ifEmpty { "未知" }
                    val albumName =
                        o.optString("album").ifEmpty { o.optJSONObject("album")?.optString("name").orEmpty() }
                    val durationSec = o.optString("duration").toLongOrNull() ?: 0L
                    // 音质档位在 newRateFormats/rateFormats[].formatType：ZQ24=24bit、SQ=无损。
                    var hiRes = false
                    var lossless = false
                    val formats = o.optJSONArray("newRateFormats") ?: o.optJSONArray("rateFormats")
                    for (f in 0 until (formats?.length() ?: 0)) {
                        when (formats!!.optJSONObject(f)?.optString("formatType")?.uppercase()) {
                            "ZQ24" -> hiRes = true
                            "SQ" -> lossless = true
                        }
                    }
                    val img =
                        o.optString("img3").ifEmpty { o.optString("img2") }
                            .ifEmpty { o.optString("img1") }
                            .let { if (it.startsWith("/")) "https://d.musicapp.migu.cn$it" else it }
                            .takeIf { it.startsWith("http") }
                    tracks +=
                        OnlineTrack(
                            id = id,
                            title = title,
                            artist = artist,
                            album = albumName,
                            artworkUrl = img,
                            durationMs = durationSec * 1000L,
                            sourceId = sourceId,
                            bitDepthHint = if (hiRes) 24 else 16,
                            hiRes = hiRes || lossless,
                        )
                }
                AppLog.i(TAG, "咪咕搜索「$query」返回 ${tracks.size} 条")
                OnlineResult.Success(OnlineSearchResult(tracks = tracks))
            }.getOrElse {
                logW("搜索解析失败: ${it.message}")
                OnlineResult.Error("咪咕结果解析失败")
            }
        }

    /**
     * [V204·逆向 lx-music 内置源] 咪咕官方播放地址接口 `listen-url`。
     *
     * lx 的 `mg/songId.js` 里保留了完整调用（虽然被注释）：
     * `https://app.c.nf.migu.cn/MIGUM2.0/v2.0/content/listen-url?netType=00&resourceType=2&songId={copyrightId}&toneFlag=PQ`
     * 必须带 `channel: 0146921`，否则返回 `299999 channel不能为空`。
     * 音质档：SQ=无损、HQ=320k、PQ=128k，逐个降级试。
     */
    override suspend fun stream(track: OnlineTrack, quality: Int): OnlineResult<OnlineTrack> =
        withContext(Dispatchers.IO) {
            val songId = track.id.substringBefore(',').trim()
            if (songId.isEmpty()) return@withContext OnlineResult.Error("咪咕曲目 id 无效")
            for (flag in listOf("SQ", "HQ", "PQ")) {
                // [V205·逆向「無名」] 用 v2.4 的 strategy 接口（与酷狗 v5 同批逆向所得）：
                // `resourceType=E`、`netType=01`、`channel=014000D` 是移动端正式参数；
                // 旧 v2.0/content 接口在部分曲目上会直接“歌曲下线”。
                val url =
                    "https://app.c.nf.migu.cn/MIGUM2.0/strategy/listen-url/v2.4" +
                        "?netType=01&resourceType=E&songId=$songId&toneFlag=$flag"
                val resp =
                    when (val r =
                        OnlineHttpClient.get(
                            url,
                            // [V214] 已登录用户带上咪咕 token/aversionid 与完整 Cookie，放行会员曲目。
                            headers = listOf("channel: 014000D") +
                                cookieValue("token").takeIf { it.isNotEmpty() }
                                    ?.let { listOf("token: $it") }.orEmpty() +
                                cookieValue("aversionid").takeIf { it.isNotEmpty() }
                                    ?.let { listOf("aversionid: $it") }.orEmpty() +
                                cookieHeader(),
                            referer = "https://music.migu.cn/",
                        )
                    ) {
                        is OnlineResult.Error -> continue
                        is OnlineResult.Success -> r.data
                    }
                val root = runCatching { JSONObject(resp.body) }.getOrNull() ?: continue
                if (root.optString("code") != "000000") {
                    AppLog.w(TAG, "咪咕取流 $flag 拒绝: ${root.optString("info")}")
                    continue
                }
                val data = root.optJSONObject("data") ?: continue
                val playUrl = data.optString("url").orEmpty()
                if (!playUrl.startsWith("http")) {
                    AppLog.w(TAG, "咪咕取流 $flag 未返回 url")
                    continue
                }
                val mime =
                    when (data.optString("formatType").lowercase()) {
                        "flac" -> "audio/flac"
                        "m4a", "mp4" -> "audio/mp4"
                        else -> "audio/mpeg"
                    }
                AppLog.i(TAG, "咪咕取流命中 $flag: ${track.title}")
                return@withContext OnlineResult.Success(
                    track.copy(
                        streamUrl = playUrl.replaceFirst("http://", "https://"),
                        headers = emptyList(),
                        streamMime = mime,
                    ),
                )
            }
            OnlineResult.Error("咪咕该曲目暂无可用音源（可能需付费或无版权）")
        }
}
