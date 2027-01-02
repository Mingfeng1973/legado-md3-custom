package io.legado.app.ui.rss.read

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.app.SearchManager
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.legado.app.R
import io.legado.app.ui.book.read.ReaderSelectionMenuSurface
import io.legado.app.ui.book.read.SelectionMenuMotion
import io.legado.app.ui.book.read.TextMenuPositionProvider
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.ProvideAppDensity
import io.legado.app.ui.widget.components.icon.AppIcon
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.utils.openUrl

/**
 * 选区锚点：首行的左/上/下与末行的右/下，全部是窗口坐标系里的像素值。
 * 与阅读器的选区菜单共用同一套落位规则，保证工具条贴在所选文字上而不是屏幕顶端。
 */
data class WebSelectionAnchor(
    val startX: Int,
    val startTopY: Int,
    val startBottomY: Int,
    val endX: Int,
    val endBottomY: Int,
)

/** 一次选区快照：选中文字 + 用于落位的锚点。 */
data class WebSelectionMenuState(
    val text: String,
    val anchor: WebSelectionAnchor,
)

/**
 * 自绘工具条里的动作。key 与 [SelectionActionBarOrder.Entry.key] 一一对应，
 * 因此设置页里调整的顺序会直接作用到这里。
 */
enum class WebSelectionAction(
    val key: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    Copy("copy", R.string.copy, Icons.Outlined.ContentCopy),
    SelectAll("selectAll", R.string.select_all, Icons.Filled.SelectAll),
    Dict("dict", R.string.dict, Icons.AutoMirrored.Outlined.MenuBook),
    DictTango("dictTango", R.string.dict_tango_label, Icons.Outlined.Language),
    Share("share", R.string.share, Icons.Outlined.Share),
    WebSearch("webSearch", R.string.selection_menu_web_search, Icons.Outlined.Search);

    companion object {
        private val byKey: Map<String, WebSelectionAction> =
            WebSelectionAction.entries.associateBy { it.key }

        /** 按设置页里的顺序（[SelectionActionBarOrder.Entry]）生成工具条按钮。 */
        fun fromOrder(order: List<SelectionActionBarOrder.Entry>): List<WebSelectionAction> =
            order.mapNotNull { entry -> byKey[entry.key] }
    }
}

/**
 * 选中文字后的浮动工具条（WebView 场景）。
 *
 * 系统 ActionMode 在 Android 13+ 把工具条固定在屏幕顶端，位置不可控，
 * 所以订阅阅读页改成自绘：落位算法与卡片样式直接复用阅读器的选区菜单。
 */
@Composable
fun WebSelectionMenu(
    state: WebSelectionMenuState?,
    actions: List<WebSelectionAction>,
    onAction: (WebSelectionAction) -> Unit,
    onDismiss: () -> Unit,
) {
    var retainedState by remember { mutableStateOf(state) }
    SideEffect {
        if (state != null) retainedState = state
    }
    val visibilityState = remember { MutableTransitionState(false) }
    visibilityState.targetState = state != null
    val displayedState = state ?: retainedState ?: return
    if (!visibilityState.currentState && !visibilityState.targetState) return

    val density = LocalDensity.current
    val containerWidth = LocalWindowInfo.current.containerSize.width
    val menuShadowPadding = 12.dp
    val shadowPaddingPx = with(density) { menuShadowPadding.roundToPx() }
    val positionProvider = remember(
        displayedState.anchor,
        density.density,
        shadowPaddingPx,
    ) {
        TextMenuPositionProvider(
            density = density.density,
            startX = displayedState.anchor.startX,
            startTopY = displayedState.anchor.startTopY,
            startBottomY = displayedState.anchor.startBottomY,
            endX = displayedState.anchor.endX,
            endBottomY = displayedState.anchor.endBottomY,
            shadowPadding = shadowPaddingPx,
        )
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        ProvideAppDensity {
            AnimatedVisibility(
                visibleState = visibilityState,
                enter = SelectionMenuMotion.enter(),
                exit = SelectionMenuMotion.exit(),
            ) {
                Box(modifier = Modifier.padding(menuShadowPadding)) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = with(density) { containerWidth.toDp() } - 32.dp)
                            .wrapContentWidth(Alignment.Start)
                    ) {
                        ReaderSelectionMenuSurface(
                            modifier = Modifier.wrapContentWidth(Alignment.Start),
                            elevation = 6.dp,
                            cornerRadius = 12.dp,
                        ) {
                            Row(
                                modifier = Modifier.wrapContentWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LazyRow(verticalAlignment = Alignment.CenterVertically) {
                                    itemsIndexed(
                                        items = actions,
                                        key = { _, action -> action.key },
                                    ) { index, action ->
                                        WebSelectionMenuItem(
                                            action = action,
                                            startPadding = if (index == 0) 16.dp else 10.dp,
                                            onClick = { onAction(action) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebSelectionMenuItem(
    action: WebSelectionAction,
    startPadding: Dp,
    onClick: () -> Unit,
) {
    val label = stringResource(action.labelRes)
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(start = startPadding, end = 10.dp, top = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppIcon(
            imageVector = action.icon,
            contentDescription = label,
            tint = LegadoTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        AppText(
            text = label,
            style = LegadoTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

/** 「网页搜索」：优先交给系统的搜索入口，找不到再退到浏览器搜索。 */
internal fun Context.openWebSearch(text: String) {
    if (text.isBlank()) return
    val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        openUrl("https://www.bing.com/search?q=${Uri.encode(text)}")
    }
}
