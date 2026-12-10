package com.smartisan.music.online.netease

import android.content.Context
import com.smartisan.music.diagnostics.AppLog
import com.smartisan.music.online.*
import com.smartisan.music.online.OnlineSource.Capability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * [在线音乐·网易云] 原生适配器，实现 [OnlineSource]。
 *
 * API 移植自开源 NeteaseCloudMusicApi 生态（weapi/eapi 公开算法），
 * 不走任何 VIP 解锁/版权绕过——能否播放取决于账号权益，如实返回错误。
 *
 * 风控提示（2025+ 网易风控严格）：本实现只做搜索/歌单/播放/扫码等正常用户行为，
 * 不做刷歌/批量拉取，避免账号风险。
 */
class NeteaseSource(private val context: Context) : OnlineSource {
    override val sourceId = "netease"
    override val displayName = "网易云音乐"
    override val capabilities = setOf(
        Capability.SEARCH,
        Capability.LOGIN_QR,
        Capability.LOGIN_COOKIE,
        Capability.PLAYLISTS,
        Capability.FAVORITES,
        Capability.LYRICS,
        Capability.RECOMMEND,
    )

    companion object {
        private const val TAG = "NeteaseSource"
        private const val BASE = "https://music.163.com"
        private const val CRED_KEY = "netease_cred"
        // [V178·二维码接口纠错] 旧的 /login/qr/key、/login/qr/check 是 NeteaseCloudMusicApi
        // 的**路由名**，不是网易的 URL：直接 GET 会 302 跳登录页 → 真机拿到 HTML，
        // 日志里就是"网易返回了网页而非数据（风控拦截）"。UA/Cookie 不是主因。
        // 实测（2026-12-07 沙箱）网易真正可用的明文接口：
        //   POST https://music.163.com/api/login/qrcode/unikey  body: type=1
        //        → 200 {"code":200,"unikey":"..."}（unikey 在**顶层**，不在 data 里）
        //   GET  https://music.163.com/api/login/qrcode/client/login?key=..&type=1
        //        → {"code":801,"message":"等待扫码"}，803 成功时顶层带 cookie
        // 桌面 UA + os=pc 仍保留：网易对移动端 UA 会额外加验证。
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private val QR_HEADERS = listOf(
            "User-Agent: $DESKTOP_UA",
            "Cookie: os=pc; appver=2.10.13",
            "Accept: application/json, text/plain, */*",
            "Referer: $BASE/",
        )
    }

    private data class Cred(val cookie: String, val uid: String, val nickname: String, val avatar: String)
    private fun loadCred(): Cred? = OnlineCredentialStore.load(context, CRED_KEY)?.let { raw ->
        runCatching {
            val j = JSONObject(raw)
            Cred(j.optString("cookie"), j.optString("uid"), j.optString("nickname"), j.optString("avatar"))
        }.getOrNull()
    }
    private fun saveCred(c: Cred) {
        val j = JSONObject().apply {
            put("cookie", c.cookie); put("uid", c.uid); put("nickname", c.nickname); put("avatar", c.avatar)
        }
        OnlineCredentialStore.save(context, CRED_KEY, j.toString())
    }
    private fun csrfToken(): String = loadCred()?.cookie?.let { cookie ->
        Regex("__csrf=([^;]+)").find(cookie)?.groupValues?.get(1)
    }.orEmpty()

    /** WEAPI POST（搜索/歌单/登录等）。 */
    private suspend fun weapi(path: String, payload: JSONObject): OnlineResult<JSONObject> =
        withContext(Dispatchers.IO) {
            val (params, encSecKey) = NeteaseCrypto.weapi(payload)
            val body = FormBody.Builder()
                .add("params", params)
                .add("encSecKey", encSecKey)
                .add("csrf_token", csrfToken())
                .build()
            val resp = when (val r = OnlineHttpClient.post(
                "$BASE/weapi/$path", body, headers = cookieHeaders(),
            )) {
                is OnlineResult.Success -> r.data
                is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
            }
            parseNetease(resp.body)
        }

    /** EAPI POST（播放 URL）。 */
    private suspend fun eapi(path: String, payload: JSONObject): OnlineResult<JSONObject> =
        withContext(Dispatchers.IO) {
            val params = NeteaseCrypto.eapi(path, payload)
            val body = FormBody.Builder().add("params", params).build()
            // [V214] EAPI 400「参数错误」根因：网易服务端要求一套客户端头，裸请求（只带 params）会被判参数错误。
            // 参照 NeteaseCloudMusicApi / LX 源脚本的标准头补齐；登录态 cookieHeaders 仍叠加在上。
            // 登录 Cookie 与客户端基础 Cookie 必须合成一个 Cookie 头（同名 header 会被覆盖）。
            val userCookie = loadCred()?.cookie?.takeIf { it.isNotEmpty() }
            val baseCookie = listOf("os=pc", "appver=3.1.10", "versioncode=140", "buildver=2026-12-10")
            val fullCookie = (baseCookie + listOfNotNull(userCookie)).joinToString("; ")
            val eapiHeaders = listOf(
                "User-Agent: Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36",
                "Content-Type: application/x-www-form-urlencoded",
                "Cookie: $fullCookie",
            )
            val resp = when (val r = OnlineHttpClient.post(
                "$BASE$path", body, headers = eapiHeaders,
            )) {
                is OnlineResult.Success -> r.data
                is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
            }
            parseNetease(resp.body)
        }

    private fun cookieHeaders(): List<String> =
        loadCred()?.cookie?.takeIf { it.isNotEmpty() }?.let { listOf("Cookie: $it") } ?: emptyList()

    private fun parseNetease(body: String): OnlineResult<JSONObject> = runCatching {
        val j = JSONObject(body)
        val code = j.optInt("code", 200)
        // 网易成功常见 code=200，扫码轮询用 801/802/803/800（由调用方单独处理）
        when (code) {
            in listOf(200, 801, 802, 803, 800) -> OnlineResult.Success(j)
            // [V189·网易云治本] -460/-462 是风控人机验证（data.verifyUrl=st.music.163.com/encrypt-pages）。
            // 旧实现把所有负数笼统报"网易云错误 -462: ..."，上层又只留"无播放数据"，真实码丢失。
            // 控制变量实测（本沙箱）：EAPI/WEAPI/换path/加NMTID/换头全部 -462，连搜索接口也是
            // ——出口IP被全局风控、需人机验证，纯 JVM 无法也不应自动破解。如实透传，给用户可操作提示。
            -460, -462 -> {
                val detail = j.optJSONObject("data")
                val verifyType = detail?.optInt("verifyType", -1) ?: -1
                val msg = j.optString("msg", j.optString("message", ""))
                AppLog.w(TAG, "网易云风控 code=$code verifyType=$verifyType msg=$msg")
                OnlineResult.Error("网易云风控拦截（$code）：请在网易云完成验证或换网络/登录后重试")
            }
            else -> if (code < 0) {
                OnlineResult.Error("网易云错误 $code: ${j.optString("msg", j.optString("message", ""))}")
            } else OnlineResult.Success(j) // 正码（如二维码 802/803 的变体）交调用方处理
        }
    }.getOrElse { OnlineResult.Error("解析失败: ${it.message}") }

    // ---- 登录 ----
    override suspend fun loginState(): OnlineResult<LoginState> = withContext(Dispatchers.IO) {
        val cred = loadCred()
        if (cred == null || cred.cookie.isEmpty()) return@withContext OnlineResult.Success(LoginState(false))
        when (val r = weapi("nuser/account/get", JSONObject())) {
            is OnlineResult.Success -> {
                val account = r.data.optJSONObject("account") ?: return@withContext OnlineResult.Success(LoginState(false))
                if (account.optInt("id", 0) == 0) {
                    OnlineCredentialStore.clear(context, CRED_KEY)
                    OnlineResult.Success(LoginState(false))
                } else {
                    val profile = r.data.optJSONObject("profile") ?: JSONObject()
                    saveCred(Cred(cred.cookie, account.optLong("id").toString(), profile.optString("nickname"), profile.optString("avatarUrl")))
                    OnlineResult.Success(
                        LoginState(
                            loggedIn = true,
                            nickname = profile.optString("nickname"),
                            avatarUrl = profile.optString("avatarUrl"),
                            userId = account.optLong("id").toString(),
                        )
                    )
                }
            }
            // [V207·扫码登录态根治] 用户反馈：扫码页已显示用户名，退出后再进来却是未登录。
            // 根因：qrCheck 803 已拿到网易官方返回的 cookie + userId + nickname（登录成功铁证）
            // 并存进 cred，但这里二次调用 weapi("nuser/account/get") 若被风控返回 -462，
            // 旧代码一律判未登录，把已存的真登录态抹掉。
            // 修法：验证请求失败时回退到 cred 里保存的扫码结果——只要 cookie 在，
            // 就认这个已确认的登录态，不再让风控把登录状态吃掉。
            is OnlineResult.Error -> {
                val saved = cred
                if (saved != null && saved.cookie.isNotEmpty() && saved.uid.isNotEmpty()) {
                    AppLog.w(TAG, "网易账号验证请求失败（可能被风控），回退到已保存的扫码登录态")
                    OnlineResult.Success(
                        LoginState(
                            loggedIn = true,
                            nickname = saved.nickname.ifEmpty { "网易云用户" },
                            avatarUrl = saved.avatar,
                            userId = saved.uid,
                        ),
                    )
                } else {
                    OnlineResult.Success(LoginState(false))
                }
            }
        }
    }

    override suspend fun logout() { OnlineCredentialStore.clear(context, CRED_KEY) }

    override suspend fun loginCookie(cookie: String): OnlineResult<LoginState> = withContext(Dispatchers.IO) {
        if (!cookie.contains("MUSIC_U") && !cookie.contains("__csrf")) {
            return@withContext OnlineResult.Error("Cookie 需包含 MUSIC_U 或 __csrf")
        }
        saveCred(Cred(cookie, "", "", ""))
        loginState()
    }

    /**
     * [1.4.47·扫码HTML根治] 网易风控：明文扫码接口不带 Referer/浏览器 UA 时，
     * 会返回登录页 HTML（`<!DOCTYPE html>`），旧代码直接 JSONObject(body) →
     * "Value <!DOCTYPE of type" 报错。这里补 Referer，并在解析前识别非 JSON 响应，
     * 给出可行动的提示而不是抛底层解析异常。
     */
    private fun guardJson(body: String): OnlineResult.Error? {
        val t = body.trim()
        return when {
            t.isEmpty() -> OnlineResult.Error("服务器无响应，请稍后重试")
            t.startsWith("<!DOCTYPE", true) || t.startsWith("<html", true) ->
                OnlineResult.Error("网易返回了网页而非数据（风控拦截），稍后重试或用 Cookie 登录")
            !t.startsWith("{") && !t.startsWith("[") ->
                OnlineResult.Error("响应格式异常：${t.take(40)}")
            else -> null
        }
    }

    override suspend fun qrKey(): OnlineResult<QrSession> = withContext(Dispatchers.IO) {
        // [V178] 网易明文取码接口是 POST /api/login/qrcode/unikey（body type=1）。
        // 旧实现 GET /login/qr/key 是社区封装的路由名，网易侧不存在 → 302 → HTML。
        val resp = when (val r = OnlineHttpClient.post(
            "$BASE/api/login/qrcode/unikey",
            FormBody.Builder().add("type", "1").build(),
            headers = QR_HEADERS,
            referer = "$BASE/",
        )) {
            is OnlineResult.Success -> r.data
            is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
        }
        guardJson(resp.body)?.let { return@withContext it }
        runCatching {
            val j = JSONObject(resp.body)
            if (j.optInt("code", -1) != 200) {
                return@runCatching OnlineResult.Error("二维码 key 失败（code=${j.optInt("code")}）")
            }
            // unikey 在顶层（实测返回 {"code":200,"unikey":"..."}），兼容部分封装包的 data.unikey。
            val key = j.optString("unikey").ifEmpty {
                j.optJSONObject("data")?.optString("unikey").orEmpty()
            }
            if (key.isEmpty()) return@runCatching OnlineResult.Error("无 unikey")
            val qrContent = "https://music.163.com/login?codekey=$key"
            OnlineResult.Success(QrSession(key, qrContent, qrContent))
        }.getOrElse { OnlineResult.Error(it.message ?: "二维码失败") }
    }

    override suspend fun qrCheck(key: String): OnlineResult<QrCheckResult> = withContext(Dispatchers.IO) {
        // [V178] 轮询同样换成网易真实明文接口 /api/login/qrcode/client/login。
        val resp = when (val r = OnlineHttpClient.get(
            "$BASE/api/login/qrcode/client/login?key=$key&type=1",
            referer = "$BASE/",
            headers = QR_HEADERS,
        )) {
            is OnlineResult.Success -> r.data
            is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
        }
        guardJson(resp.body)?.let { return@withContext OnlineResult.Success(QrCheckResult.Error(it.reason)) }
        runCatching {
            val j = JSONObject(resp.body)
            when (j.optInt("code")) {
                803 -> {
                    val cookie = j.optString("cookie")
                    if (cookie.isNotEmpty()) saveCred(Cred(cookie, j.optString("userId"), j.optString("nickname"), ""))
                    OnlineResult.Success(
                        QrCheckResult.Success(
                            LoginState(
                                loggedIn = true,
                                nickname = j.optString("nickname"),
                                userId = j.optString("userId"),
                            )
                        )
                    )
                }
                801 -> OnlineResult.Success(QrCheckResult.Pending)
                802 -> OnlineResult.Success(QrCheckResult.Pending)
                800 -> OnlineResult.Success(QrCheckResult.Expired)
                else -> OnlineResult.Success(QrCheckResult.Error(j.optString("message", "二维码异常")))
            }
        }.getOrElse { OnlineResult.Error(it.message ?: "轮询失败") }
    }

    // ---- 搜索 ----
    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("s", query)
                put("type", 1) // 单曲
                put("offset", page * 30)
                put("limit", 30)
            }
            val data = when (val r = weapi("search/get", payload)) {
                is OnlineResult.Success -> r.data.optJSONObject("result")
                is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
            } ?: return@withContext OnlineResult.Success(OnlineSearchResult())
            val songs = data.optJSONArray("songs") ?: JSONArray()
            val tracks = mutableListOf<OnlineTrack>()
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                tracks += trackFromSong(s)
            }
            OnlineResult.Success(OnlineSearchResult(tracks = tracks))
        }

    // ---- 用户歌单（全部，用户可选） ----
    override suspend fun playlists(page: Int): OnlineResult<PageResult<OnlineCollection>> =
        withContext(Dispatchers.IO) {
            val uid = loadCred()?.uid
            if (uid.isNullOrEmpty()) return@withContext OnlineResult.Error("请先登录网易云")
            val payload = JSONObject().apply {
                put("uid", uid)
                put("offset", page * 30)
                put("limit", 30)
            }
            val data = when (val r = weapi("user/playlist", payload)) {
                is OnlineResult.Success -> r.data.optJSONArray("playlist")
                is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
            } ?: return@withContext OnlineResult.Success(PageResult(emptyList()))
            val items = mutableListOf<OnlineCollection>()
            for (i in 0 until data.length()) {
                val p = data.optJSONObject(i) ?: continue
                items += OnlineCollection(
                    id = p.optLong("id").toString(),
                    title = p.optString("name"),
                    description = p.optString("description"),
                    artworkUrl = p.optString("coverImgUrl").takeIf { it.startsWith("http") },
                    trackCount = p.optInt("trackCount"),
                    sourceId = sourceId,
                )
            }
            OnlineResult.Success(PageResult(items, hasMore = data.length() >= 30, offset = page + 1))
        }

    override suspend fun collectionTracks(
        collectionId: String,
        page: Int,
        keyword: String,
    ): OnlineResult<PageResult<OnlineTrack>> = withContext(Dispatchers.IO) {
        // v6/playlist/detail 一次返回全部 trackIds + 前 N 首 tracks
        val payload = JSONObject().apply {
            put("id", collectionId)
            put("offset", 0)
            put("limit", 1000)
            put("n", 1000)
        }
        val detail = when (val r = weapi("v6/playlist/detail", payload)) {
            is OnlineResult.Success -> r.data.optJSONObject("playlist")
            is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
        } ?: return@withContext OnlineResult.Success(PageResult(emptyList()))
        val tracks = detail.optJSONArray("tracks") ?: JSONArray()
        val result = mutableListOf<OnlineTrack>()
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            result += trackFromSong(t)
        }
        OnlineResult.Success(PageResult(result, hasMore = false))
    }

    override suspend fun favorites(page: Int): OnlineResult<PageResult<OnlineTrack>> = withContext(Dispatchers.IO) {
        val uid = loadCred()?.uid ?: return@withContext OnlineResult.Error("请先登录")
        val resp = when (val r = weapi("song/like/get", JSONObject().put("uid", uid))) {
            is OnlineResult.Success -> r.data.optJSONArray("ids")
            is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
        } ?: return@withContext OnlineResult.Success(PageResult(emptyList()))
        val ids = (0 until resp.length()).map { resp.optLong(it).toString() }.take(100)
        if (ids.isEmpty()) return@withContext OnlineResult.Success(PageResult(emptyList()))
        // 批量详情（分页，每批 100）
        val payload = JSONObject().apply {
            put("ids", JSONArray(ids))
            put("c", "[${ids.joinToString(",")}]")
        }
        val detail = when (val r = weapi("v3/song/detail", payload)) {
            is OnlineResult.Success -> r.data.optJSONArray("songs")
            is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
        } ?: return@withContext OnlineResult.Success(PageResult(emptyList()))
        val tracks = mutableListOf<OnlineTrack>()
        for (i in 0 until detail.length()) {
            detail.optJSONObject(i)?.let { tracks += trackFromSong(it) }
        }
        OnlineResult.Success(PageResult(tracks, hasMore = false))
    }

    // ---- 播放直链（EAPI /api/song/enhance/player/url/v1） ----
    override suspend fun stream(track: OnlineTrack, quality: Int): OnlineResult<OnlineTrack> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            // [V201·取流参数修复] 网易云 eapi 的 ids 必须是**字符串形式的 JSON 数组**
            // （"ids":"[123]"），传真正的数组会被判「参数错误」（真机日志实证：
            // topCode=400 firstCode=-999 msg=参数错误）。旧实现传 JSONArray 导致所有歌都取流失败。
            put("ids", JSONArray().put(track.id).toString())
            // [V208] 真机日志：即便 ids 已是字符串，EAPI 仍返回顶层 code=400「参数错误」。
            // 逐项收敛到 NeteaseCloudMusicApi 的最小可用 payload：去掉 encodeType，
            // level 从 exhigh 降到 standard（免费账号也一定支持），400 时由 StreamFallbackChain
            // 的「带登录 Cookie 的旧接口」继续取完整版，不让一个参数把整首歌判死。
            put("level", "standard")
        }
        val resp = when (val r = eapi(
            "/api/song/enhance/player/url/v1",
            payload,
        )) {
            is OnlineResult.Success -> r.data
            is OnlineResult.Error -> return@withContext OnlineResult.Error(r.reason)
        }
        // [V189·网易云可观测] 旧代码 r.data.optJSONArray("data") 为 null 就报"无播放数据"，
        // 真机日志只剩这五个字，风控 -462/码异常全被吞掉。这里打点真实 code + data 结构，
        // 下次复测日志即可一眼判定是风控、无版权还是返回体变形。
        val topCode = resp.optInt("code", -999)
        val dataArr = resp.optJSONArray("data")
        val firstCode = dataArr?.optJSONObject(0)?.optInt("code", -999) ?: -999
        AppLog.i(TAG, "stream响应 ids=${track.id} topCode=$topCode dataNull=${dataArr == null} " +
            "len=${dataArr?.length() ?: 0} firstCode=$firstCode msg=${resp.optString("msg", resp.optString("message", ""))}")
        val data = dataArr ?: return@withContext OnlineResult.Error(
            "无播放数据（code=$topCode，若需验证请在网易云完成或换网络/登录）"
        )
        val song = data.optJSONObject(0) ?: return@withContext OnlineResult.Error("无该歌曲播放信息")
        val code = song.optInt("code", 200)
        if (code == -460 || code == -462) {
            return@withContext OnlineResult.Error("网易云风控拦截（$code）：请在网易云完成验证或换网络/登录后重试")
        }
        if (code != 200) return@withContext OnlineResult.Error("该歌曲不可播放（code=$code，可能需会员或无版权）")
        val url = song.optString("url")
        if (url.isEmpty()) return@withContext OnlineResult.Error("无播放直链（可能需会员或无版权）")
        OnlineResult.Success(
            track.copy(
                streamUrl = url,
                headers = listOf("Referer: https://music.163.com", "User-Agent: ${OnlineHttpClient.DEFAULT_UA}"),
            ),
        )
    }

    override suspend fun lyrics(track: OnlineTrack): OnlineResult<List<String>> = withContext(Dispatchers.IO) {
        val data = when (val r = weapi("song/lyric", JSONObject().apply {
            put("id", track.id)
            put("os", "pc")
        })) {
            is OnlineResult.Success -> r.data
            is OnlineResult.Error -> return@withContext OnlineResult.Success(emptyList())
        }
        val lrc = data.optString("lrc").takeIf { it.isNotBlank() }
            ?: data.optJSONObject("lrc")?.optString("lyric").orEmpty()
        if (lrc.isEmpty()) return@withContext OnlineResult.Success(emptyList())
        val lines = lrc.lineSequence()
            .map { it.replace(Regex("^\\[\\d{2}:\\d{2}(\\.\\d+)?\\]"), "").trim() }
            .filter { it.isNotEmpty() }
            .toList()
        OnlineResult.Success(lines)
    }

    // ---- 工具 ----
    private fun trackFromSong(s: JSONObject): OnlineTrack {
        val artists = s.optJSONArray("ar") ?: s.optJSONArray("artists") ?: JSONArray()
        val artist = (0 until artists.length()).joinToString("/") { artists.optJSONObject(it)?.optString("name").orEmpty() }
        val album = s.optJSONObject("al") ?: s.optJSONObject("album") ?: JSONObject()
        // [V195·聚合搜索] 粗略位深：hr=高解析(24bit)；sq=CD 无损(16bit)；h/m=有损(16bit)。
        // 只做列表粗标识，不冒充精确参数；都没有就留 0（界面不显示）。
        val hasHr = s.optJSONObject("hr") != null
        val hasSq = s.optJSONObject("sq") != null
        val hasAnyBitrate =
            s.optJSONObject("h") != null || s.optJSONObject("m") != null || s.optJSONObject("l") != null
        return OnlineTrack(
            id = s.optLong("id").toString(),
            title = s.optString("name"),
            artist = artist.ifEmpty { "未知" },
            album = album.optString("name"),
            artworkUrl = album.optString("picUrl").takeIf { it.startsWith("http") },
            durationMs = s.optLong("duration"),
            sourceId = sourceId,
            bitDepthHint = when {
                hasHr -> 24
                hasSq || hasAnyBitrate -> 16
                else -> 0
            },
            hiRes = hasHr,
        )
    }
}
