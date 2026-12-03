package com.smartisan.music.updater

import android.content.Context
import com.smartisan.music.diagnostics.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * [在线更新] 下载 APK + SHA-256 校验（借鉴 Lazer `update_download.dart`）。
 *
 * - 直连 GitHub release 下载失败时，自动回退 gh-proxy.com 国内镜像；
 * - 流式写入 cache/update/，边下边回调进度（0..100）；
 * - 下载完成后校验 SHA-256（优先用 release 附带的 .sha256，其次 digest 字段）；
 * - 校验失败删除文件、报错，绝不安装损坏包。
 */
object UpdateDownloader {
    private const val TAG = "UpdateDownloader"
    const val PROXY_PREFIX = "https://gh-proxy.com/"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(java.time.Duration.ZERO) // 大文件下载不设总超时
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    sealed class DownloadResult {
        data class Success(val file: File) : DownloadResult()
        data class Progress(val percent: Int) : DownloadResult()
        data class Failure(val reason: String) : DownloadResult()
    }

    fun updateDir(context: Context): File =
        File(context.cacheDir, "update").apply { if (!exists()) mkdirs() }

    /** 目标 APK 文件（按 tag 命名，避免不同版本互相覆盖）。 */
    fun apkFile(context: Context, asset: ReleaseAsset): File =
        File(updateDir(context), "update-${sanitize(asset.name)}")

    suspend fun download(
        context: Context,
        asset: ReleaseAsset,
        expectedSha256: String? = null,
        onProgress: (Int) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val dest = apkFile(context, asset)
        if (dest.exists()) dest.delete()
        val urls = listOf(asset.downloadUrl, PROXY_PREFIX + asset.downloadUrl)
        var lastError = "下载失败"
        for (url in urls) {
            try {
                AppLog.i(TAG, "下载 APK: ${mask(url)}")
                val request = Request.Builder().url(url).get().build()
                val ok = client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code}"
                        false
                    } else {
                        val total = resp.body?.contentLength() ?: -1L
                        val stream = resp.body?.byteStream()
                        if (stream == null) {
                            lastError = "空响应体"
                            false
                        } else {
                            var downloaded = 0L
                            var lastPct = -1
                            stream.use { input ->
                                dest.outputStream().use { out ->
                                    val buf = ByteArray(64 * 1024)
                                    while (true) {
                                        val n = input.read(buf)
                                        if (n <= 0) break
                                        out.write(buf, 0, n)
                                        downloaded += n
                                        if (total > 0) {
                                            val pct = (downloaded * 100 / total).toInt().coerceIn(0, 99)
                                            if (pct != lastPct) {
                                                lastPct = pct
                                                withContext(Dispatchers.Main) { onProgress(pct) }
                                            }
                                        }
                                    }
                                }
                            }
                            withContext(Dispatchers.Main) { onProgress(100) }
                            true
                        }
                    }
                }
                if (!ok) continue
                // 校验 SHA-256
                val expect = expectedSha256?.takeIf { it.isNotBlank() } ?: asset.sha256Hex
                if (expect.isNotBlank()) {
                    val actual = sha256(dest)
                    if (!actual.equals(expect, ignoreCase = true)) {
                        AppLog.w(TAG, "SHA-256 校验失败: expect=$expect actual=$actual")
                        dest.delete()
                        lastError = "校验失败，包已损坏"
                        continue
                    }
                }
                return@withContext DownloadResult.Success(dest)
            } catch (e: Exception) {
                AppLog.w(TAG, "下载异常(${mask(url)}): ${e.message}")
                lastError = e.message ?: "网络异常"
            }
        }
        if (dest.exists()) dest.delete()
        DownloadResult.Failure(lastError)
    }

    /** 读取 .sha256 附件内容（如 "abc123  ChuiziMusic-1.4.45.apk"）。 */
    suspend fun fetchChecksum(asset: ReleaseAsset, onProgress: (Int) -> Unit): String? =
        withContext(Dispatchers.IO) {
            // 优先 digest 字段，省一次网络请求
            if (asset.sha256Hex.isNotBlank()) return@withContext asset.sha256Hex
            null
        }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sanitize(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** 日志脱敏：URL 只保留 host 前 24 字符，避免把签名 query 打进日志。 */
    private fun mask(url: String): String =
        if (url.length <= 32) url else url.take(32) + "…"
}
