package com.smartisan.music.online.comments

import com.smartisan.music.online.OnlineHttpClient
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.netease.NeteaseCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * [V214·评论页] 五平台评论接口（参照 LX Music 各平台 comment.js，按 HTTPS 落地）。
 *
 * 每个平台接口字段不同，这里统一解析成 [CommentPage]。所有方法不抛异常，失败返回 Error。
 * 评论 URL 由调用方从当前曲目的 sourceId + id 传入（各平台 id 口径不同，见 platformKey）。
 */
object CommentRepository {

    suspend fun comments(
        platformKey: String,
        songId: String,
        order: CommentOrder,
        page: Int,
    ): OnlineResult<CommentPage> = withContext(Dispatchers.IO) {
        runCatching {
            when (platformKey) {
                "netease" -> netease(songId, order, page)
                "kugou" -> kugou(songId, order, page)
                "kuwo" -> kuwo(songId, order, page)
                "qqmusic" -> qq(songId, order, page)
                "migu" -> migu(songId, order, page)
                else -> OnlineResult.Success(CommentPage(emptyList(), 0, false))
            }
        }.getOrElse { OnlineResult.Error(it.message ?: "评论解析失败") }
    }

    /** 网易：weapi /weapi/comment/resource/comments/get，rid=R_SO_4_<id>。 */
    private suspend fun netease(id: String, order: CommentOrder, page: Int): OnlineResult<CommentPage> {
        val rid = "R_SO_4_$id"
        val payload = JSONObject().apply {
            put("rid", rid)
            put("offset", page * 20)
            put("total", true)
            put("limit", 20)
            put("csrf_token", "")
            put("orderType", if (order == CommentOrder.HOT) 1 else 3)
        }
        val (params, encSecKey) = NeteaseCrypto.weapi(payload)
        val body = okhttp3.FormBody.Builder()
            .add("params", params)
            .add("encSecKey", encSecKey)
            .build()
        val resp = when (val r = OnlineHttpClient.post(
            "https://music.163.com/weapi/comment/resource/comments/get",
            body,
            headers = listOf("Referer: https://music.163.com/"),
        )) {
            is OnlineResult.Success -> r.data.body
            is OnlineResult.Error -> return OnlineResult.Error(r.reason)
        }
        val root = JSONObject(resp)
        if (root.optInt("code", -1) != 200) {
            return OnlineResult.Error(root.optString("msg", "网易评论暂不可用"))
        }
        val data = root.optJSONObject("data") ?: return OnlineResult.Success(CommentPage(emptyList()))
        val arr = data.optJSONArray("comments") ?: JSONArray()
        val list = mutableListOf<MusicComment>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val user = o.optJSONObject("user")
            val sub = o.optJSONArray("beReplied")
            val replies = mutableListOf<MusicComment>()
            if (sub != null) {
                for (j in 0 until sub.length()) {
                    val r = sub.optJSONObject(j)?.optJSONObject("beRepliedData") ?: continue
                    replies += MusicComment(
                        id = r.optString("commentId"),
                        text = r.optString("content"),
                        userName = r.optJSONObject("user")?.optString("nickname").orEmpty(),
                        likedCount = r.optInt("likedCount"),
                    )
                }
            }
            list += MusicComment(
                id = o.optString("commentId"),
                text = o.optString("content"),
                timeText = timeText(o.optLong("time")),
                userName = user?.optString("nickname").orEmpty(),
                avatarUrl = user?.optString("avatarUrl").orEmpty().ifEmpty { null },
                likedCount = o.optInt("likedCount"),
                location = o.optString("ipLocation").ifEmpty { " " }.trim(),
                replies = replies,
            )
        }
        val total = data.optInt("totalCount", list.size)
        return OnlineResult.Success(CommentPage(list, total, page * 20 + list.size < total))
    }

    /** 酷狗：m.comment.service.kugou.com/r/v1/rank/{topliked|newest}，需 signature（缺省可能为空列表）。 */
    private suspend fun kugou(hash: String, order: CommentOrder, page: Int): OnlineResult<CommentPage> {
        val path = if (order == CommentOrder.HOT) "topliked" else "newest"
        val url =
            "https://m.comment.service.kugou.com/r/v1/rank/$path" +
                "?hash=$hash&p=$page&pagesize=20&appid=1005&signature="
        val resp = when (val r = OnlineHttpClient.get(url, referer = "https://www.kugou.com/")) {
            is OnlineResult.Success -> r.data.body
            is OnlineResult.Error -> return OnlineResult.Error(r.reason)
        }
        val root = JSONObject(resp)
        val body = root.optJSONObject("body") ?: root
        val arr = body.optJSONArray("list") ?: JSONArray()
        val list = mutableListOf<MusicComment>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val like = o.optJSONObject("like")
            list += MusicComment(
                id = o.optString("commentid").ifEmpty { o.optString("id") },
                text = o.optString("content").ifEmpty { o.optString("pcontent") },
                timeText = timeText(o.optLong("addtime")),
                userName = o.optString("user_name"),
                avatarUrl = o.optString("user_pic").ifEmpty { null },
                likedCount = like?.optInt("likenum") ?: o.optInt("like_num"),
            )
        }
        val total = body.optInt("count", list.size)
        return OnlineResult.Success(CommentPage(list, total, page * 20 + list.size < total))
    }

    /** 酷我：ncomment.kuwo.cn/com.s?type=get_comment|get_rec_comment。 */
    private suspend fun kuwo(rid: String, order: CommentOrder, page: Int): OnlineResult<CommentPage> {
        val type = if (order == CommentOrder.HOT) "get_rec_comment" else "get_comment"
        val url = "https://ncomment.kuwo.cn/com.s?type=$type&sid=$rid&start=${page * 20}&count=20"
        val resp = when (val r = OnlineHttpClient.get(
            url,
            headers = listOf("User-Agent: Dalvik/2.1.0 (Linux; U; Android 11)"),
        )) {
            is OnlineResult.Success -> r.data.body
            is OnlineResult.Error -> return OnlineResult.Error(r.reason)
        }
        val root = JSONObject(resp)
        if (root.optString("code") != "200" && root.optString("result") != "ok") {
            return OnlineResult.Error(root.optString("msg", "酷我评论暂不可用"))
        }
        val arr = root.optJSONArray("comments") ?: root.optJSONArray("hot_comments") ?: JSONArray()
        val list = mutableListOf<MusicComment>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val replies = mutableListOf<MusicComment>()
            o.optJSONArray("child_comments")?.let { sub ->
                for (j in 0 until sub.length()) {
                    val r = sub.optJSONObject(j) ?: continue
                    replies += MusicComment(
                        id = r.optString("id"),
                        text = r.optString("msg"),
                        userName = r.optString("u_name"),
                    )
                }
            }
            list += MusicComment(
                id = o.optString("id"),
                text = o.optString("msg"),
                timeText = o.optString("time"),
                userName = o.optString("u_name"),
                avatarUrl = o.optString("u_pic").ifEmpty { null },
                likedCount = o.optInt("like_num"),
                replies = replies,
            )
        }
        val total = root.optInt("comments_counts", list.size)
        return OnlineResult.Success(CommentPage(list, total, page * 20 + list.size < total))
    }

    /** QQ：c.y.qq.com/base/fcgi-bin/fcg_global_comment_h5.fcg（cmd=8，topid=songmid）。 */
    private suspend fun qq(songMid: String, order: CommentOrder, page: Int): OnlineResult<CommentPage> {
        val url =
            "https://c.y.qq.com/base/fcgi-bin/fcg_global_comment_h5.fcg" +
                "?format=json&inCharset=utf-8&outCharset=utf-8&platform=h5&needNewCode=1" +
                "&cmd=8&topid=$songMid&pagenum=$page&pagesize=20&g_tk=5381"
        val resp = when (val r = OnlineHttpClient.get(url, referer = "https://y.qq.com/")) {
            is OnlineResult.Success -> r.data.body
            is OnlineResult.Error -> return OnlineResult.Error(r.reason)
        }
        val root = JSONObject(resp)
        if (root.optInt("code", -1) != 0) return OnlineResult.Error("QQ评论暂不可用")
        val comment = root.optJSONObject("comment") ?: JSONObject()
        val arr = comment.optJSONArray("commentlist") ?: JSONArray()
        val list = mutableListOf<MusicComment>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list += MusicComment(
                id = o.optString("commentid"),
                text = o.optString("content"),
                timeText = o.optString("create_time"),
                userName = o.optString("nick"),
                avatarUrl = o.optString("avatarurl").ifEmpty { null },
                likedCount = o.optInt("praisenum"),
                replies = parseQqReplies(o.optJSONArray("middlecommentcontent")),
            )
        }
        val total = comment.optInt("commenttotal", list.size)
        return OnlineResult.Success(CommentPage(list, total, page * 20 + list.size < total))
    }

    private fun parseQqReplies(arr: JSONArray?): List<MusicComment> {
        if (arr == null) return emptyList()
        val out = mutableListOf<MusicComment>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += MusicComment(
                id = o.optString("commentid"),
                text = o.optString("content"),
                userName = o.optString("nick"),
            )
        }
        return out
    }

    /** 咪咕：app.c.nf.migu.cn/MIGUM3.0/user/comment/stack/v1.0。 */
    private suspend fun migu(copyrightId: String, order: CommentOrder, page: Int): OnlineResult<CommentPage> {
        val queryType = if (order == CommentOrder.HOT) 2 else 1
        val url =
            "https://app.c.nf.migu.cn/MIGUM3.0/user/comment/stack/v1.0" +
                "?queryType=$queryType&resourceId=$copyrightId&resourceType=2&pageNo=$page&pageSize=20"
        val resp = when (val r = OnlineHttpClient.get(
            url,
            headers = listOf("channel: 0146921"),
            referer = "https://music.migu.cn/",
        )) {
            is OnlineResult.Success -> r.data.body
            is OnlineResult.Error -> return OnlineResult.Error(r.reason)
        }
        val root = JSONObject(resp)
        if (root.optString("code") != "000000") return OnlineResult.Error("咪咕评论暂不可用")
        val arr = root.optJSONArray("commentInfo") ?: JSONArray()
        val list = mutableListOf<MusicComment>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val thumb = o.optJSONObject("opNumItem")
            list += MusicComment(
                id = o.optString("commentId"),
                text = o.optString("commentContent").ifEmpty { o.optString("content") },
                timeText = o.optString("commentTime"),
                userName = o.optString("nickName").ifEmpty { o.optString("userName") },
                avatarUrl = o.optString("avatar").ifEmpty { null },
                likedCount = thumb?.optInt("thumbNum") ?: 0,
            )
        }
        val total = root.optInt("commentNums", list.size)
        return OnlineResult.Success(CommentPage(list, total, page * 20 + list.size < total))
    }

    private fun timeText(ms: Long): String {
        if (ms <= 0) return ""
        val s = if (ms > 1_000_000_000_000L) ms / 1000 else ms
        val d = java.util.Date(s * 1000)
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(d)
    }
}
