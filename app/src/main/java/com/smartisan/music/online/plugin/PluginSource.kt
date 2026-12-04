package com.smartisan.music.online.plugin

import android.content.Context
import com.smartisan.music.online.*
import com.smartisan.music.online.OnlineSource.Capability

/**
 * [在线音乐·插件] 把 Lua 插件包装成 [OnlineSource]。
 *
 * 插件通过 call(operation, args) 返回 Lua table（转成 Map），本类把 Map 映射成统一模型。
 * 这样原生适配器（B站/网易云）与 Lua 插件在 UI/播放层完全等价，可无缝替换。
 */
class PluginSource(
    private val context: Context,
    private val runtime: PluginRuntime,
) : OnlineSource {
    private val manifest = runtime.manifest
    override val sourceId = manifest.id
    override val displayName = manifest.name
    override val capabilities: Set<Capability> = capabilitiesFrom(manifest)

    companion object {
        /**
         * [1.4.46·插件能力映射根治] Lazer 官方 manifest 的 capabilities 是小写
         * （search/playlists/favorites/lyrics/homeFeed/charts…），旧实现用
         * `replaceFirstChar{uppercase}` 得到 "Search"，而 Kotlin 枚举是全大写
         * `SEARCH`，valueOf 大小写敏感抛异常被吞 → 所有插件能力全丢、只剩强制
         * SEARCH（真机截图"所有插件只有搜索"真凶）。这里改 uppercase() 并补：
         * ① auth=["qr","cookie"] → LOGIN_QR/LOGIN_COOKIE（官方 manifest 登录能力
         *    放在 auth 字段，不在 capabilities）；
         * ② Lazer 别名 homeFeed/charts/recommendations/browseAlbums 等映射到现有枚举。
         * 纯函数便于契约测试锁死。
         */
        internal fun capabilitiesFrom(manifest: PluginManifest): Set<Capability> = buildSet {
            manifest.capabilities.forEach { name -> mapCapability(name)?.let(::add) }
            // 官方 manifest 的登录能力声明在 auth 数组里
            manifest.auth.forEach { name ->
                when (name.trim().lowercase()) {
                    "qr", "qrcode", "login_qr" -> add(Capability.LOGIN_QR)
                    "cookie", "login_cookie" -> add(Capability.LOGIN_COOKIE)
                }
            }
            add(Capability.SEARCH)
        }

        private fun mapCapability(raw: String): Capability? {
            val key = raw.trim().uppercase()
            // 先按枚举名精确匹配（SEARCH/PLAYLISTS/FAVORITES/LYRICS/...)
            runCatching { Capability.valueOf(key) }.getOrNull()?.let { return it }
            // 再认 Lazer 官方 manifest 的别名
            return when (key) {
                "HOMEFEED", "RECOMMENDATIONS", "CHARTS", "RADIO" -> Capability.RECOMMEND
                "ALBUM", "ALBUMS", "BROWSEALBUMS", "ALBUMSONGS" -> Capability.ARTISTS
                "PLAYLISTSONGS" -> Capability.PLAYLISTS
                "SETFAVORITE", "ADDTOPLAYLIST", "CREATEPLAYLIST" -> Capability.COLLECTION_MANAGE
                else -> null
            }
        }

        suspend fun create(context: Context, manifest: PluginManifest): OnlineSource? {
            val runtime = PluginRuntime(context, manifest, PluginManager.pluginDir(context, manifest.id))
            if (runtime.load() !is OnlineResult.Success) return null
            return PluginSource(context, runtime)
        }
    }

    private suspend fun call(op: String, args: Map<String, Any?> = emptyMap()): OnlineResult<Map<String, Any?>> =
        runtime.call(op, args)

    /** 统一处理：transport 错误 + 插件返回表里的 error 字段。 */
    private fun OnlineResult<Map<String, Any?>>.clean(): OnlineResult<Map<String, Any?>> = when (this) {
        is OnlineResult.Error -> this
        is OnlineResult.Success -> {
            @Suppress("UNCHECKED_CAST")
            val err = data["error"] as? Map<String, Any?>
            if (err == null) this
            else OnlineResult.Error(err["reason"]?.toString() ?: "插件错误")
        }
    }

    override suspend fun loginState(): OnlineResult<LoginState> {
        val r = call("session").clean()
        if (r is OnlineResult.Error) return OnlineResult.Success(LoginState(false))
        val map = (r as OnlineResult.Success).data
        val user = map["user"] as? Map<*, *>
        val logged = map["loggedIn"] as? Boolean ?: (user != null)
        return OnlineResult.Success(
            LoginState(
                loggedIn = logged,
                nickname = user?.get("nickname")?.toString().orEmpty(),
                avatarUrl = user?.get("avatar")?.toString(),
            ),
        )
    }

    override suspend fun logout() { call("logout") }

    override suspend fun loginCookie(cookie: String): OnlineResult<LoginState> {
        val r = call("loginCookie", mapOf("cookie" to cookie)).clean()
        return if (r is OnlineResult.Error) OnlineResult.Error(r.reason) else loginState()
    }

    override suspend fun qrKey(): OnlineResult<QrSession> {
        val keyMap = call("qrKey").clean()
        if (keyMap is OnlineResult.Error) return OnlineResult.Error(keyMap.reason)
        val data = (keyMap as OnlineResult.Success).data
        // [1.4.47·扫码容错] 兼容 {key=...} / 直接 return key（运行时包装成 value）两种形态
        val key = (data["key"] ?: data["value"] ?: data["qrcode_key"]).toString()
            .takeIf { it.isNotEmpty() && it != "null" }.orEmpty()
        if (key.isEmpty()) return OnlineResult.Error("插件未实现扫码登录，请用 Cookie 登录")
        val urlMap = call("qrUrl", mapOf("key" to key)).clean()
        val url = if (urlMap is OnlineResult.Success) urlMap.data["url"]?.toString().orEmpty() else ""
        return OnlineResult.Success(QrSession(key, url, url))
    }

    override suspend fun qrCheck(key: String): OnlineResult<QrCheckResult> {
        val r = call("qrCheck", mapOf("key" to key)).clean()
        if (r is OnlineResult.Error) return OnlineResult.Success(QrCheckResult.Error(r.reason))
        val map = (r as OnlineResult.Success).data
        return OnlineResult.Success(
            when (map["status"]?.toString()) {
                "success" -> QrCheckResult.Success(LoginState(true))
                "expired" -> QrCheckResult.Expired
                else -> QrCheckResult.Pending
            },
        )
    }

    override suspend fun search(query: String, page: Int): OnlineResult<OnlineSearchResult> {
        val r = call("search", mapOf("query" to query, "limit" to 30, "offset" to page * 30)).clean()
        if (r is OnlineResult.Error) return OnlineResult.Error(r.reason)
        val songs = ((r as OnlineResult.Success).data["songs"] as? List<*>) ?: emptyList<Any?>()
        val tracks = songs.mapNotNull { it as? Map<*, *> }.map { m -> trackFrom(m) }
        return OnlineResult.Success(OnlineSearchResult(tracks = tracks))
    }

    override suspend fun playlists(page: Int): OnlineResult<PageResult<OnlineCollection>> {
        val r = call("playlists", mapOf("limit" to 100, "offset" to page * 100)).clean()
        if (r is OnlineResult.Error) return OnlineResult.Error(r.reason)
        val list = ((r as OnlineResult.Success).data["playlists"] as? List<*>) ?: emptyList<Any?>()
        return OnlineResult.Success(
            PageResult(list.mapNotNull { it as? Map<*, *> }.map { m -> collectionFrom(m) }, false),
        )
    }

    override suspend fun collectionTracks(
        collectionId: String,
        page: Int,
        keyword: String,
    ): OnlineResult<PageResult<OnlineTrack>> {
        val r = call("playlistSongs", mapOf("id" to collectionId, "limit" to 100, "offset" to page * 100)).clean()
        if (r is OnlineResult.Error) return OnlineResult.Error(r.reason)
        val list = ((r as OnlineResult.Success).data["songs"] as? List<*>) ?: emptyList<Any?>()
        return OnlineResult.Success(
            PageResult(list.mapNotNull { it as? Map<*, *> }.map { m -> trackFrom(m) }, false),
        )
    }

    override suspend fun favorites(page: Int): OnlineResult<PageResult<OnlineTrack>> =
        collectionTracks("favorites", page)

    override suspend fun stream(track: OnlineTrack): OnlineResult<OnlineTrack> {
        val r = call("stream", mapOf("id" to track.id, "quality" to "high")).clean()
        if (r is OnlineResult.Error) return OnlineResult.Error(r.reason)
        val map = (r as OnlineResult.Success).data
        val url = map["url"]?.toString().orEmpty()
        if (url.isEmpty()) return OnlineResult.Error("插件未返回流地址")
        val headers = (map["headers"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        return OnlineResult.Success(track.copy(streamUrl = url, headers = headers))
    }

    override suspend fun lyrics(track: OnlineTrack): OnlineResult<List<String>> {
        val r = call("lyrics", mapOf("id" to track.id)).clean()
        if (r is OnlineResult.Error) return OnlineResult.Success(emptyList())
        val lines = ((r as OnlineResult.Success).data["lines"] as? List<*>)?.mapNotNull { it?.toString() }
            ?: emptyList()
        return OnlineResult.Success(lines)
    }

    private fun trackFrom(m: Map<*, *>): OnlineTrack = OnlineTrack(
        id = m["id"]?.toString().orEmpty(),
        title = m["title"]?.toString() ?: m["name"]?.toString().orEmpty(),
        artist = m["artist"]?.toString() ?: m["subtitle"]?.toString().orEmpty(),
        album = m["album"]?.toString().orEmpty(),
        artworkUrl = m["artwork"]?.toString()?.takeIf { it.startsWith("http") },
        durationMs = (m["duration"] as? Number)?.toLong() ?: 0L,
        sourceId = sourceId,
    )

    private fun collectionFrom(m: Map<*, *>): OnlineCollection = OnlineCollection(
        id = m["id"]?.toString().orEmpty(),
        title = m["title"]?.toString() ?: m["name"]?.toString().orEmpty(),
        description = m["description"]?.toString().orEmpty(),
        artworkUrl = m["artwork"]?.toString()?.takeIf { it.startsWith("http") },
        trackCount = (m["count"] as? Number)?.toInt() ?: 0,
        sourceId = sourceId,
    )
}
