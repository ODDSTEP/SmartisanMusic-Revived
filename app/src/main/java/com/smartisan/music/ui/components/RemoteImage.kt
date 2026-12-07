package com.smartisan.music.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * [V195] 通用远程图片加载（头像 / 在线封面）。
 *
 * 工程此前没有图片加载库，各页面都是自己开流解码。这里收口成一份：
 *  - 内存 LruCache，列表滚动复用不重复下载；
 *  - 先读 bounds 再按 [maxSizePx] 采样解码，避免整张大图进内存；
 *  - `//` 与 `http://` 统一走 https（Android 默认禁明文，头像/封面基本都是 https 可用）；
 *  - 失败静默返回 null，由调用方显示兜底（首字/占位），不阻塞列表。
 */
private val RemoteImageCache = object : LruCache<String, ImageBitmap>(64) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = 1
}

@Composable
internal fun rememberRemoteImageBitmap(
    url: String?,
    maxSizePx: Int = 512,
): ImageBitmap? {
    val normalized = remember(url) { normalizeRemoteUrl(url) }
    var bitmap by remember(normalized) {
        mutableStateOf(normalized?.let { RemoteImageCache.get(it) })
    }
    LaunchedEffect(normalized, maxSizePx) {
        if (normalized.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        RemoteImageCache.get(normalized)?.let {
            bitmap = it
            return@LaunchedEffect
        }
        val loaded =
            withContext(Dispatchers.IO) {
                runCatching {
                    val conn =
                        (URL(normalized).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 6_000
                            readTimeout = 12_000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", "Mozilla/5.0")
                        }
                    val bytes = conn.inputStream.use { it.readBytes() }
                    if (bytes.isEmpty()) return@runCatching null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (
                        bounds.outWidth > 0 &&
                        bounds.outHeight > 0 &&
                        maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSizePx
                    ) {
                        sample *= 2
                    }
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
                }.getOrNull()
            }
        if (loaded != null) RemoteImageCache.put(normalized, loaded)
        bitmap = loaded
    }
    return bitmap
}

private fun normalizeRemoteUrl(url: String?): String? {
    val trimmed = url?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
        else -> trimmed
    }
}
