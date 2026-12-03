package com.smartisan.music.online.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.online.OnlineCollection
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.OnlineSource
import kotlinx.coroutines.launch

/**
 * [1.4.47·编辑收藏夹信息] 参考 PiliPlus addOrEditFolder：改标题/简介/公开私密。
 * 只有 capability 含 COLLECTION_EDIT 的平台才调用；写操作失败原地提示。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionEditSheet(
    source: OnlineSource,
    collection: OnlineCollection,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(collection.title) }
    var intro by remember { mutableStateOf(collection.description) }
    var privacy by remember { mutableStateOf(1) } // 1=公开 0=私密（PiliPlus 口径）
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                "编辑收藏夹",
                style = TextStyle(
                    color = colorResource(R.color.setting_item_text_colorlist),
                    fontSize = 18.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
            Spacer(Modifier.height(14.dp))
            FieldBox(label = "标题", value = title, onChange = { title = it })
            Spacer(Modifier.height(10.dp))
            FieldBox(label = "简介", value = intro, onChange = { intro = it }, singleLine = false)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "可见范围",
                    style = TextStyle(color = colorResource(R.color.setting_item_text_colorlist), fontSize = 14.sp),
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.FilterChip(
                    selected = privacy == 1,
                    onClick = { privacy = 1 },
                    label = { BasicText("公开", style = TextStyle(fontSize = 12.sp)) },
                )
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.FilterChip(
                    selected = privacy == 0,
                    onClick = { privacy = 0 },
                    label = { BasicText("私密", style = TextStyle(fontSize = 12.sp)) },
                )
            }
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                BasicText(
                    message,
                    style = TextStyle(color = colorResource(R.color.setting_item_summary_text_color), fontSize = 13.sp),
                )
            }
            Spacer(Modifier.height(14.dp))
            androidx.compose.material3.Button(
                onClick = {
                    if (busy) return@Button
                    scope.launch {
                        busy = true
                        message = "保存中…"
                        val r = source.updateCollection(collection.id, title.trim(), intro.trim(), privacy)
                        busy = false
                        when (r) {
                            is OnlineResult.Success -> {
                                onDone("已保存收藏夹信息")
                                onDismiss()
                            }
                            is OnlineResult.Error -> message = "保存失败：${r.reason}"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            ) { BasicText(if (busy) "保存中…" else "保存", style = TextStyle(fontSize = 14.sp)) }
        }
    }
}

@Composable
private fun FieldBox(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    singleLine: Boolean = true,
) {
    Column(Modifier.fillMaxWidth()) {
        BasicText(
            label,
            style = TextStyle(color = colorResource(R.color.setting_item_summary_text_color), fontSize = 12.sp),
        )
        Spacer(Modifier.height(4.dp))
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = colorResource(R.color.list_selection_background),
            modifier = Modifier.fillMaxWidth(),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 3,
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                textStyle = TextStyle(
                    color = colorResource(R.color.setting_item_text_colorlist),
                    fontSize = 14.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                decorationBox = { inner ->
                    Box {
                        inner()
                        if (value.isEmpty()) {
                            BasicText(
                                label,
                                style = TextStyle(
                                    color = colorResource(R.color.setting_item_summary_text_color),
                                    fontSize = 14.sp,
                                ),
                            )
                        }
                    }
                },
            )
        }
    }
}
