package com.smartisan.music.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.smartisan.music.R

enum class MusicDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val bottomIconRes: Int,
    @param:DrawableRes val overflowIconRes: Int,
    val movable: Boolean = true,
) {
    Playlist(
        route = "playlist",
        labelRes = R.string.tab_play_list,
        bottomIconRes = R.drawable.tabbar_playlist_selector,
        overflowIconRes = R.drawable.morepage_playlist_selector,
    ),
    Artist(
        route = "artist",
        labelRes = R.string.tab_artist,
        bottomIconRes = R.drawable.tabbar_artist_selector,
        overflowIconRes = R.drawable.morepage_artist_selector,
    ),
    Album(
        route = "album",
        labelRes = R.string.tab_album,
        bottomIconRes = R.drawable.tabbar_album_selector,
        overflowIconRes = R.drawable.morepage_album_selector,
    ),
    Songs(
        route = "songs",
        labelRes = R.string.tab_song,
        bottomIconRes = R.drawable.tabbar_song_selector,
        overflowIconRes = R.drawable.morepage_song_selector,
    ),
    Genre(
        route = "genre",
        labelRes = R.string.tab_style,
        bottomIconRes = R.drawable.tabbar_style_selector,
        overflowIconRes = R.drawable.morepage_style_selector,
    ),
    LovedSongs(
        route = "loved_songs",
        labelRes = R.string.collect_music,
        bottomIconRes = R.drawable.tabbar_like_selector,
        overflowIconRes = R.drawable.morepage_like_selector,
    ),
    Folder(
        route = "folder",
        labelRes = R.string.tab_directory,
        bottomIconRes = R.drawable.tabbar_folder_selector,
        overflowIconRes = R.drawable.morepage_folder_selector,
    ),
    /**
     * [V195·聚合搜索] 一级页面：聚合 App 内各在线源（不含哔哩哔哩）的搜索结果。
     * 默认在「更多 → 页面」列表；用户可在导航编辑里钉到底栏，钉住后自动从「页面」列表消失
     * （与风格/我喜欢的歌曲同一套 NavigationLayout 前缀机制）。
     */
    // [V197] 底栏图标改用与 tabbar_* 同规格的原生素材（80x80 canvas / 72x72 图形 / 线宽 8px）：
    // 未选中 RGB(217,217,217)、选中 RGB(244,69,93)，与「歌曲」「专辑」等底栏项完全一致；
    // 颜色随主题由 RED_ONLY 染色机制统一处理。旧的 search_btn_selector 是顶栏素材（54x53 纯黑），
    // 塞进底栏会小一圈且不随主题变色。
    AggregateSearch(
        route = "aggregate_search",
        labelRes = R.string.tab_aggregate_search,
        bottomIconRes = R.drawable.tabbar_aggregate_selector,
        overflowIconRes = R.drawable.tabbar_aggregate_selector,
    ),
    More(
        route = "more",
        labelRes = R.string.tab_more,
        bottomIconRes = R.drawable.tabbar_more_selector,
        overflowIconRes = R.drawable.tabbar_more_selector,
        movable = false,
    );

    companion object {
        val movableEntries: List<MusicDestination> = entries.filter(MusicDestination::movable)

        fun fromRoute(route: String): MusicDestination? = entries.firstOrNull { it.route == route }
    }
}
