package com.smartisan.music.online

import com.smartisan.music.diagnostics.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * [在线音乐] 共享 HTTP 客户端。
 *
 * 所有平台适配器共用一个 OkHttpClient（连接池复用），统一超时、UA。
 * 不持有全局 CookieJar——各平台 Cookie 由 [OnlineCredentialStore] 显式管理，
 * 避免请求串到别的域名（B站 Cookie 绝不能发给网易云）。
 */
object OnlineHttpClient {
    private const val TAG = "OnlineHttp"
    const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            // [V218] 整个调用的总上限：connect/read 只能约束单段，DNS 解析卡住时两者都不生效
            // （插件源的 host.http 是 runBlocking 同步调用，线程一旦卡死连协程取消都进不来）。
            // 30s 覆盖 DNS + 连接 + 传输，超时即抛 IOException，让上层拿到明确失败而不是无限等待。
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    data class Response(val code: Int, val body: String, val headers: Map<String, List<String>>)

    /** GET，headers 为 "Key: Value" 形式（与 OnlineTrack.headers 一致）。 */
    suspend fun get(
        url: String,
        headers: List<String> = emptyList(),
        referer: String? = null,
    ): OnlineResult<Response> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder().url(url).header("User-Agent", DEFAULT_UA)
            referer?.let { builder.header("Referer", it) }
            headers.forEach { h ->
                val idx = h.indexOf(':')
                if (idx > 0) builder.header(h.substring(0, idx).trim(), h.substring(idx + 1).trim())
            }
            val resp = client.newCall(builder.get().build()).execute()
            resp.use {
                val hdrs = it.headers.toMultimap()
                Response(it.code, it.body?.string().orEmpty(), hdrs)
            }
        }.fold(
            onSuccess = { r ->
                if (r.code in 200..299) OnlineResult.Success(r)
                else OnlineResult.Error("HTTP ${r.code}")
            },
            onFailure = { e ->
                // [1.4.46] 带 host 诊断：真机 CLEARTEXT/超时/证书问题能一眼定位是哪个平台域名
                AppLog.w(TAG, "GET 失败 host=${hostOf(url)}: ${e.message}")
                OnlineResult.Error(e.message ?: "网络错误")
            },
        )
    }

    suspend fun post(
        url: String,
        body: okhttp3.RequestBody,
        headers: List<String> = emptyList(),
        referer: String? = null,
    ): OnlineResult<Response> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder().url(url).header("User-Agent", DEFAULT_UA)
            referer?.let { builder.header("Referer", it) }
            headers.forEach { h ->
                val idx = h.indexOf(':')
                if (idx > 0) builder.header(h.substring(0, idx).trim(), h.substring(idx + 1).trim())
            }
            val resp = client.newCall(builder.post(body).build()).execute()
            resp.use {
                Response(it.code, it.body?.string().orEmpty(), it.headers.toMultimap())
            }
        }.fold(
            onSuccess = { r ->
                if (r.code in 200..299) OnlineResult.Success(r)
                else OnlineResult.Error("HTTP ${r.code}")
            },
            onFailure = { e ->
                AppLog.w(TAG, "POST 失败 host=${hostOf(url)}: ${e.message}")
                OnlineResult.Error(e.message ?: "网络错误")
            },
        )
    }

    /**
     * [V203·取流兜底] HEAD 探测：只拿状态码/Content-Type，不读 body。
     *
     * 用途：中转接口/外链常常直接 302 到音频文件，用 GET 会把整首歌（几 MB）读进内存；
     * HEAD 只握手一次就能判断「这条线路到底能不能播」。OkHttp 默认跟随重定向，
     * 所以最终响应的 Content-Type 就是音频本身的类型。
     */
    suspend fun head(
        url: String,
        headers: List<String> = emptyList(),
        referer: String? = null,
    ): OnlineResult<Response> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder().url(url).header("User-Agent", DEFAULT_UA)
            referer?.let { builder.header("Referer", it) }
            headers.forEach { h ->
                val idx = h.indexOf(':')
                if (idx > 0) builder.header(h.substring(0, idx).trim(), h.substring(idx + 1).trim())
            }
            val resp = client.newCall(builder.head().build()).execute()
            resp.use {
                Response(it.code, "", it.headers.toMultimap())
            }
        }.fold(
            onSuccess = { r ->
                if (r.code in 200..299) OnlineResult.Success(r)
                else OnlineResult.Error("HTTP ${r.code}")
            },
            onFailure = { e ->
                AppLog.w(TAG, "HEAD 失败 host=${hostOf(url)}: ${e.message}")
                OnlineResult.Error(e.message ?: "网络错误")
            },
        )
    }

    /** 仅取 host 用于日志，避免把整条带 token/签名的 URL 写进日志。 */
    internal fun hostOf(url: String): String = runCatching {
        java.net.URI(url).host ?: url.substringAfter("//").substringBefore('/')
    }.getOrDefault(url.substringBefore("//"))
}
