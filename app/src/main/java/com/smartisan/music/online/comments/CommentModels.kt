package com.smartisan.music.online.comments

/**
 * [V214·评论页] 跨平台评论数据模型。
 *
 * 参照 LX Music 各平台 comment 模块的归一化结构，
 * 把五平台的评论字段统一成这一套，UI 只依赖它。
 */
data class MusicComment(
    val id: String,
    val text: String,
    val timeText: String = "",
    val userName: String = "",
    val avatarUrl: String? = null,
    val likedCount: Int = 0,
    val location: String = "",
    val replies: List<MusicComment> = emptyList(),
)

data class CommentPage(
    val comments: List<MusicComment>,
    val total: Int = 0,
    val hasMore: Boolean = false,
)

/** 评论排序：热门 / 最新。各平台字段不同，这里统一成两个入口。 */
enum class CommentOrder { HOT, NEW }
