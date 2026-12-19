package com.smartisan.music.ui.shell.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.smartisan.music.R
import com.smartisan.music.online.OnlineDockTab
import com.smartisan.music.ui.navigation.MusicDestination
import com.smartisan.music.ui.theme.monetSurface

/** [V228] 侧轨宽度（dp）：与 K2 预览一致 92dp。 */
internal val MusicSideRailWidth = 92.dp

/**
 * [V228·K2] 侧边导航轨：关掉「平板多窗口」时，大屏横屏（>=840dp）把底栏的同一套 tab 项
 * 竖排到左侧（图标/文字/选中红色全部复用 [SmartisanBottomTabItem] 与原版 tabbar_* 素材）。
 * 列数多时可上下滚动；背景与底栏同一套渐变，系统栏区域用 insets padding 避开。
 */
@Composable
internal fun MusicSideRail(
    currentDestination: MusicDestination,
    destinations: List<MusicDestination>,
    onDestinationSelected: (MusicDestination) -> Unit,
    onEditRequested: () -> Unit,
    modifier: Modifier = Modifier,
    onlineDocks: List<OnlineDockTab> = emptyList(),
    activeOnlineSourceId: String? = null,
    onOnlineDockSelected: (String) -> Unit = {},
) {
    Box(
        modifier
            .width(MusicSideRailWidth)
            .fillMaxHeight()
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        monetSurface(R.color.bottom_bar_gradient_top, 0.12f),
                        monetSurface(R.color.bottom_bar_surface, 0.12f),
                    )
                )
            )
    ) {
        Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // [V171] 与底栏同规：「更多」固定最末尾，在线平台项排在它前面。
            val (moreDests, normalDests) = destinations.partition { it == MusicDestination.More }
            normalDests.forEach { destination ->
                SmartisanBottomTabItem(
                    destination,
                    activeOnlineSourceId == null && destination == currentDestination,
                    onClick = {
                        if (destination != currentDestination || activeOnlineSourceId != null) {
                            onDestinationSelected(destination)
                        }
                    },
                    modifier = Modifier.width(MusicSideRailWidth).height(64.dp),
                    onLongClick = onEditRequested,
                )
            }
            onlineDocks.forEach { dock ->
                SmartisanBottomTabItem(
                    destination = MusicDestination.More, // 占位：图标/短名由 override 提供
                    selected = activeOnlineSourceId == dock.sourceId,
                    onClick = {
                        if (activeOnlineSourceId != dock.sourceId) {
                            onOnlineDockSelected(dock.sourceId)
                        }
                    },
                    modifier = Modifier.width(MusicSideRailWidth).height(64.dp),
                    onLongClick = onEditRequested,
                    overrideLabel = dock.label,
                    overrideIconRes = dock.iconRes,
                )
            }
            val moreDest = moreDests.firstOrNull() ?: MusicDestination.More
            SmartisanBottomTabItem(
                moreDest,
                activeOnlineSourceId == null && moreDest == currentDestination,
                onClick = {
                    if (moreDest != currentDestination || activeOnlineSourceId != null) {
                        onDestinationSelected(moreDest)
                    }
                },
                modifier = Modifier.width(MusicSideRailWidth).height(64.dp),
                onLongClick = onEditRequested,
            )
        }
    }
}
