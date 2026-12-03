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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicText
import androidx.core.net.toUri
import com.smartisan.music.R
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
            val updateLabel =
                when {
                    progress in 0..100 -> stringResource(R.string.update_downloading, progress)
                    available != null -> stringResource(R.string.update_found, available!!.version?.toString().orEmpty())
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
            // 状态小字（错误/提示）
            if (statusText.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                BasicText(
                    statusText,
                    style = TextStyle(
                        color = androidx.compose.ui.res.colorResource(R.color.setting_item_summary_text_color),
                        fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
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
 * [1.4.46·关于移入设置卡片] 可嵌入设置主页卡片的"关于"内容行（不含标题栏/滚动容器）。
 * 由 SettingsRootPage 用 SettingsSection(R.string.update_about_group) 包裹调用，
 * 内容与原独立"关于"页一致：当前版本 / 检查更新 / 状态 / GitHub 仓库 / 全部版本。
 */
@Composable
fun AboutSectionRows() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVersion = remember { currentVersionName(context) }
    var checking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var available by remember { mutableStateOf<ReleaseInfo?>(null) }
    var progress by remember { mutableIntStateOf(-1) }
    // [1.4.47·卡片式UI] 计算卡片行数以便顶/中/底圆角连成一张卡。
    val rowCount = 4 + if (available != null) 1 else 0

    // 当前版本（只读）
    UpdateInfoRow(
        label = stringResource(R.string.update_current_version),
        value = currentVersion,
        clickable = false,
        shape = AboutRowShape.at(0, rowCount),
    )
    val updateLabel = when {
        progress in 0..100 -> stringResource(R.string.update_downloading, progress)
        available != null -> stringResource(R.string.update_found, available!!.version?.toString().orEmpty())
        checking -> stringResource(R.string.update_checking)
        else -> stringResource(R.string.update_check)
    }
    UpdateInfoRow(
        label = stringResource(R.string.update_check),
        value = updateLabel,
        clickable = true,
        onClick = {
            when {
                progress in 0..100 -> Unit
                available != null -> {
                    val rel = available ?: return@UpdateInfoRow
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
        },
        shape = AboutRowShape.at(1, rowCount),
    )
    if (statusText.isNotEmpty()) {
        BasicText(
            statusText,
            style = TextStyle(
                color = androidx.compose.ui.res.colorResource(R.color.setting_item_summary_text_color),
                fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            modifier = Modifier.padding(vertical = 6.dp),
        )
    }
    if (available != null) {
        UpdateInfoRow(
            label = stringResource(R.string.update_skip),
            value = "",
            clickable = true,
            onClick = {
                UpdateStore.skipThisVersion(context, available!!.tag)
                available = null
                statusText = context.getString(R.string.update_up_to_date)
            },
            shape = AboutRowShape.at(2, rowCount),
        )
    }
    UpdateInfoRow(
        label = stringResource(R.string.update_github_repo),
        value = stringResource(R.string.update_github_repo_summary),
        clickable = true,
        onClick = { openUrl(context, UpdateChecker.REPO_URL) },
        shape = AboutRowShape.at(if (available != null) 3 else 2, rowCount),
    )
    UpdateInfoRow(
        label = stringResource(R.string.update_open_releases),
        value = "",
        clickable = true,
        onClick = { openUrl(context, UpdateChecker.RELEASES_URL) },
        shape = AboutRowShape.at(rowCount - 1, rowCount),
    )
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
                color = smartisanStateColor(R.color.setting_item_text_colorlist, pressed, false),
                fontSize = smartisanTextSize(R.dimen.primary_text_size),
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
        )
        if (value.isNotEmpty()) {
            BasicText(
                value,
                style = TextStyle(
                    color = smartisanStateColor(R.color.blue_btn_text_color_selector, pressed, false),
                    fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
            )
        }
    }
}
