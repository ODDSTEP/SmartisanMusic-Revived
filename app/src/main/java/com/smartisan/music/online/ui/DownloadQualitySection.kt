package com.smartisan.music.online.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartisan.music.R
import com.smartisan.music.data.settings.DownloadQualityStore
import com.smartisan.music.ui.components.SmartisanMenuTitleBar
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.library.cardTextureMonet
import com.smartisan.music.ui.settings.RowShape
import com.smartisan.music.ui.settings.SettingsValueRow
import com.smartisan.music.ui.settings.settingsTextStyle
import com.smartisan.music.ui.theme.themedListRowBackground
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * [V173] 设置→在线音乐里的「下载品质」：全局默认 + 每平台覆盖。
 * 默认「最高可用」；点开选全局档，下面列出各已装平台可单独覆盖（跟随全局=不覆盖）。
 *
 * [V178·同卡衔接] 本行是「在线音乐」那张卡的**最后一行**，形状由调用方传入的
 * `rowIndex/rowCount` 决定（与上面账号行共用同一条 Top→Middle→Bottom 链），
 * 旧版写死 `RowShape.Single` → 账号卡下面又开一张四角全圆的小卡。
 *
 * [V178·弹窗不塞卡片] 弹窗内改为**平铺列表行**（themedListRowBackground，无圆角无阴影），
 * 分组标题用设置页标准样式（7dp 上距 / 13.5sp Bold / 左右 18dp / 7dp 下距）。
 * 旧版在灰底弹窗里放 group_list_item_bg_* 白卡片 → “弹窗里塞卡片”，不符合项目样板。
 */
@Composable
internal fun DownloadQualitySection(
    rowIndex: Int = 0,
    rowCount: Int = 1,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var global by remember { mutableStateOf(DownloadQualityStore.HIGHEST) }
    var show by remember { mutableStateOf(false) }
    val platformList by com.smartisan.music.online.SourceRegistry.sources.collectAsState()
    val platforms = platformList

    LaunchedEffect(Unit) {
        global = DownloadQualityStore.globalFlow(context).firstOrNull() ?: DownloadQualityStore.HIGHEST
    }

    SettingsValueRow(
        R.string.download_quality,
        DownloadQualityStore.labels.getOrNull(global) ?: DownloadQualityStore.labels[0],
        true,
        RowShape.at(rowIndex, rowCount),
        onClick = { show = true },
    )

    if (show) {
        SmartisanModal(onDismiss = { show = false }, modifier = Modifier.fillMaxWidth(), bottom = true) {
            SmartisanMenuTitleBar(title = stringResource(R.string.download_quality), onDismiss = { show = false })
            Column(
                Modifier.fillMaxWidth()
                    // 弹窗本体仍是标准灰底直角（menu_dialog_background），与标题栏衔接；
                    // 内部选项改为平铺行，不再叠卡片。
                    .cardTextureMonet(R.drawable.menu_dialog_background)
            ) {
                PopupGroupLabel("全局默认（所有在线平台）")
                DownloadQualityStore.labels.forEachIndexed { i, label ->
                    PopupChoiceRow(
                        label = label,
                        selected = global == i,
                        onSelect = {
                            scope.launch { DownloadQualityStore.setGlobal(context, i); global = i }
                        },
                    )
                }
                if (platforms.isNotEmpty()) {
                    PopupGroupLabel("单独设置某平台（可选）")
                    platforms.forEach { src ->
                        var per by remember(src.sourceId) { mutableStateOf<Int?>(null) }
                        LaunchedEffect(src.sourceId) {
                            per = DownloadQualityStore.platformFlow(context, src.sourceId).firstOrNull()
                        }
                        PopupValueRow(
                            title = src.displayName,
                            value = per?.let { DownloadQualityStore.labels.getOrNull(it) } ?: "跟随全局",
                            onClick = {
                                // 循环切换：跟随全局 → 最高 → 高 → 中 → 省空间 → 跟随全局
                                val next = when (per) { null -> 0; 0 -> 1; 1 -> 2; 2 -> 3; else -> null }
                                scope.launch { DownloadQualityStore.setPlatform(context, src.sourceId, next); per = next }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/**
 * 弹窗内分组小标题：与设置页 [com.smartisan.music.ui.settings.SettingsSection] 标题完全同款——
 * 上方 7dp、左右 18dp、下方 7dp、13.5sp Bold。旧版裸 13sp 半透明小字、上下零间距，像贴在内容上。
 */
@Composable
private fun PopupGroupLabel(text: String) {
    Spacer(Modifier.height(7.dp))
    Box(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 7.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text,
            style = settingsTextStyle(summary = true).copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

/**
 * 弹窗内单选行：完全复用列表页标准行（勾选框 + 17sp 正文 + 60dp 最小行高 + 平铺白底）。
 * 旧版用 ChoiceRowShell + 卡片背景 + 14sp 文字 + 额外 12dp 左缩进，位置/字号/颜色全都与标准不同。
 */
@Composable
private fun PopupChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectSmartisanPressedAsState()
    Box(
        Modifier.fillMaxWidth()
            .heightIn(min = dimensionResource(R.dimen.listview_item_height))
            .themedListRowBackground(pressed = pressed)
            .clickable(
                interactionSource = interactions,
                indication = null,
                onClick = smartisanClick(onSelect),
            )
            .padding(horizontal = dimensionResource(R.dimen.listview_items_margin_left)),
        contentAlignment = Alignment.CenterStart,
    ) {
        Image(
            painter = rememberSmartisanDrawablePainter(R.drawable.check_box_selector, checked = selected),
            contentDescription = if (selected) "已选中" else "未选中",
            modifier = Modifier.size(24.dp),
        )
        BasicText(
            label,
            style = TextStyle(
                color = colorResource(R.color.setting_item_text_colorlist),
                fontSize = smartisanTextSize(R.dimen.primary_text_size),
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            modifier = Modifier.padding(start = 34.dp),
            maxLines = 1,
        )
    }
}

/** 弹窗内“标题 + 右侧值 + 箭头”行：与设置页 SettingsValueRow 同款字号/颜色/箭头，只是平铺不套卡片。 */
@Composable
private fun PopupValueRow(title: String, value: String, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectSmartisanPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = dimensionResource(R.dimen.listview_item_height))
            .themedListRowBackground(pressed = pressed)
            .clickable(
                interactionSource = interactions,
                indication = null,
                onClick = smartisanClick(onClick),
            )
            .padding(
                start = dimensionResource(R.dimen.listview_items_margin_left),
                end = dimensionResource(R.dimen.settings_row_accessory_margin_end),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            title,
            Modifier.weight(1f),
            style = TextStyle(
                color = colorResource(R.color.setting_item_text_colorlist),
                fontSize = smartisanTextSize(R.dimen.primary_text_size),
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        BasicText(
            value,
            Modifier.padding(end = 2.dp),
            style = settingsTextStyle(summary = true)
                .copy(
                    color = smartisanStateColor(
                        R.color.blue_btn_text_color_selector,
                        pressed = pressed,
                        focused = focused,
                    )
                ),
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        Image(
            rememberSmartisanDrawablePainter(
                R.drawable.selector_list_content_item_arrow,
                pressed = pressed,
                focused = focused,
            ),
            null,
            contentScale = ContentScale.Inside,
        )
    }
}
