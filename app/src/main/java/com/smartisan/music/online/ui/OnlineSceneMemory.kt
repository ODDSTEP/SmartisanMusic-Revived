package com.smartisan.music.online.ui

import com.smartisan.music.online.OnlineCollection

/**
 * [V214·保留现场] 在线页面场景记忆（进程内）。
 *
 * 底部导航切换会把在线平台页移出组合（切走即销毁 Composable 状态），用户希望像
 * 本地「歌曲页/专辑页」那样：从 B站收藏夹切走再切回，仍停留在该收藏夹、且列表滚动位置不变。
 *
 * 这里用一个进程内单例持有每个平台的"上次现场"：
 * - [activeCollectionBySource]：上次停留的收藏夹（切回时直接进这个夹，而不是退回夹列表）。
 * - [scrollIndexByCollection]：每个收藏夹列表的首个可见项（切回时恢复滚动位置）。
 *
 * 只存内存、不写盘：登录态变化/App 重启后自然回到初始态，符合"现场"语义，也避免缓存旧用户数据。
 */
object OnlineSceneMemory {
    data class Scene(
        val collection: OnlineCollection,
        val firstVisibleIndex: Int = 0,
        val firstVisibleOffset: Int = 0,
    )

    private val scenes = mutableMapOf<String, Scene>()

    fun remember(sourceId: String, collection: OnlineCollection) {
        val prev = scenes[sourceId]
        scenes[sourceId] = Scene(
            collection = collection,
            firstVisibleIndex = if (prev?.collection?.id == collection.id) prev.firstVisibleIndex else 0,
            firstVisibleOffset = if (prev?.collection?.id == collection.id) prev.firstVisibleOffset else 0,
        )
    }

    fun scene(sourceId: String): Scene? = scenes[sourceId]

    fun updateScroll(sourceId: String, collectionId: String, index: Int, offset: Int) {
        val cur = scenes[sourceId] ?: return
        if (cur.collection.id != collectionId) return
        scenes[sourceId] = cur.copy(firstVisibleIndex = index, firstVisibleOffset = offset)
    }

    /** 收藏夹列表页主动退出该夹时清掉现场，下次进来回到夹列表。 */
    fun clear(sourceId: String) {
        scenes.remove(sourceId)
    }
}
