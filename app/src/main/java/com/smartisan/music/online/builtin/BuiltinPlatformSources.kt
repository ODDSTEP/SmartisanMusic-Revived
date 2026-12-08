package com.smartisan.music.online.builtin

import android.content.Context
import com.smartisan.music.diagnostics.AppLog
import com.smartisan.music.online.LoginState
import com.smartisan.music.online.OnlineCollection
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
     * 登录相关全部委托给影子插件：
     * - 有插件 → 用插件真实的扫码/Cookie/登录态（用户原本的酷狗登录入口不会因为原生化而消失）
     * - 无插件 → 明确告知"无需登录即可搜索播放"，不伪造已登录状态
     */
    override suspend fun loginState(): OnlineResult<LoginState> =
        shadow()?.loginState() ?: OnlineResult.Success(LoginState(false))

    override suspend fun logout() {
        shadow()?.logout()
    }

    override suspend fun loginCookie(cookie: String): OnlineResult<LoginState> =
        shadow()?.loginCookie(cookie)
            ?: OnlineResult.Error("${displayName}无需登录即可搜索与播放")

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

    /** 形如 32 位十六进制且不全为 0 的 hash 才有效（酷狗结果里常出现 "0000..." 占位）。 */
    protected fun isValidHash(hash: String?): Boolean =
        hash != null && hash.length >= 20 && hash.any { it != '0' }

    protected fun logW(message: String) = AppLog.w("BuiltinSource", "${sourceId}: $message")
}

// ============================== 酷狗 ==============================

/**
 * 酷狗音乐（内置）。
 *
 * - 搜索：`songsearch.kugou.com/song_search_v2`（Web 端公开接口，无签名）
 * - 取流：`m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=`（实测返回 sharefs CDN 直链）
 * - 音质：搜索结果同时给 FileHash(128k) / HQFileHash(320k) / SQFileHash(无损) / ResFileHash(Hi-Res)，
 *   把这些 hash 按优先级编码进 [OnlineTrack.id]（逗号分隔），取流时依次尝试，全失败才算失败。
 */
class KugouSource(appContext: Context) : BuiltinPlatformSource(appContext) {
    override val sourceId: String = "kugou"
    override val displayName: String = "酷狗音乐"
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH)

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
                OnlineResult.Success(OnlineSearchResult(tracks = tracks))
            }.getOrElse {
                logW("搜索解析失败: ${it.message}")
                OnlineResult.Error("酷狗结果解析失败")
            }
        }

    override suspend fun stream(track: OnlineTrack, quality: Int): OnlineResult<OnlineTrack> =
        withContext(Dispatchers.IO) {
            val hashes = track.id.split(",").filter { isValidHash(it) }
            for (hash in hashes) {
                val url = "http://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=$hash"
                val resp =
                    when (val r =
                        OnlineHttpClient.get(url, referer = "https://www.kugou.com/")) {
                        is OnlineResult.Error -> continue
                        is OnlineResult.Success -> r.data
                    }
                val playUrl =
                    runCatching { JSONObject(resp.body).optString("url") }.getOrDefault("")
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
            OnlineResult.Error("酷狗该曲目暂无可用免费音源（可能需付费或无版权）")
        }
}

// ============================== 酷我 ==============================

/**
 * 酷我音乐（内置）。
 *
 * - 搜索：`search.kuwo.cn/r.s`（移动端公开接口，`rformat=json`；沙箱海外 IP 返回空，
 *   国内网络正常，真机需复测）
 * - 取流：`antiserver.kuwo.cn/anti.s?type=convert_url&rid=MUSIC_{id}&format=mp3&response=url`
 *   返回**纯文本 URL**（不是 JSON），实测可拿到 kw-bj.kuwo.cn 的真实 mp3 地址。
 * - 音质：搜索结果 `N_MINFO` 里 bitrate 4000=flac24bit、2000=flac、320/128=有损。
 */
class KuwoSource(appContext: Context) : BuiltinPlatformSource(appContext) {
    override val sourceId: String = "kuwo"
    override val displayName: String = "酷我音乐"
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH)

    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext OnlineResult.Success(OnlineSearchResult())
            val url =
                "http://search.kuwo.cn/r.s?client=kt&all=${enc(query)}&pn=$page&rn=30" +
                    "&uid=794762570&ver=kwplayer_ar_9.2.2.1&vipver=1&show_copyright_off=1" +
                    "&newver=1&ft=music&cluster=0&strategy=2012&encoding=utf8&rformat=json" +
                    "&vermerge=1&mobi=1&issubtitle=1"
            val resp =
                when (val r =
                    OnlineHttpClient.get(url, referer = "http://www.kuwo.cn/")) {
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
                "http://antiserver.kuwo.cn/anti.s?type=convert_url&rid=MUSIC_$rid" +
                    "&format=mp3&response=url"
            val resp =
                when (val r =
                    OnlineHttpClient.get(url, referer = "http://www.kuwo.cn/")) {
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
}

// ============================== QQ 音乐 ==============================

/**
 * QQ 音乐（内置，仅搜索）。
 *
 * 搜索用 `c.y.qq.com/soso/fcgi-bin/client_search_cp`（PC 端公开搜索，无需登录）。
 * 取流需 vkey 签名（`u.y.qq.com/cgi-bin/musicu.fcg` + sign），比其他平台复杂得多，
 * 本轮不伪造：stream 返回明确原因，交给聚合页的「同曲自动换源」去酷狗/酷我播。
 */
class QQMusicSource(appContext: Context) : BuiltinPlatformSource(appContext) {
    override val sourceId: String = "qqmusic"
    override val displayName: String = "QQ音乐"
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH)

    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext OnlineResult.Success(OnlineSearchResult())
            val url =
                "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298" +
                    "&new_json=1&remoteplace=txt.yqq.song&searchid=0&t=0&aggr=1&cr=1" +
                    "&catZhida=1&lossless=0&flag_qc=0&p=${page + 1}&n=30&w=${enc(query)}" +
                    "&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8" +
                    "&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
            val resp =
                when (val r = OnlineHttpClient.get(url, referer = "https://y.qq.com/")) {
                    is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
                    is OnlineResult.Success -> r.data
                }
            runCatching {
                val root = JSONObject(resp.body)
                val song = root.optJSONObject("data")?.optJSONObject("song")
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
    override val baseCapabilities: Set<OnlineSource.Capability> =
        setOf(OnlineSource.Capability.SEARCH)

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
            val resp =
                when (val r =
                    OnlineHttpClient.get(url, referer = "https://music.migu.cn/")) {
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
                    val id = o.optString("songId").ifEmpty { o.optString("copyrightId") }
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
                            .let { if (it.startsWith("/")) "http://d.musicapp.migu.cn$it" else it }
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
                OnlineResult.Success(OnlineSearchResult(tracks = tracks))
            }.getOrElse {
                logW("搜索解析失败: ${it.message}")
                OnlineResult.Error("咪咕结果解析失败")
            }
        }

    override suspend fun stream(track: OnlineTrack, quality: Int): OnlineResult<OnlineTrack> =
        OnlineResult.Error("咪咕取流需官方听审签名，本版未内置；将自动切换到其它源")
}
