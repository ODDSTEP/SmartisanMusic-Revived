package com.smartisan.music.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.core.net.toUri
import com.smartisan.music.R
import com.smartisan.music.ui.library.cardTextureMonet
import com.smartisan.music.ui.settings.settingsTextStyle
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanShadowBackground
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.theme.monetSurfaceContainer
import com.smartisan.music.ui.settings.RowShape
import com.smartisan.music.ui.settings.SettingsRow
import com.smartisan.music.online.ui.StandardRowValue
import kotlinx.coroutines.launch

/** [1.4.47·卡片式UI] 关于卡片行形状：与设置页 RowShape 同一套白底+阴影资源。 */
private enum class AboutRowShape(val bg: Int, val shadow: Int) {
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
 * [在线更新] 检查更新 / 关于页。
 *
 * 视觉严格复用设置页语言：SmartisanTitleBar + libraryTexture + 分组标题 + 卡片行
 * （themedListRowBackground / smartisanStateColor / smartisanClick），不新造组件。
 */
@Composable
internal fun UpdateSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVersion = remember { currentVersionName(context) }

    var checking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var available by remember { mutableStateOf<ReleaseInfo?>(null) }
    var progress by remember { mutableIntStateOf(-1) }

    // 进页静默检查一次（不打扰：失败只显示一行小字）
    LaunchedEffect(active) {
        if (!active || checking || available != null) return@LaunchedEffect
        doCheck(context, currentVersion, { checking = it }, { text, rel ->
            statusText = text
            available = rel
        })
    }

    SmartisanTitleBarForUpdate(onClose)

    if (!active) return

    Column(modifier.fillMaxSize().libraryTexture(pageDeep = true)) {
        Column(
            Modifier.fillMaxWidth().weight(1f).libraryTexture(pageDeep = true)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = dimensionResource(R.dimen.list_item_left_right_margin)),
        ) {
            UpdateSectionHeader(stringResource(R.string.update_about_group))
            // 当前版本行（只读）
            UpdateInfoRow(
                label = stringResource(R.string.update_current_version),
                value = currentVersion,
                clickable = false,
            )
            // 检查更新 / 下载安装 行
            // [V155·关于卡片不再拦腰截断] 检查状态直接变成"检查更新"行的蓝字 value，
            // 不再在卡片中间插一行裸灰字（旧代码用 Spacer+BasicText 把白卡劈成两截）。
            val updateLabel =
                when {
                    progress in 0..100 -> stringResource(R.string.update_downloading, progress)
                    available != null -> stringResource(R.string.update_found, available!!.version?.toString().orEmpty())
                    statusText.isNotEmpty() -> statusText
                    checking -> stringResource(R.string.update_checking)
                    else -> stringResource(R.string.update_check)
                }
            UpdateInfoRow(
                label = stringResource(R.string.update_check),
                value = updateLabel,
                clickable = true,
                onClick = {
                    when {
                        progress in 0..100 -> Unit // 下载中，忽略点击
                        available != null -> {
                            val rel = available!!
                            val asset = rel.bestApk(supportedAbis()) ?: return@UpdateInfoRow
                            if (!UpdateInstaller.canInstall(context)) {
                                statusText = context.getString(R.string.update_permission_needed)
                                context.startActivity(UpdateInstaller.manageUnknownSourcesIntent(context))
                                return@UpdateInfoRow
                            }
                            scope.launch {
                                progress = 0
                                statusText = ""
                                val result = UpdateDownloader.download(context, asset) { progress = it }
                                when (result) {
                                    is UpdateDownloader.DownloadResult.Success -> {
                                        progress = -1
                                        statusText = context.getString(R.string.update_download_done)
                                        UpdateInstaller.install(context, result.file)
                                    }
                                    is UpdateDownloader.DownloadResult.Failure -> {
                                        progress = -1
                                        statusText = context.getString(
                                            R.string.update_download_failed, result.reason,
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        }
                        else -> scope.launch {
                            doCheck(context, currentVersion, { checking = it }, { text, rel ->
                                statusText = text
                                available = rel
                            })
                        }
                    }
                },
            )
            // [V155] 状态已并入"检查更新"行蓝字，不再插裸灰字劈开卡片。
            // 跳过此版本（仅当有更新时）
            if (available != null) {
                UpdateInfoRow(
                    label = stringResource(R.string.update_skip),
                    value = "",
                    clickable = true,
                    onClick = {
                        val rel = available!!
                        UpdateStore.skipThisVersion(context, rel.tag)
                        available = null
                        statusText = context.getString(R.string.update_up_to_date)
                    },
                )
                // [V154·直链下载] 用浏览器打开 GitHub APK 直链（弱网更稳）。
                UpdateInfoRow(
                    label = stringResource(R.string.update_browser_download),
                    value = stringResource(R.string.update_browser_download_summary),
                    clickable = true,
                    onClick = { openApkDownload(context, available?.bestApk(supportedAbis())) },
                )
            }

            Spacer(Modifier.height(14.dp))
            UpdateSectionHeader(stringResource(R.string.update_github_repo))
            UpdateInfoRow(
                label = stringResource(R.string.update_github_repo),
                value = stringResource(R.string.update_github_repo_summary),
                clickable = true,
                onClick = { openUrl(context, UpdateChecker.REPO_URL) },
            )
            UpdateInfoRow(
                label = stringResource(R.string.update_open_releases),
                value = "",
                clickable = true,
                onClick = { openUrl(context, UpdateChecker.RELEASES_URL) },
            )
            Spacer(Modifier.height(dimensionResource(R.dimen.list_item_vertical_gap)))
        }
    }
}

private suspend fun doCheck(
    context: Context,
    currentVersion: String,
    onChecking: (Boolean) -> Unit,
    onResult: (String, ReleaseInfo?) -> Unit,
) {
    val parsed = UpdateVersion.parse(currentVersion)
    if (parsed == null) {
        onResult("当前版本号无法解析: $currentVersion", null)
        return
    }
    // 用户点检查时清掉跳过标记，保证能重新看到更新
    UpdateStore.clearSkipped(context)
    onChecking(true)
    val result = UpdateChecker.check(parsed)
    onChecking(false)
    UpdateStore.markChecked(context)
    when (result) {
        is UpdateChecker.CheckResult.UpdateAvailable -> {
            if (UpdateStore.isSkipped(result.release.tag)) {
                onResult(context.getString(R.string.update_up_to_date), null)
            } else {
                onResult("", result.release)
            }
        }
        is UpdateChecker.CheckResult.UpToDate ->
            onResult(context.getString(R.string.update_up_to_date), null)
        is UpdateChecker.CheckResult.Error ->
            onResult(context.getString(R.string.update_failed, result.reason), null)
    }
}

private fun currentVersionName(context: Context): String =
    runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")

private fun supportedAbis(): List<String> =
    android.os.Build.SUPPORTED_ABIS.toList()

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * [V154·直链下载] 用浏览器打开 GitHub Release 的 APK 直链。
 * 系统下载器支持断点续传/弱网重试，绕开应用内 OkHttp + gh-proxy 在极慢网络下易截断的问题。
 * 直链 = 检查更新拿到的 `browser_download_url`，即用户记忆里"点进去直接下载 APK"的那个链接。
 */
private fun openApkDownload(context: Context, asset: ReleaseAsset?) {
    if (asset == null) return
    openUrl(context, asset.downloadUrl)
}

/**
 * [1.4.46·关于移入设置卡片] 可嵌入设置主页卡片的"关于"内容行（不含标题栏/滚动容器）。
 * 由 SettingsRootPage 用 SettingsSection(R.string.update_about_group) 包裹调用，
 * 内容与原独立"关于"页一致：当前版本 / 检查更新 / 状态 / GitHub 仓库 / 全部版本。
 */
@Composable
fun AboutSectionRows(
    /** [V167] 支持开发者走二级页面（非弹窗）。 */
    onSponsorClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVersion = remember { currentVersionName(context) }
    var checking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var available by remember { mutableStateOf<ReleaseInfo?>(null) }
    var progress by remember { mutableIntStateOf(-1) }
    // [V178·当前版本可点] 点「当前版本」弹居中弹窗，说明本版更新了什么、建议验收哪些点。
    var showVersionNotes by remember { mutableStateOf(false) }
    // [V160·关于卡片按标准重做] 行数随“有更新”动态变化：常规 5 行；有更新时多
    // 「跳过此版本」「用浏览器下载」两行 → 7 行，顶/中/底圆角连成一张标准卡。
    // [V163·转码缓存迁入关于] 末行由「全部版本」腾给「转码缓存」，常规 5 / 有更新 7。
    // [V166] 末行新增「支持开发者」（微信/支付宝赞助 + 开发数据可视化）→ 6 / 有更新 8。
    // [V167] 从弹窗改为二级页面，删除 showSponsor 状态。
    // [V170] 新增「联系开发者」一行；用户关闭「支持开发者」后该行消失，rowCount 随之变化。
    // [V193·转码缓存迁出] 转码缓存移到「播放引擎」卡片（用户：它是引擎相关、不是关于信息）。
    //   关于卡片尾部回到「支持开发者 / 联系开发者」两行，rowCount 相应 -1。
    // [V210·开源致谢] 新增「开源致谢」一行（README 里有致谢但 App 里看不到，被上游误认为未致谢）。
    val sponsorHidden by com.smartisan.music.data.settings.UiPrefsStore
        .sponsorHidden(context).collectAsState(initial = false)
    // V210: 基数 +1（开源致谢行）
    val rowCount = 6 + 1 + (if (available != null) 2 else 0) - (if (sponsorHidden) 1 else 0)
    // 尾部两行：支持开发者（可隐藏）/ 联系开发者
    val tailRows = if (sponsorHidden) 1 else 2

    // [V160] 每一行都复用设置页标准 SettingsRow + RowShape + StandardRowValue，
    // 与「在线音乐/插件管理/通用设置」等卡片完全同构（白底卡 + 固定行高 + 蓝字箭头），
    // 彻底替换旧自建 UpdateInfoRow（group_list_item_bg + iconArea/2 缩进 + 可变 heightIn），
    // 后者正是用户多轮反馈“关于卡片与其它卡片差别巨大”的根因。

    // 当前版本（V178：可点击 → 居中弹窗说明本版更新与验收点）
    val srcVersion = remember { MutableInteractionSource() }
    SettingsRow(
        R.string.update_current_version,
        null,
        RowShape.at(0, rowCount),
        true,
        srcVersion,
        Modifier.clickable(srcVersion, null, onClick = smartisanClick { showVersionNotes = true }),
        titleText = stringResource(R.string.update_current_version),
    ) {
        StandardRowValue(currentVersion, arrow = true)
    }

    if (showVersionNotes) {
        VersionNotesDialog(onDismiss = { showVersionNotes = false })
    }

    // [V155·状态并入蓝字] 检查状态直接作为“检查更新”行蓝字 value。
    val updateLabel = when {
        progress in 0..100 -> stringResource(R.string.update_downloading, progress)
        available != null -> stringResource(R.string.update_found, available!!.version?.toString().orEmpty())
        statusText.isNotEmpty() -> statusText
        checking -> stringResource(R.string.update_checking)
        else -> stringResource(R.string.update_check)
    }
    val srcCheck = remember { MutableInteractionSource() }
    SettingsRow(
        R.string.update_check,
        null,
        RowShape.at(1, rowCount),
        true,
        srcCheck,
        Modifier.clickable(srcCheck, null, onClick = smartisanClick {
            when {
                progress in 0..100 -> Unit
                available != null -> {
                    val rel = available ?: return@smartisanClick
                    val asset = rel.bestApk(supportedAbis()) ?: return@smartisanClick
                    if (!UpdateInstaller.canInstall(context)) {
                        statusText = context.getString(R.string.update_permission_needed)
                        context.startActivity(UpdateInstaller.manageUnknownSourcesIntent(context))
                        return@smartisanClick
                    }
                    scope.launch {
                        progress = 0
                        statusText = ""
                        val result = UpdateDownloader.download(context, asset) { progress = it }
                        when (result) {
                            is UpdateDownloader.DownloadResult.Success -> {
                                progress = -1
                                statusText = context.getString(R.string.update_download_done)
                                UpdateInstaller.install(context, result.file)
                            }
                            is UpdateDownloader.DownloadResult.Failure -> {
                                progress = -1
                                statusText = context.getString(R.string.update_download_failed, result.reason)
                            }
                            else -> Unit
                        }
                    }
                }
                else -> scope.launch {
                    doCheck(context, currentVersion, { checking = it }, { text, rel ->
                        statusText = text
                        available = rel
                    })
                }
            }
        }),
        titleText = stringResource(R.string.update_check),
    ) {
        StandardRowValue(updateLabel, arrow = true)
    }

    // [V155] 状态已并入"检查更新"行蓝字，不再插裸灰字劈开卡片。
    if (available != null) {
        val srcSkip = remember { MutableInteractionSource() }
        SettingsRow(
            R.string.update_skip,
            null,
            RowShape.at(2, rowCount),
            true,
            srcSkip,
            Modifier.clickable(srcSkip, null, onClick = smartisanClick {
                UpdateStore.skipThisVersion(context, available!!.tag)
                available = null
                statusText = context.getString(R.string.update_up_to_date)
            }),
            titleText = stringResource(R.string.update_skip),
        ) {
            StandardRowValue("", arrow = true)
        }
        // [V154·直链下载] 用浏览器打开 GitHub APK 直链（弱网更稳）。
        val srcBrowser = remember { MutableInteractionSource() }
        SettingsRow(
            R.string.update_browser_download,
            null,
            RowShape.at(3, rowCount),
            true,
            srcBrowser,
            Modifier.clickable(srcBrowser, null, onClick = smartisanClick {
                openApkDownload(context, available?.bestApk(supportedAbis()))
            }),
            titleText = stringResource(R.string.update_browser_download),
        ) {
            StandardRowValue(stringResource(R.string.update_browser_download_summary), arrow = true)
        }
    }
    val srcRepo = remember { MutableInteractionSource() }
    SettingsRow(
        R.string.update_github_repo,
        null,
        RowShape.at(if (available != null) 4 else 2, rowCount),
        true,
        srcRepo,
        Modifier.clickable(srcRepo, null, onClick = smartisanClick { openUrl(context, UpdateChecker.REPO_URL) }),
        titleText = stringResource(R.string.update_github_repo),
    ) {
        StandardRowValue(stringResource(R.string.update_github_repo_summary), arrow = true)
    }
    // [V210·开源致谢] 行点击弹窗，列出上游项目与许可说明。
    var showCredits by remember { mutableStateOf(false) }
    val srcCredits = remember { MutableInteractionSource() }
    SettingsRow(
        R.string.open_source_credits,
        null,
        RowShape.at(if (available != null) 5 else 3, rowCount),
        true,
        srcCredits,
        Modifier.clickable(srcCredits, null, onClick = smartisanClick { showCredits = true }),
        titleText = stringResource(R.string.open_source_credits),
    ) {
        StandardRowValue(stringResource(R.string.open_source_credits_summary), arrow = true)
    }
    if (showCredits) {
        CreditsDialog(onDismiss = { showCredits = false })
    }

    val srcReleases = remember { MutableInteractionSource() }
    SettingsRow(
        R.string.update_open_releases,
        null,
        RowShape.at(rowCount - tailRows - 1, rowCount),
        true,
        srcReleases,
        Modifier.clickable(srcReleases, null, onClick = smartisanClick { openUrl(context, UpdateChecker.RELEASES_URL) }),
        titleText = stringResource(R.string.update_open_releases),
    ) {
        StandardRowValue("", arrow = true)
    }

    // [V167·赞助渠道] 「支持开发者」二级页面；[V170] 用户在该页点「不再显示」后本行永久隐藏。
    if (!sponsorHidden) {
        val srcSponsor = remember { MutableInteractionSource() }
        SettingsRow(
            R.string.sponsor_title,
            null,
            RowShape.at(rowCount - 2, rowCount),
            true,
            srcSponsor,
            Modifier.clickable(srcSponsor, null, onClick = smartisanClick { onSponsorClick() }),
            titleText = stringResource(R.string.sponsor_title),
        ) {
            StandardRowValue("", arrow = true)
        }
    }

    // [V170] 末行「联系开发者」：蓝字指向酷安个人主页，优先用酷安 App 打开。
    val srcContact = remember { MutableInteractionSource() }
    SettingsRow(
        R.string.contact_developer,
        null,
        RowShape.at(rowCount - 1, rowCount),
        true,
        srcContact,
        Modifier.clickable(srcContact, null, onClick = smartisanClick { openCoolapkProfile(context) }),
        titleText = stringResource(R.string.contact_developer),
    ) {
        StandardRowValue(stringResource(R.string.contact_developer_summary), arrow = true)
    }

}

@Composable
private fun SmartisanTitleBarForUpdate(onClose: () -> Unit) {
    // 占位：真实标题栏由外层 MorePage 的 MoreSubPageTitleStack 提供；
    // 此处保留函数签名以兼容未来独立挂载。
}

@Composable
private fun UpdateSectionHeader(title: String) {
    val containerColor = monetSurfaceContainer()
    Box(
        Modifier.fillMaxWidth().heightIn(min = 26.dp)
            .then(if (containerColor != null) Modifier.background(containerColor) else Modifier)
            .padding(start = dimensionResource(R.dimen.listview_items_margin_left)),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            title,
            style = TextStyle(
                color = androidx.compose.ui.res.colorResource(R.color.title_text_color),
                fontSize = androidx.compose.ui.unit.TextUnit(13.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
        )
    }
}

@Composable
private fun UpdateInfoRow(
    label: String,
    value: String,
    clickable: Boolean,
    onClick: () -> Unit = {},
    shape: AboutRowShape = AboutRowShape.Single,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectSmartisanPressedAsState()
    val iconArea = dimensionResource(R.dimen.left_icon_area_width)
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = dimensionResource(R.dimen.list_item_left_right_margin))
            .heightIn(min = dimensionResource(R.dimen.list_item_min_height))
            // [1.4.47·卡片式UI] 设置页同款白底+阴影，替换原裸灰字行。
            .smartisanShadowBackground(shape.bg, shape.shadow, enabled = true, pressed = pressed)
            .then(
                if (clickable) {
                    Modifier.clickable(
                        interactionSource = interactions,
                        indication = null,
                        onClick = smartisanClick(onClick),
                    )
                } else Modifier,
            )
            .padding(vertical = dimensionResource(R.dimen.mid_container_top_bottom_padding)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            modifier = Modifier.weight(1f).padding(start = iconArea / 2),
            style = TextStyle(
                color = smartisanStateColor(R.color.setting_item_text_colorlist, true, pressed),
                fontSize = smartisanTextSize(R.dimen.primary_text_size),
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
        )
        if (value.isNotEmpty()) {
            BasicText(
                value,
                style = TextStyle(
                    color = smartisanStateColor(R.color.blue_btn_text_color_selector, true, pressed),
                    fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
            )
        }
    }
}


/**
 * [V170] 打开开发者的酷安主页。三层兜底，保证任何机型都点得动：
 * 1) 酷安 App 深链 coolmarket://u/2395658；
 * 2) 用酷安包名打开 https 主页（酷安若注册了 App Links 会直接进 App）；
 * 3) 交给系统浏览器打开 https。
 */
private fun openCoolapkProfile(context: android.content.Context) {
    val pkg = "com.coolapk.market"
    val candidates = listOf(
        Triple("coolmarket://u/2395658", pkg, true),
        Triple("https://www.coolapk.com/u/2395658", pkg, true),
        Triple("https://www.coolapk.com/u/2395658", null, false),
    )
    for ((url, target, pin) in candidates) {
        val ok = runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (pin && target != null) setPackage(target)
                },
            )
            true
        }.getOrDefault(false)
        if (ok) return
    }
}

/**
 * [V178·当前版本说明弹窗] 居中弹窗样板（与「播放速度」「分隔符」同款）：
 * 外层 `revone_global_dialog_shape_background` 浅灰四角圆角卡 + 48dp 标题区 +
 * 内层 `revone_global_dialog_message_background` 白色直角内容 + 底部 `revone_dialog_button_bg_selector`。
 * 只展示 [VersionHighlights]，不写实现细节。
 */
/** [V212] 版本更新 / 开源致谢两个弹窗共用同一正文高度，保证弹窗尺寸严格一致（内容多则内部滚动）。 */
private val SharedDialogBodyHeight = 360.dp

@Composable
private fun VersionNotesDialog(onDismiss: () -> Unit) {
    com.smartisan.music.ui.components.SmartisanModal(
        onDismiss = onDismiss,
        modifier =
            Modifier
                .widthIn(max = dimensionResource(R.dimen.revone_global_dialog_content_width))
                .fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .cardTextureMonet(
                    R.drawable.revone_global_dialog_shape_background
                )
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .height(dimensionResource(R.dimen.revone_dialog_button_height)),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    "版本更新 · ${VersionHighlights.version}",
                    style =
                        TextStyle(
                            color = androidx.compose.ui.res.colorResource(R.color.title_color),
                            fontSize = 17.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
            Column(
                Modifier.fillMaxWidth()
                    .cardTextureMonet(
                        R.drawable.revone_global_dialog_message_background
                    )
                    .height(SharedDialogBodyHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                VersionNoteGroup("本次更新", VersionHighlights.changes)
                Spacer(Modifier.height(14.dp))
                VersionNoteGroup("建议验收", VersionHighlights.acceptance)
            }
            com.smartisan.music.ui.components.SmartisanDialogButton(
                "知道了",
                onDismiss,
                Modifier.fillMaxWidth()
                    .height(dimensionResource(R.dimen.revone_dialog_button_height)),
                backgroundRes = R.drawable.revone_dialog_button_bg_selector,
                textColorRes = R.color.blue_btn_text_color_selector,
            )
        }
    }
}

/**
 * [V210·开源致谢弹窗] App 内直接可见的致谢，避免只在 README 里写而上游看不到。
 * 结构复用 [VersionNotesDialog]（标题栏 + 灰底正文 + 底部按钮）。
 */
@Composable
private fun CreditsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    com.smartisan.music.ui.components.SmartisanModal(
        onDismiss = onDismiss,
        modifier =
            Modifier
                .widthIn(max = dimensionResource(R.dimen.revone_global_dialog_content_width))
                .fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .cardTextureMonet(R.drawable.revone_global_dialog_shape_background)
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .height(dimensionResource(R.dimen.revone_dialog_button_height)),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    stringResource(R.string.open_source_credits_title),
                    style =
                        TextStyle(
                            color = androidx.compose.ui.res.colorResource(R.color.title_color),
                            fontSize = 17.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
            Column(
                Modifier.fillMaxWidth()
                    .cardTextureMonet(R.drawable.revone_global_dialog_message_background)
                    .height(SharedDialogBodyHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                // [V211·排版修正] 复用「版本更新」弹窗的分组排版：分组标题 + ·列表，避免一整段文字挤在一起。
                // 每组按「谁致谢谁」拆分，直接上游 / 本项目的致谢 / 上游项目的致谢 / 许可，彼此分明。
                VersionNoteGroup(
                    stringResource(R.string.open_source_credits_group_fork),
                    stringArrayResource(R.array.open_source_credits_fork).toList(),
                )
                Spacer(Modifier.height(12.dp))
                VersionNoteGroup(
                    stringResource(R.string.open_source_credits_group_online),
                    stringArrayResource(R.array.open_source_credits_online).toList(),
                )
                Spacer(Modifier.height(12.dp))
                VersionNoteGroup(
                    stringResource(R.string.open_source_credits_group_audio),
                    stringArrayResource(R.array.open_source_credits_audio).toList(),
                )
                Spacer(Modifier.height(12.dp))
                VersionNoteGroup(
                    stringResource(R.string.open_source_credits_group_upstream),
                    stringArrayResource(R.array.open_source_credits_upstream).toList(),
                )
                Spacer(Modifier.height(12.dp))
                VersionNoteGroup(
                    stringResource(R.string.open_source_credits_group_license),
                    stringArrayResource(R.array.open_source_credits_license).toList(),
                )
            }
            com.smartisan.music.ui.components.SmartisanDialogButton(
                stringResource(R.string.open_source_credits_view_readme),
                {
                    openUrl(context, "${UpdateChecker.REPO_URL}#致谢")
                    onDismiss()
                },
                Modifier.fillMaxWidth()
                    .height(dimensionResource(R.dimen.revone_dialog_button_height)),
                backgroundRes = R.drawable.revone_dialog_button_bg_selector,
                textColorRes = R.color.blue_btn_text_color_selector,
            )
        }
    }
}

@Composable
private fun VersionNoteGroup(title: String, items: List<String>) {
    BasicText(
        title,
        style =
            settingsTextStyle(summary = true)
                .copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
    )
    Spacer(Modifier.height(6.dp))
    items.forEach { item ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            BasicText(
                "·",
                style =
                    TextStyle(
                        color = androidx.compose.ui.res.colorResource(R.color.setting_item_summary_text_color),
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
            BasicText(
                item,
                Modifier.weight(1f).padding(start = 6.dp),
                style =
                    TextStyle(
                        color = androidx.compose.ui.res.colorResource(R.color.setting_item_text_color),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
        }
    }
}
