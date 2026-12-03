package com.smartisan.music.online.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.online.*
import com.smartisan.music.online.OnlineSource.Capability
import com.smartisan.music.ui.components.SmartisanSwitch
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanShadowBackground
import com.smartisan.music.ui.components.smartisanTextSize
import kotlinx.coroutines.launch

/** [1.4.47] 卡片行形状：与设置页 RowShape 用同一套白底+阴影资源，视觉完全一致。 */
private enum class AccountRowShape(val bg: Int, val shadow: Int) {
    Single(R.drawable.group_list_item_bg_single, R.drawable.list_content_item_single_shadow),
    Top(R.drawable.group_list_item_bg_top, R.drawable.list_content_item_top_shadow),
    Mid(R.drawable.group_list_item_bg_mid, R.drawable.list_content_item_middle_shadow),
    Bottom(R.drawable.group_list_item_bg_bottom, R.drawable.list_content_item_bottom_shadow);

    companion object {
        fun at(index: Int, count: Int) = when {
            count == 1 -> Single
            index == 0 -> Top
            index == count - 1 -> Bottom
            else -> Mid
        }
    }
}

/**
 * [1.4.47·账号集中管理] 设置页「在线音乐账号」卡：各平台登录/退出统一在此，
 * 平台页保持简洁（不再显示登录行）。登录能力按平台 capability 决定扫码/Cookie。
 */
@Composable
internal fun OnlineAccountsSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sources by SourceRegistry.sources.collectAsState(initial = emptyList())
    var loginStates by remember { mutableStateOf<Map<String, LoginState>>(emptyMap()) }
    var loginSourceId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(sources.map { it.sourceId }) {
        val states = mutableMapOf<String, LoginState>()
        sources.forEach { source ->
            states[source.sourceId] = when (val r = source.loginState()) {
                is OnlineResult.Success -> r.data
                is OnlineResult.Error -> LoginState(false)
            }
        }
        loginStates = states
    }

    if (sources.isEmpty()) {
        OnlineHintText("暂无在线音乐平台，请先在「在线音乐」中安装插件。")
        return
    }

    sources.forEachIndexed { index, source ->
        val state = loginStates[source.sourceId]
        OnlineAccountRow(
            iconRes = platformIconFor(source.sourceId),
            name = source.displayName,
            loggedIn = state?.loggedIn == true,
            nickname = state?.nickname.orEmpty(),
            canLogin = Capability.LOGIN_QR in source.capabilities ||
                Capability.LOGIN_COOKIE in source.capabilities,
            shape = AccountRowShape.at(index, sources.size),
            onLogin = { loginSourceId = source.sourceId },
            onLogout = {
                scope.launch {
                    source.logout()
                    loginStates = loginStates + (source.sourceId to LoginState(false))
                }
            },
        )
    }

    loginSourceId?.let { id ->
        val source = sources.firstOrNull { it.sourceId == id }
        if (source != null) {
            LoginSheet(
                source = source,
                onDismiss = { loginSourceId = null },
                onLoggedIn = { state ->
                    loginStates = loginStates + (source.sourceId to state)
                    loginSourceId = null
                },
            )
        }
    }
}

@Composable
private fun OnlineAccountRow(
    iconRes: Int,
    name: String,
    loggedIn: Boolean,
    nickname: String,
    canLogin: Boolean,
    shape: AccountRowShape,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectSmartisanPressedAsState()
    // [1.4.47·卡片式UI] 用设置页同款白底+阴影资源，替换原来的裸行。
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = dimensionResource(R.dimen.list_item_left_right_margin))
            .heightIn(min = dimensionResource(R.dimen.list_item_min_height))
            .smartisanShadowBackground(
                shape.bg,
                shape.shadow,
                enabled = true,
                pressed = pressed,
            )
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = canLogin || loggedIn,
                onClick = smartisanClick(if (loggedIn) onLogout else onLogin),
            )
            .padding(vertical = dimensionResource(R.dimen.mid_container_top_bottom_padding)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(dimensionResource(R.dimen.left_icon_area_width)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                painter = rememberSmartisanDrawablePainter(iconRes, pressed = pressed),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            BasicText(
                name,
                style = TextStyle(
                    color = colorResource(R.color.setting_item_text_colorlist),
                    fontSize = smartisanTextSize(R.dimen.primary_text_size),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (loggedIn && nickname.isNotEmpty()) {
                BasicText(
                    "已登录：$nickname",
                    style = TextStyle(
                        color = colorResource(R.color.setting_item_summary_text_color),
                        fontSize = 12.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        BasicText(
            if (loggedIn) "退出" else if (canLogin) "登录" else "不支持",
            style = TextStyle(
                color = colorResource(R.color.blue_btn_text_color_selector),
                fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
        )
    }
}

/**
 * [1.4.47·插件管理] 设置页「在线音乐」卡内的插件管理区：列出已装插件，
 * 每个可独立启用/停用（默认开可关）+ 卸载。开关写回 PluginManager，
 * 并同步即时生效：停用→从注册表移除；启用→重新加载注册。
 * 安装入口在「在线音乐」页的市场，这里只管已装的。
 */
@Composable
internal fun OnlinePluginManageSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appCtx = context.applicationContext
    var refresh by remember { mutableIntStateOf(0) }
    val installed = remember(refresh) {
        com.smartisan.music.online.plugin.PluginManager.refreshInstalled(appCtx)
        com.smartisan.music.online.plugin.PluginManager.installed.value
    }
    var confirmUninstall by remember { mutableStateOf<com.smartisan.music.online.plugin.PluginManifest?>(null) }

    if (installed.isEmpty()) {
        OnlineHintText("未安装插件。原生平台已内置；插件可在「在线音乐」页的市场安装。")
        return
    }

    installed.forEachIndexed { index, manifest ->
        val enabled = remember(refresh, manifest.id) {
            com.smartisan.music.online.plugin.PluginManager.isEnabled(appCtx, manifest.id)
        }
        fun applyToggle(on: Boolean) {
            com.smartisan.music.online.plugin.PluginManager.setEnabled(appCtx, manifest.id, on)
            scope.launch {
                if (on) {
                    com.smartisan.music.online.plugin.PluginSource.create(appCtx, manifest)
                        ?.let(com.smartisan.music.online.SourceRegistry::register)
                } else {
                    com.smartisan.music.online.SourceRegistry.unregister(manifest.id)
                }
            }
            refresh++
        }
        val interactions = remember { MutableInteractionSource() }
        val pressed by interactions.collectSmartisanPressedAsState()
        val shape = AccountRowShape.at(index, installed.size)
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = dimensionResource(R.dimen.list_item_left_right_margin))
                .heightIn(min = dimensionResource(R.dimen.list_item_min_height))
                .smartisanShadowBackground(shape.bg, shape.shadow, enabled = true, pressed = pressed)
                .padding(vertical = dimensionResource(R.dimen.mid_container_top_bottom_padding)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(dimensionResource(R.dimen.left_icon_area_width)),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Image(
                    painter = rememberSmartisanDrawablePainter(platformIconFor(manifest.id), pressed = pressed),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                BasicText(
                    manifest.name,
                    style = TextStyle(
                        color = colorResource(R.color.setting_item_text_colorlist),
                        fontSize = smartisanTextSize(R.dimen.primary_text_size),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    "v${manifest.version} · ${if (enabled) "已启用" else "已停用"}",
                    style = TextStyle(
                        color = colorResource(R.color.setting_item_summary_text_color),
                        fontSize = 12.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 卸载按钮：与开关分开，避免点击行误触发
            BasicText(
                "卸载",
                modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    confirmUninstall = manifest
                }.padding(horizontal = 8.dp, vertical = 4.dp),
                style = TextStyle(
                    color = colorResource(R.color.blue_btn_text_color_selector),
                    fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
            SmartisanSwitch(enabled, { applyToggle(it) }, Modifier.clearAndSetSemantics {})
        }
    }

    confirmUninstall?.let { m ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmUninstall = null },
            title = { BasicText("卸载插件") },
            text = { BasicText("确定卸载「${m.name}」？本地凭据一并清除。") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    com.smartisan.music.online.plugin.PluginManager.uninstall(appCtx, m.id)
                    com.smartisan.music.online.SourceRegistry.unregister(m.id)
                    confirmUninstall = null
                    refresh++
                }) { BasicText("卸载") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmUninstall = null }) { BasicText("取消") }
            },
        )
    }
}
