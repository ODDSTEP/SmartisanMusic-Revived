package com.smartisan.music.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartisan.music.R
import com.smartisan.music.ui.theme.LocalColorTheme

/**
 * [V166·赞助渠道] 「支持开发者」弹层：开发数据可视化 + 微信/支付宝两个收款渠道。
 *
 * 风格纪律：全部复用 App 现成素材与配色——白底圆角卡 surface_card、主题色
 * LocalColorTheme.current.accent、标准字体 dimen，不引入旧报告那种深色炫彩风格。
 * 数据口径：开发跨度/工具调用来自可复现的《研发数据可视化报告》（report_data.json，
 * 已纳入资料中心说明）；源码行数/版本数/轮次为现场 wc 与台账统计，均非估算。
 */
@Composable
fun SponsorOverlay(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalColorTheme.current.accent ?: Color(0xFF1976D2)
    val ink = colorResource(R.color.title_color)
    val summary = colorResource(R.color.setting_item_summary_text_color)
    var qrBig by remember { mutableStateOf<Int?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(16.dp))
                .background(colorResource(R.color.surface_card))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            // 标题
            Text(
                stringResource(R.string.sponsor_title),
                color = ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.sponsor_intro),
                color = summary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(16.dp))

            // ===== 开发数据可视化：一组 2 列指标卡 + 进度条 =====
            Text(
                stringResource(R.string.sponsor_stats_title),
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            val stats = listOf(
                StatItem("36.4", stringResource(R.string.sponsor_stat_days)),
                StatItem("27", stringResource(R.string.sponsor_stat_active_days)),
                StatItem("81,683", stringResource(R.string.sponsor_stat_code_lines)),
                StatItem("33", stringResource(R.string.sponsor_stat_versions)),
                StatItem("28", stringResource(R.string.sponsor_stat_fixes)),
                StatItem("467", stringResource(R.string.sponsor_stat_messages)),
            )
            stats.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { StatCard(it, accent, ink, summary, Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.sponsor_stats_source),
                color = summary,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(18.dp))

            // ===== 赞助渠道 =====
            Text(
                stringResource(R.string.sponsor_channels_title),
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            SponsorChannelCard(
                channelName = stringResource(R.string.sponsor_wechat),
                qrRes = R.drawable.sponsor_wechat_qr,
                openLabel = stringResource(R.string.sponsor_open_wechat),
                accent = accent, ink = ink, summary = summary,
                onQrClick = { qrBig = R.drawable.sponsor_wechat_qr },
                onOpen = { openPaymentApp(context, "weixin://", "com.tencent.mm") },
            )
            Spacer(Modifier.height(12.dp))
            SponsorChannelCard(
                channelName = stringResource(R.string.sponsor_alipay),
                qrRes = R.drawable.sponsor_alipay_qr,
                openLabel = stringResource(R.string.sponsor_open_alipay),
                accent = accent, ink = ink, summary = summary,
                onQrClick = { qrBig = R.drawable.sponsor_alipay_qr },
                onOpen = { openPaymentApp(context, "alipay://", "com.eg.android.AlipayGphone") },
            )
            Spacer(Modifier.height(16.dp))
        }
    }

    // 二维码大图
    qrBig?.let { res ->
        Dialog(onDismissRequest = { qrBig = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                Modifier
                    .fillMaxWidth(0.86f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { qrBig = null },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(res),
                        contentDescription = stringResource(R.string.sponsor_qr_desc),
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.FillWidth,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.sponsor_qr_tip),
                        color = Color(0xFF333333),
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

private data class StatItem(val value: String, val label: String)

@Composable
private fun StatCard(
    item: StatItem,
    accent: Color,
    ink: Color,
    summary: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colorResource(R.color.setting_item_summary_text_color).copy(alpha = 0.06f))
            .padding(vertical = 14.dp, horizontal = 12.dp),
    ) {
        Text(item.value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(item.label, color = summary, fontSize = 12.sp)
    }
}

@Composable
private fun SponsorChannelCard(
    channelName: String,
    qrRes: Int,
    openLabel: String,
    accent: Color,
    ink: Color,
    summary: Color,
    onQrClick: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colorResource(R.color.setting_item_summary_text_color).copy(alpha = 0.06f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(qrRes),
            contentDescription = stringResource(R.string.sponsor_qr_desc),
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { onQrClick() },
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(channelName, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.sponsor_qr_tip),
                color = summary, fontSize = 12.sp, lineHeight = 17.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                openLabel,
                color = accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable { onOpen() },
            )
        }
    }
}

/** 拉起微信/支付宝：先试 deeplink，失败回落到按包名启动；都没有则吞掉异常（用户可自己扫码）。 */
private fun openPaymentApp(context: Context, scheme: String, pkg: String) {
    runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse(scheme)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
