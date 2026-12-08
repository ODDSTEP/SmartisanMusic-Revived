package com.smartisan.music.online.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.online.builtin.TransitLineStore
import com.smartisan.music.ui.components.SmartisanMenuTitleBar
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.settings.RowShape
import com.smartisan.music.ui.settings.SettingsValueRow
import com.smartisan.music.ui.settings.settingsTextStyle
import com.smartisan.music.ui.library.cardTextureMonet

/**
 * [V203·取流中转] 设置→在线音乐里的可插拔兜底线路。
 *
 * 对应 lx-玉宁熙-Pro 这类脚本「换个音源地址就能换一套解析接口」的能力：
 * 用户一行填一个 URL 模板，App 在主源取流失败时按顺序尝试。
 * 不内置第三方地址（公益站寿命不可控），只提供入口与占位符说明。
 */
@Composable
internal fun TransitStreamSection(
    rowIndex: Int = 0,
    rowCount: Int = 1,
) {
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val count = remember(show) { TransitLineStore.lines(context).size }

    SettingsValueRow(
        R.string.transit_stream,
        if (count == 0) "未启用" else "$count 条线路",
        true,
        RowShape.at(rowIndex, rowCount),
        onClick = {
            draft = TransitLineStore.raw(context)
            show = true
        },
    )

    if (show) {
        SmartisanModal(onDismiss = { show = false }, modifier = Modifier.fillMaxWidth(), bottom = true) {
            SmartisanMenuTitleBar(
                title = stringResource(R.string.transit_stream),
                onDismiss = { show = false },
            )
            Column(
                Modifier.fillMaxWidth().cardTextureMonet(R.drawable.menu_dialog_background)
            ) {
                BasicText(
                    stringResource(R.string.transit_stream_desc),
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 10.dp),
                    style = settingsTextStyle(summary = true),
                )
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .heightIn(min = 132.dp)
                            .background(Color(0x14000000))
                            .padding(10.dp),
                    textStyle = settingsTextStyle().copy(fontSize = 13.sp),
                    cursorBrush = SolidColor(colorResource(R.color.blue_btn_text_color_selector)),
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        stringResource(R.string.transit_stream_hint),
                        Modifier.weight(1f),
                        style = settingsTextStyle(summary = true).copy(fontSize = 11.sp),
                    )
                    DialogAction("取消", bold = false) { show = false }
                    DialogAction("保存", bold = true) {
                        TransitLineStore.save(context, draft)
                        show = false
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DialogAction(label: String, bold: Boolean, onClick: () -> Unit) {
    BasicText(
        label,
        Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        style =
            settingsTextStyle().copy(
                fontSize = 15.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            ),
    )
}
