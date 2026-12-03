package com.smartisan.music.online

import android.content.Context
import com.smartisan.music.diagnostics.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * [在线音乐] 在线曲目流式缓存代理。
 *
 * 设计取舍（为什么不改 ExoPlayer 的 DataSource 链）：
 * 本工程的 upstream 链挂着转码拦截 + USB 独占 + 三引擎门面，动它风险极高（历史 1004/静音/
 * 转码坑都在这一带）。因此在线曲目走「OkHttp 带正确 Referer/UA 流式下载到本地缓存 →
 * 本地文件 URI 交现有播放队列」——完全不碰播放深水区，B站/网易云的防盗链头都能正确带上。
 *
 * - 缓存按 track.id 命名，命中直接返回（同一首二次播放零等待）；
 * - 只缓存音频流，下载失败清理残file；
 * - 缓存落在 cache/online/，系统低存储时可回收，且不计入"转码缓存"统计（互不干扰）。
 */
object OnlineStreamCache {
    private const val TAG = "OnlineStreamCache"
    private const val MAX_CACHE_BYTES = 300L * 1024 * 1024 // 300MB 上限，超出淘汰最旧

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun cacheDir(context: Context): File =
        File(context.cacheDir, "online").apply { if (!exists()) mkdirs() }

    private fun fileFor(context: Context, track: OnlineTrack): File {
        val safe = track.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
        return File(cacheDir(context), "$safe.stream")
    }

    /**
     * 确保曲目已缓存，返回本地文件。调用方拿 file.toUri() 交给播放队列。
     */
    suspend fun ensure(
        context: Context,
        track: OnlineTrack,
        streamUrl: String,
        onProgress: ((Int) -> Unit)? = null,
    ): OnlineResult<File> = withContext(Dispatchers.IO) {
        val dest = fileFor(context, track)
        if (dest.exists() && dest.length() > 0) {
            return@withContext OnlineResult.Success(dest)
        }
        runCatching {
            val builder = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", OnlineHttpClient.DEFAULT_UA)
            track.headers.forEach { h ->
                val idx = h.indexOf(':')
                if (idx > 0) builder.header(h.substring(0, idx).trim(), h.substring(idx + 1).trim())
            }
            val resp = client.newCall(builder.get().build()).execute()
            resp.use {
                if (!it.isSuccessful) return@withContext OnlineResult.Error("流请求 HTTP ${it.code}")
                val total = it.body?.contentLength() ?: -1L
                val stream = it.body?.byteStream()
                    ?: return@withContext OnlineResult.Error("空流")
                var downloaded = 0L
                var lastPct = -1
                val tmp = File(dest.parentFile, dest.name + ".part")
                stream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            downloaded += n
                            if (total > 0 && onProgress != null) {
                                val pct = (downloaded * 100 / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                            }
                        }
                    }
                }
                if (tmp.length() == 0L) {
                    tmp.delete()
                    return@withContext OnlineResult.Error("流为空")
                }
                if (tmp.renameTo(dest)) OnlineResult.Success(dest)
                else {
                    tmp.delete()
                    OnlineResult.Error("缓存写入失败")
                }
            }
        }.getOrElse { e ->
            AppLog.w(TAG, "缓存失败: ${e.message}")
            dest.delete()
            OnlineResult.Error(e.message ?: "网络错误")
        }
    }

    /** 清理超限缓存（按 mtime 淘汰最旧），在播放空闲时调用。 */
    fun trim(context: Context) {
        val files = cacheDir(context).listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_CACHE_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (total <= MAX_CACHE_BYTES) return@forEach
            total -= f.length()
            f.delete()
        }
    }

    fun clear(context: Context) {
        cacheDir(context).listFiles()?.forEach { it.delete() }
    }
}
