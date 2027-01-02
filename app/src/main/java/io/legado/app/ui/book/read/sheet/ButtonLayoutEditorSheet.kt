package io.legado.app.ui.book.read.sheet

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.legado.app.R
import io.legado.app.ui.book.read.ReadBookButtonConfigItem
import io.legado.app.ui.book.read.ReadBookIntent
import io.legado.app.ui.book.read.ReadButtonConfigDelegate
import io.legado.app.ui.book.read.ReadMenuActionIds
import io.legado.app.ui.book.read.ReadMenuButtonInfo
import io.legado.app.ui.book.read.readMenuActionScopeLabelRes
import io.legado.app.ui.book.read.readMenuButtonInfos
import io.legado.app.ui.book.read.topBarActionButtonInfos
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.ConfigListEntry
import io.legado.app.ui.widget.components.ReorderableConfigList
import io.legado.app.ui.widget.components.button.ConfirmDismissButtonsRow
import io.legado.app.ui.widget.components.button.series.SmallPlainButton
import io.legado.app.ui.widget.components.card.NormalCard
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.tabRow.CardTabRow
import io.legado.app.ui.widget.components.text.AppText

internal enum class ButtonLayoutTarget(val titleRes: Int) {
    TopBar(R.string.button_target_top_bar),
    Floating(R.string.button_target_floating),
    BottomBar(R.string.button_target_bottom_bar),
}

/**
 * 顶栏、浮动图标、底栏共用的按钮布局编辑器：
 * 三个入口打开的是同一个弹窗，顶部切换位置，实时预览当前启用效果，
 * 下方拖拽排序 / 开关按钮，一次保存三处布局，并支持恢复默认。
 */
@Composable
internal fun ButtonLayoutEditorSheet(
    show: Boolean,
    initialTarget: ButtonLayoutTarget,
    bottomBarItems: List<ReadBookButtonConfigItem>,
    titleBarButtonItems: List<ReadBookButtonConfigItem>,
    titleBarActionItems: List<ReadBookButtonConfigItem>,
    titleBarCustomIcons: Map<String, String>,
    menuCustomIcons: Map<String, String>,
    onDismissRequest: () -> Unit,
    onIntent: (ReadBookIntent) -> Unit,
) {
    val context = LocalContext.current
    val infoMap = remember(context) {
        (topBarActionButtonInfos(context) + readMenuButtonInfos(context)).associateBy { it.id }
    }
    val subtitleMap = remember(context) {
        ReadMenuActionIds.mapNotNull { id ->
            readMenuActionScopeLabelRes(id)?.let { res -> id to context.getString(res) }
        }.toMap()
    }
    val originals = remember(bottomBarItems, titleBarButtonItems, titleBarActionItems, infoMap, subtitleMap) {
        mapOf(
            ButtonLayoutTarget.TopBar to buildEntries(titleBarActionItems, infoMap, subtitleMap),
            ButtonLayoutTarget.Floating to buildEntries(titleBarButtonItems, infoMap, subtitleMap),
            ButtonLayoutTarget.BottomBar to buildEntries(bottomBarItems, infoMap, subtitleMap),
        )
    }
    val defaults = remember(infoMap, subtitleMap) {
        mapOf(
            ButtonLayoutTarget.TopBar to buildDefaultEntries(
                ReadButtonConfigDelegate.DEFAULT_TITLE_BAR_ACTION_IDS,
                infoMap,
                subtitleMap,
            ),
            ButtonLayoutTarget.Floating to buildDefaultEntries(
                ReadButtonConfigDelegate.DEFAULT_ENABLED_BUTTON_IDS,
                infoMap,
                subtitleMap,
            ),
            ButtonLayoutTarget.BottomBar to buildDefaultEntries(
                ReadButtonConfigDelegate.DEFAULT_ENABLED_BUTTON_IDS,
                infoMap,
                subtitleMap,
            ),
        )
    }
    var selectedTarget by remember(initialTarget) { mutableStateOf(initialTarget) }
    var drafts by remember(originals) { mutableStateOf(originals) }
    var editorGeneration by remember { mutableIntStateOf(0) }
    val initialForTab = remember(selectedTarget, editorGeneration) {
        drafts[selectedTarget] ?: originals.getValue(selectedTarget)
    }
    val target = selectedTarget
    val customIcons = when (target) {
        ButtonLayoutTarget.BottomBar -> menuCustomIcons
        else -> titleBarCustomIcons
    }
    val onSelectIcon: (String) -> Unit = { id ->
        if (target == ButtonLayoutTarget.BottomBar) {
            onIntent(ReadBookIntent.OpenMenuCustomIconPicker(id))
        } else {
            onIntent(ReadBookIntent.OpenTitleBarCustomIconPicker(id))
        }
    }
    val onClearIcon: (String) -> Unit = { id ->
        onIntent(
            ReadBookIntent.UpdateConfig(
                if (target == ButtonLayoutTarget.BottomBar) {
                    io.legado.app.ui.book.read.ConfigUpdate.MenuCustomIcon(id, "")
                } else {
                    io.legado.app.ui.book.read.ConfigUpdate.TitleBarCustomIcon(id, "")
                }
            )
        )
    }

    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.button_layout_editor_title),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            CardTabRow(
                tabTitles = ButtonLayoutTarget.entries.map { stringResource(it.titleRes) },
                selectedTabIndex = selectedTarget.ordinal,
                onTabSelected = { selectedTarget = ButtonLayoutTarget.entries[it] },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            ReorderableConfigList(
                initialEntries = initialForTab,
                customIcons = customIcons,
                onSelectIcon = onSelectIcon,
                onClearIcon = onClearIcon,
                onDismiss = onDismissRequest,
                onConfirm = { confirmed ->
                    drafts = drafts + (target to confirmed)
                },
                reorderEnabledFirst = true,
                showButtons = false,
                onEntriesChange = { entries ->
                    drafts = drafts + (target to entries)
                },
                headerContent = { entries ->
                    ButtonLayoutPreview(
                        entries = entries,
                        customIcons = customIcons,
                        onReset = {
                            drafts = drafts + (target to defaults.getValue(target))
                            editorGeneration++
                        },
                    )
                },
            )
            ConfirmDismissButtonsRow(
                onDismiss = onDismissRequest,
                onConfirm = {
                    val top = drafts[ButtonLayoutTarget.TopBar] ?: originals.getValue(ButtonLayoutTarget.TopBar)
                    val floating = drafts[ButtonLayoutTarget.Floating] ?: originals.getValue(ButtonLayoutTarget.Floating)
                    val bottom = drafts[ButtonLayoutTarget.BottomBar] ?: originals.getValue(ButtonLayoutTarget.BottomBar)
                    onIntent(
                        ReadBookIntent.SaveTitleBarActionConfig(
                            top.map { ReadBookButtonConfigItem(it.id, it.enabled) }
                        )
                    )
                    onIntent(
                        ReadBookIntent.SaveTitleBarButtonConfig(
                            floating.map { ReadBookButtonConfigItem(it.id, it.enabled) }
                        )
                    )
                    onIntent(
                        ReadBookIntent.SaveMenuButtonConfig(
                            bottom.map { ReadBookButtonConfigItem(it.id, it.enabled) }
                        )
                    )
                    onDismissRequest()
                },
                dismissText = stringResource(R.string.cancel),
                confirmText = stringResource(R.string.action_save),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
    }
}

@Composable
private fun ButtonLayoutPreview(
    entries: List<ConfigListEntry>,
    customIcons: Map<String, String>,
    onReset: () -> Unit,
) {
    val enabledEntries = entries.filter { it.enabled }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = stringResource(R.string.read_menu_live_preview),
                style = LegadoTheme.typography.titleSmallEmphasized,
                color = LegadoTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            SmallPlainButton(
                onClick = onReset,
                text = stringResource(R.string.restore_default),
            )
        }
        NormalCard(
            cornerRadius = 16.dp,
            containerColor = LegadoTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (enabledEntries.isEmpty()) {
                    AppText(
                        text = stringResource(R.string.button_layout_preview_empty),
                        style = LegadoTheme.typography.labelSmall,
                        color = LegadoTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        enabledEntries.forEach { entry ->
                            val customIcon = customIcons[entry.id]
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(34.dp),
                            ) {
                                if (!customIcon.isNullOrBlank()) {
                                    AsyncImage(
                                        model = customIcon,
                                        contentDescription = entry.label,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    entry.icon?.let { icon ->
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = entry.label,
                                            tint = LegadoTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                AppText(
                    text = stringResource(
                        R.string.button_layout_preview_count,
                        enabledEntries.size,
                        entries.size - enabledEntries.size,
                    ),
                    style = LegadoTheme.typography.labelSmall,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun buildEntries(
    items: List<ReadBookButtonConfigItem>,
    infoMap: Map<String, ReadMenuButtonInfo>,
    subtitleMap: Map<String, String>,
): List<ConfigListEntry> = items.mapNotNull { item ->
    val info = infoMap[item.id] ?: return@mapNotNull null
    ConfigListEntry(
        id = item.id,
        enabled = item.enabled,
        icon = info.icon,
        label = info.label,
        subtitle = subtitleMap[item.id],
    )
}

private fun buildDefaultEntries(
    defaultEnabled: Set<String>,
    infoMap: Map<String, ReadMenuButtonInfo>,
    subtitleMap: Map<String, String>,
): List<ConfigListEntry> = ReadMenuActionIds.mapNotNull { id ->
    val info = infoMap[id] ?: return@mapNotNull null
    ConfigListEntry(
        id = id,
        enabled = id in defaultEnabled,
        icon = info.icon,
        label = info.label,
        subtitle = subtitleMap[id],
    )
}
