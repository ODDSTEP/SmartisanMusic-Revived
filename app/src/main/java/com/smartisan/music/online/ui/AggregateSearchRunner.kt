package com.smartisan.music.online.ui

import com.smartisan.music.online.OnlineTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * [V218·聚合搜索不再整页卡死] 单个源的搜索结果。
 *
 * `error` 非空表示这个源失败或超时；`tracks` 为空不代表失败（可能真的没有匹配）。
 */
internal data class SourceSearchOutcome(
    val tracks: List<OnlineTrack> = emptyList(),
    val error: String? = null,
)

/**
 * [V218] 并发跑多个源的搜索，**谁先回来谁先上屏**，到 [deadlineMs] 一律收工。
 *
 * 为什么不能用 `async{}.awaitAll()`：
 * 插件源的 `search()` 最终走 Lua VM → `host.http` → `runBlocking` 的 OkHttp 同步请求，
 * 是一段不可取消的阻塞调用。`withTimeoutOrNull` 只能在挂起点生效，拦不住这种调用
 * （DNS 卡住时甚至没有上限），于是 `awaitAll` 会一直等最慢的那个源——
 * 表现就是「正在搜索 N 个源…」永远转圈，其它源已经拿到的结果也上不了屏。
 *
 * 这里改用独立 SupervisorJob + Channel：
 * - 每个源在自己的协程里跑，完成即 `trySend`；
 * - 调用方用 `for ((item, outcome) in channel)` 边收边渲染；
 * - 全部完成或到达 deadline 就 `close()`，调用方立刻结束，不再等阻塞线程；
 * - 到点后 `cancel()` 掉残留 worker（阻塞线程本身要等 OkHttp 自己超时才退出，但已经不挡 UI）。
 */
internal fun <T> CoroutineScope.streamSourceOutcomes(
    items: List<T>,
    deadlineMs: Long,
    block: suspend (T) -> SourceSearchOutcome,
): Channel<Pair<T, SourceSearchOutcome>> {
    val channel = Channel<Pair<T, SourceSearchOutcome>>(Channel.UNLIMITED)
    if (items.isEmpty()) {
        channel.close()
        return channel
    }
    // 刻意不挂在调用方 Job 下：父 Job 会等所有子协程结束，等于又把 awaitAll 的死等搬回来。
    val workerJob = SupervisorJob()
    val workers = CoroutineScope(Dispatchers.IO + workerJob)
    val remaining = AtomicInteger(items.size)
    items.forEach { item ->
        workers.launch {
            val outcome =
                runCatching { block(item) }
                    .getOrElse { SourceSearchOutcome(error = it.message ?: "失败") }
            channel.trySend(item to outcome)
            if (remaining.decrementAndGet() == 0) channel.close()
        }
    }
    launch {
        delay(deadlineMs)
        channel.close()
        workerJob.cancel()
    }
    return channel
}
