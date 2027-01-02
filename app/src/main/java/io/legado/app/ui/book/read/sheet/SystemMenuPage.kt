package io.legado.app.ui.book.read.sheet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.constant.ReadMenuBlurMode
import io.legado.app.constant.ReadMenuBlurStyle
import io.legado.app.data.repository.ReadPreferences
import io.legado.app.ui.book.read.ConfigUpdate
import io.legado.app.ui.book.read.ReadBookButtonConfigItem
import io.legado.app.ui.book.read.ReadBookIntent
import io.legado.app.ui.book.read.ReadBookSheet
import io.legado.app.ui.book.read.ReadBookStyleConfig
import io.legado.app.ui.widget.components.SectionTitle
import io.legado.app.ui.widget.components.dialog.ColorPickerSheet
import io.legado.app.ui.widget.components.pager.pagerHeight
import io.legado.app.ui.widget.components.pager.rememberPagerAnimatedHeight
import io.legado.app.ui.widget.components.pager.rememberPagerFlingPassThroughConnection
import io.legado.app.ui.widget.components.settingItem.TinyClearColorModeSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyClickableSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyColorModeSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyDropdownSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySegmentedSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySettingItem
import io.legado.app.ui.widget.components.settingItem.TinySliderSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySwitchSettingItem
import io.legado.app.ui.widget.components.tabRow.CardTabRow
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonObject
import kotlinx.coroutines.launch

private const val COLOR_BG = 5
private const val COLOR_MENU_ACCENT = 6
private const val COLOR_MENU_CONTAINER = 7
private const val COLOR_BG_NIGHT = 8
private const val COLOR_MENU_ACCENT_NIGHT = 9
private const val COLOR_MENU_CONTAINER_NIGHT = 10
private const val COLOR_BORDER = 11
private const val COLOR_BORDER_NIGHT = 12
private const val COLOR_BLUR_TINT = 13
private const val COLOR_BLUR_TINT_NIGHT = 14
private const val COLOR_MENU_TEXT = 15
private const val COLOR_MENU_TEXT_NIGHT = 16

@Composable
internal fun SystemMenuPage(
    preferences: ReadPreferences,
    styleConfig: ReadBookStyleConfig,
    customIcons: Map<String, String>,
    bottomBarButtons: List<ReadBookButtonConfigItem>,
    initialTab: Int = 0,
    initialAdvancedAppearance: Boolean = false,
    modifier: Modifier = Modifier,
    onIntent: (ReadBookIntent) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val safeInitialTab = initialTab.coerceIn(0, 1)
    val pagerState = rememberPagerState(initialPage = safeInitialTab, pageCount = { 2 })
    var selectedTab by remember { mutableIntStateOf(safeInitialTab) }
    var clickScrollCount by remember { mutableIntStateOf(0) }
    val childPagerNestedScrollConnection = rememberPagerFlingPassThroughConnection(
        state = pagerState,
        orientation = Orientation.Horizontal,
    )

    val pageHeights = remember { mutableStateMapOf<Int, Int>() }
    val animatedHeight by rememberPagerAnimatedHeight(pagerState, pageHeights)

    var showColorPicker by remember { mutableStateOf(false) }
    var colorPickerId by remember { mutableIntStateOf(0) }
    var colorPickerInitial by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (clickScrollCount == 0) {
                selectedTab = page
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        val tabTitles = listOf(
            stringResource(R.string.read_menu_appearance),
            stringResource(R.string.read_menu_layout),
        )
        CardTabRow(
            tabTitles = tabTitles,
            selectedTabIndex = selectedTab,
            onTabSelected = { index ->
                selectedTab = index
                clickScrollCount++
                scope.launch {
                    try {
                        pagerState.animateScrollToPage(
                            page = index,
                            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                        )
                    } finally {
                        clickScrollCount = (clickScrollCount - 1).coerceAtLeast(0)
                    }
                }
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )

        HorizontalPager(
            state = pagerState,
            verticalAlignment = Alignment.Top,
            pageNestedScrollConnection = childPagerNestedScrollConnection,
            modifier = Modifier
                .weight(1f, fill = false)
                .clipToBounds()
                .pagerHeight(animatedHeight),
        ) { page ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        pageHeights[page] = size.height
                    }
            ) {
                when (page) {
                    0 -> MenuAppearanceTab(
                        preferences = preferences,
                        styleConfig = styleConfig,
                        onIntent = onIntent,
                        initialAdvancedExpanded = initialAdvancedAppearance,
                        onShowColorPicker = { id, initial ->
                            colorPickerId = id
                            colorPickerInitial = initial
                            showColorPicker = true
                        },
                    )

                    1 -> MenuLayoutTab(
                        preferences = preferences,
                        customIcons = customIcons,
                        onIntent = onIntent,
                        onShowIconSheet = {
                            onIntent(ReadBookIntent.ShowSheet(ReadBookSheet.ToolButtonConfig))
                        },
                    )
                }
            }
        }
    }

    ColorPickerSheet(
        show = showColorPicker,
        initialColor = colorPickerInitial,
        onDismissRequest = { showColorPicker = false },
        onColorSelected = { color ->
            when (colorPickerId) {
                COLOR_BG -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBgColor(color)))
                COLOR_MENU_ACCENT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuAccentColor(color)))
                COLOR_MENU_CONTAINER -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuContainerColor(color)))
                COLOR_BG_NIGHT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBgColorNight(color)))
                COLOR_MENU_ACCENT_NIGHT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuAccentColorNight(color)))
                COLOR_MENU_CONTAINER_NIGHT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuContainerColorNight(color)))
                COLOR_BORDER -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BorderColor(color)))
                COLOR_BORDER_NIGHT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BorderColorNight(color)))
                COLOR_BLUR_TINT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBlurColor(color)))
                COLOR_BLUR_TINT_NIGHT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBlurColorNight(color)))
                COLOR_MENU_TEXT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuTextColor(color)))
                COLOR_MENU_TEXT_NIGHT -> onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuTextColorNight(color)))
            }
            showColorPicker = false
        },
    )
}

// ========== Tab 0: Appearance ==========

@Composable
private fun MenuAppearanceTab(
    preferences: ReadPreferences,
    styleConfig: ReadBookStyleConfig,
    onIntent: (ReadBookIntent) -> Unit,
    onShowColorPicker: (Int, Int) -> Unit,
    initialAdvancedExpanded: Boolean = false,
) {
    val bottomMode = preferences.readBarStyle
    val colorMode = preferences.readMenuColorMode.coerceIn(0, 1)
    val dayMenuBgColor = preferences.readMenuBgColor
        .takeIf { it != 0 }
        ?: styleConfig.menuBgColorDay
    val nightMenuBgColor = preferences.readMenuBgColorNight
        .takeIf { it != 0 }
        ?: styleConfig.menuBgColorNight
    val dayMenuAccentColor = preferences.readMenuAccentColor
        .takeIf { it != 0 }
        ?: styleConfig.menuAccentColorDay
    val nightMenuAccentColor = preferences.readMenuAccentColorNight
        .takeIf { it != 0 }
        ?: styleConfig.menuAccentColorNight
    val dayMenuContainerColor = preferences.readMenuContainerColor
        .takeIf { it != 0 }
        ?: dayMenuBgColor
    val nightMenuContainerColor = preferences.readMenuContainerColorNight
        .takeIf { it != 0 }
        ?: nightMenuBgColor
    var advancedExpanded by rememberSaveable { mutableStateOf(initialAdvancedExpanded) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        TinySegmentedSettingItem(
            title = stringResource(R.string.tool_bar_style),
            selectedValue = bottomMode.toString(),
            displayEntries = arrayOf(
                stringResource(R.string.flow_sys),
                stringResource(R.string.follow_read_background),
                stringResource(R.string.custom),
            ),
            entryValues = arrayOf("0", "1", "2"),
            onValueChange = {
                onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ReadBarStyle(it.toInt())))
            },
        )

        val showPaletteStyle = bottomMode == 1 || (bottomMode == 2 && colorMode == 0)
        AnimatedVisibility(visible = showPaletteStyle) {
            val paletteEntries = stringArrayResource(R.array.paletteStyle)
            val paletteValues = stringArrayResource(R.array.paletteStyle_value)
            val allEntries = arrayOf(stringResource(R.string.flow_sys)) + paletteEntries
            val allValues = arrayOf("") + paletteValues
            TinyDropdownSettingItem(
                title = stringResource(R.string.palette_style),
                selectedValue = preferences.readMenuPaletteStyle,
                displayEntries = allEntries,
                entryValues = allValues,
                onValueChange = {
                    onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuPaletteStyle(it)))
                },
            )
        }

        AnimatedVisibility(visible = bottomMode == 2) {
            Column {
                TinySegmentedSettingItem(
                    title = stringResource(R.string.read_menu_color_source),
                    selectedValue = colorMode.toString(),
                    displayEntries = arrayOf(
                        stringResource(R.string.seed_color),
                        stringResource(R.string.custom_theme_colors),
                    ),
                    entryValues = arrayOf("0", "1"),
                    onValueChange = {
                        onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuColorMode(it.toInt())))
                    },
                )

                AnimatedVisibility(visible = colorMode == 0) {
                    TinyColorModeSettingItem(
                        title = stringResource(R.string.seed_color),
                        description = stringResource(R.string.seed_color_summary),
                        dayColor = dayMenuAccentColor,
                        nightColor = nightMenuAccentColor,
                        enabled = true,
                        onClickColor = { isNight ->
                            if (isNight) {
                                onShowColorPicker(COLOR_MENU_ACCENT_NIGHT, nightMenuAccentColor)
                            } else {
                                onShowColorPicker(COLOR_MENU_ACCENT, dayMenuAccentColor)
                            }
                        },
                    )
                }

                AnimatedVisibility(visible = colorMode == 1) {
                    Column {
                        TinyColorModeSettingItem(
                            title = stringResource(R.string.background_color),
                            description = stringResource(R.string.read_menu_bg_color_summary),
                            dayColor = dayMenuBgColor,
                            nightColor = nightMenuBgColor,
                            enabled = true,
                            onClickColor = { isNight ->
                                if (isNight) {
                                    onShowColorPicker(COLOR_BG_NIGHT, nightMenuBgColor)
                                } else {
                                    onShowColorPicker(COLOR_BG, dayMenuBgColor)
                                }
                            },
                        )
                        TinyColorModeSettingItem(
                            title = stringResource(R.string.container_background_color),
                            description = stringResource(R.string.read_menu_container_color_summary),
                            dayColor = dayMenuContainerColor,
                            nightColor = nightMenuContainerColor,
                            enabled = true,
                            onClickColor = { isNight ->
                                if (isNight) {
                                    onShowColorPicker(COLOR_MENU_CONTAINER_NIGHT, nightMenuContainerColor)
                                } else {
                                    onShowColorPicker(COLOR_MENU_CONTAINER, dayMenuContainerColor)
                                }
                            },
                        )
                        TinyColorModeSettingItem(
                            title = stringResource(R.string.accent),
                            description = stringResource(R.string.read_menu_accent_color_summary),
                            dayColor = dayMenuAccentColor,
                            nightColor = nightMenuAccentColor,
                            enabled = true,
                            onClickColor = { isNight ->
                                if (isNight) {
                                    onShowColorPicker(COLOR_MENU_ACCENT_NIGHT, nightMenuAccentColor)
                                } else {
                                    onShowColorPicker(COLOR_MENU_ACCENT, dayMenuAccentColor)
                                }
                            },
                        )
                    }
                }
            }
        }

        TinySettingItem(
            title = stringResource(R.string.read_menu_advanced_appearance),
            description = stringResource(R.string.read_menu_advanced_appearance_summary),
            expanded = advancedExpanded,
            onExpandChange = { advancedExpanded = it },
            expandContent = {
                TinySliderSettingItem(
                    title = stringResource(R.string.read_menu_corner_radius),
                    value = preferences.readMenuBottomCornerRadius.toFloat(),
                    valueRange = 0f..32f,
                    steps = 31,
                    onValueChange = {
                        onIntent(
                            ReadBookIntent.UpdateConfig(
                                ConfigUpdate.MenuBottomCornerRadius(it.toInt())
                            )
                        )
                    },
                )

                val borderEnabled = preferences.readMenuBorderWidth > 0
                TinySwitchSettingItem(
                    title = stringResource(R.string.read_menu_border),
                    checked = borderEnabled,
                    onCheckedChange = {
                        onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BorderWidth(if (it) 1 else 0)))
                    },
                )
                AnimatedVisibility(visible = borderEnabled) {
                    Column {
                        TinySliderSettingItem(
                            title = stringResource(R.string.read_menu_border_width),
                            value = preferences.readMenuBorderWidth.coerceIn(1, 4).toFloat(),
                            valueRange = 1f..4f,
                            onValueChange = {
                                onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BorderWidth(it.toInt())))
                            },
                        )
                        TinyClearColorModeSettingItem(
                            title = stringResource(R.string.read_menu_border_color),
                            dayColor = preferences.readMenuBorderColor,
                            nightColor = preferences.readMenuBorderColorNight,
                            onClearColor = { isNight ->
                                if (isNight) {
                                    onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BorderColorNight(0)))
                                } else {
                                    onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BorderColor(0)))
                                }
                            },
                            onClickColor = { isNight ->
                                if (isNight) {
                                    onShowColorPicker(COLOR_BORDER_NIGHT, preferences.readMenuBorderColorNight)
                                } else {
                                    onShowColorPicker(COLOR_BORDER, preferences.readMenuBorderColor)
                                }
                            },
                        )
                    }
                }

                TinySliderSettingItem(
                    title = stringResource(R.string.read_menu_blur_radius),
                    value = preferences.readMenuBlurRadius.toFloat(),
                    valueRange = 0f..32f,
                    steps = 31,
                    description = stringResource(R.string.read_menu_blur_radius_summary),
                    onValueChange = {
                        onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBlurRadius(it.toInt())))
                    },
                )
                TinySliderSettingItem(
                    title = stringResource(R.string.read_menu_blur_alpha),
                    value = preferences.readMenuBlurAlpha.toFloat(),
                    valueRange = 0f..100f,
                    steps = 99,
                    onValueChange = {
                        onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBlurAlpha(it.toInt())))
                    },
                )
                TinyClearColorModeSettingItem(
                    title = stringResource(R.string.read_menu_text_color),
                    description = stringResource(R.string.read_menu_text_color_summary),
                    dayColor = preferences.readMenuTextColor,
                    nightColor = preferences.readMenuTextColorNight,
                    onClearColor = { isNight ->
                        onIntent(
                            ReadBookIntent.UpdateConfig(
                                if (isNight) ConfigUpdate.MenuTextColorNight(0)
                                else ConfigUpdate.MenuTextColor(0)
                            )
                        )
                    },
                    onClickColor = { isNight ->
                        if (isNight) {
                            onShowColorPicker(COLOR_MENU_TEXT_NIGHT, preferences.readMenuTextColorNight)
                        } else {
                            onShowColorPicker(COLOR_MENU_TEXT, preferences.readMenuTextColor)
                        }
                    },
                )
                TinyColorModeSettingItem(
                    title = stringResource(R.string.read_menu_blur_color),
                    dayColor = preferences.readMenuBlurColor,
                    nightColor = preferences.readMenuBlurColorNight,
                    onClickColor = { isNight ->
                        if (isNight) {
                            onShowColorPicker(COLOR_BLUR_TINT_NIGHT, preferences.readMenuBlurColorNight)
                        } else {
                            onShowColorPicker(COLOR_BLUR_TINT, preferences.readMenuBlurColor)
                        }
                    },
                )
            },
        )
    }
}

// ========== Tab 1: Layout ==========

@Composable
private fun MenuLayoutTab(
    preferences: ReadPreferences,
    customIcons: Map<String, String>,
    onIntent: (ReadBookIntent) -> Unit,
    onShowIconSheet: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        SectionTitle(stringResource(R.string.title_bar_layout))
        TopBarLayoutSection(preferences = preferences, onIntent = onIntent)

        SectionTitle(stringResource(R.string.show_title_bar_icons))
        FloatingIconLayoutSection(preferences = preferences, onIntent = onIntent)

        SectionTitle(stringResource(R.string.read_menu_bottom_bar_layout))
        BottomBarLayoutSection(
            preferences = preferences,
            customIcons = customIcons,
            onIntent = onIntent,
            onShowIconSheet = onShowIconSheet,
        )
    }
}

@Composable
private fun TopBarLayoutSection(
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
) {
    val topBarBlurEnabled = preferences.readMenuTopBarBlurMode == ReadMenuBlurMode.Haze
    val titleBarModeEntries = stringArrayResource(R.array.title_bar_mode)
    val titleBarModeValues = stringArrayResource(R.array.title_bar_mode_value)

    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_top_bar_title_capsule),
        checked = preferences.readMenuTopBarTitleCapsule,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuTopBarTitleCapsule(it)))
        },
    )
    AnimatedVisibility(visible = !preferences.readMenuTopBarTitleCapsule) {
        TinyDropdownSettingItem(
            title = stringResource(R.string.title_bar_mode),
            selectedValue = preferences.titleBarMode,
            displayEntries = titleBarModeEntries,
            entryValues = titleBarModeValues,
            onValueChange = { value ->
                onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.TitleBarMode(value)))
            },
        )
    }
    TinyClickableSettingItem(
        title = stringResource(R.string.title_bar_action_buttons),
        onClick = {
            onIntent(ReadBookIntent.ShowSheet(ReadBookSheet.TitleBarActionConfig))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.title_bar_compact),
        checked = preferences.titleBarCompact,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.TitleBarCompact(it)))
        },
    )
    TinySegmentedSettingItem(
        title = stringResource(R.string.read_menu_icon_container_style),
        selectedValue = preferences.titleBarIconStyle.toString(),
        displayEntries = iconContainerStyleEntries(),
        entryValues = iconContainerStyleValues(),
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.TitleBarIconStyle(it.toInt())))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_bar_blur),
        checked = topBarBlurEnabled,
        onCheckedChange = {
            onIntent(
                ReadBookIntent.UpdateConfig(
                    ConfigUpdate.MenuTopBarBlurSelection(
                        mode = if (it) ReadMenuBlurMode.Haze else ReadMenuBlurMode.None,
                        style = preferences.readMenuTopBarBlurStyle,
                    )
                )
            )
        },
    )
    AnimatedVisibility(visible = topBarBlurEnabled) {
        TinySegmentedSettingItem(
            title = stringResource(R.string.read_menu_bar_blur_style),
            selectedValue = preferences.readMenuTopBarBlurStyle.toString(),
            displayEntries = blurStyleEntries(),
            entryValues = blurStyleValues(),
            onValueChange = {
                onIntent(
                    ReadBookIntent.UpdateConfig(
                        ConfigUpdate.MenuTopBarBlurSelection(
                            mode = preferences.readMenuTopBarBlurMode,
                            style = it.toInt(),
                        )
                    )
                )
            },
        )
    }
    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_bar_liquid_glass_buttons),
        description = stringResource(R.string.read_menu_top_bar_liquid_glass_buttons_summary),
        checked = preferences.readMenuTopBarLiquidGlassButtons,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuTopBarLiquidGlassButtons(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_top_bar_merge_buttons),
        description = stringResource(R.string.read_menu_top_bar_merge_buttons_summary),
        checked = preferences.readMenuTopBarMergeButtons,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuTopBarMergeButtons(it)))
        },
    )
}

@Composable
private fun FloatingIconLayoutSection(
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
) {
    TinySwitchSettingItem(
        title = stringResource(R.string.show_title_bar_icons),
        checked = preferences.showTitleBarIcons,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ShowTitleBarIcons(it)))
        },
    )
    AnimatedVisibility(visible = preferences.showTitleBarIcons) {
        Column {
            TinyClickableSettingItem(
                title = stringResource(R.string.title_bar_icons),
                onClick = {
                    onIntent(ReadBookIntent.ShowSheet(ReadBookSheet.FloatingBarIconConfig))
                },
            )
            TinySegmentedSettingItem(
                title = stringResource(R.string.title_bar_icon_position),
                selectedValue = preferences.titleBarIconPosition.toString(),
                displayEntries = arrayOf(
                    stringResource(R.string.position_top_start),
                    stringResource(R.string.position_top_end),
                    stringResource(R.string.position_bottom_start),
                    stringResource(R.string.position_bottom_end),
                ),
                entryValues = arrayOf("0", "1", "2", "3"),
                onValueChange = {
                    onIntent(
                        ReadBookIntent.UpdateConfig(
                            ConfigUpdate.TitleBarIconPosition(it.toInt())
                        )
                    )
                },
            )
            TinySwitchSettingItem(
                title = stringResource(R.string.read_menu_bar_liquid_glass_buttons),
                checked = preferences.readMenuFloatingIconLiquidGlass,
                onCheckedChange = {
                    onIntent(
                        ReadBookIntent.UpdateConfig(
                            ConfigUpdate.MenuFloatingIconLiquidGlass(it)
                        )
                    )
                },
            )
        }
    }
}

@Composable
private fun BottomBarLayoutSection(
    preferences: ReadPreferences,
    customIcons: Map<String, String>,
    onIntent: (ReadBookIntent) -> Unit,
    onShowIconSheet: () -> Unit,
) {
    val floatingBottomBar = preferences.readMenuFloatingBottomBar
    val bottomBarBlurMode = if (
        !floatingBottomBar &&
        preferences.readMenuBottomBarBlurMode == ReadMenuBlurMode.LiquidGlass
    ) {
        ReadMenuBlurMode.Haze
    } else {
        preferences.readMenuBottomBarBlurMode
    }
    val readSliderModeEntries = stringArrayResource(R.array.read_slider_mode)
    val readSliderModeValues = stringArrayResource(R.array.read_slider_mode_value)

    TinySegmentedSettingItem(
        title = stringResource(R.string.read_slider_mode),
        selectedValue = preferences.readSliderMode,
        displayEntries = readSliderModeEntries,
        entryValues = readSliderModeValues,
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ReadSliderMode(it)))
        },
    )

    SectionTitle(stringResource(R.string.read_menu_icon_style))

    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_show_icon_text),
        checked = preferences.readMenuIconShowText,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuIconShowText(it)))
        },
    )
    TinySegmentedSettingItem(
        title = stringResource(R.string.read_menu_icon_container_style),
        selectedValue = preferences.readMenuIconStyle.toString(),
        displayEntries = iconContainerStyleEntries(),
        entryValues = iconContainerStyleValues(),
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuIconStyle(it.toInt())))
        },
    )
    TinySliderSettingItem(
        title = stringResource(R.string.read_menu_icons_per_row),
        value = preferences.readMenuIconItemsPerRow.toFloat(),
        valueRange = 2f..8f,
        steps = 5,
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuIconItemsPerRow(it.toInt())))
        },
    )
    TinySegmentedSettingItem(
        title = stringResource(R.string.read_menu_icon_row_count),
        selectedValue = preferences.readMenuIconRowCount.toString(),
        displayEntries = arrayOf(
            stringResource(R.string.read_menu_icon_rows_one),
            stringResource(R.string.read_menu_icon_rows_two),
        ),
        entryValues = arrayOf("1", "2"),
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuIconRowCount(it.toInt())))
        },
    )
    TinyClickableSettingItem(
        title = stringResource(R.string.config_btn),
        description = if (customIcons.isEmpty()) {
            stringResource(R.string.read_menu_custom_icons_none)
        } else {
            stringResource(R.string.read_menu_custom_icons_count, customIcons.size)
        },
        onClick = onShowIconSheet,
    )

    SectionTitle(stringResource(R.string.read_menu_bottom_bar_layout))

    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_floating_bottom_bar),
        checked = floatingBottomBar,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.FloatingBottomBar(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_bar_blur),
        checked = bottomBarBlurMode != ReadMenuBlurMode.None,
        onCheckedChange = {
            onIntent(
                ReadBookIntent.UpdateConfig(
                    ConfigUpdate.MenuBottomBarBlurMode(
                        if (it) ReadMenuBlurMode.Haze else ReadMenuBlurMode.None
                    )
                )
            )
        },
    )
    AnimatedVisibility(visible = bottomBarBlurMode != ReadMenuBlurMode.None && !floatingBottomBar) {
        TinySegmentedSettingItem(
            title = stringResource(R.string.read_menu_bar_blur_style),
            selectedValue = preferences.readMenuBottomBarBlurStyle.toString(),
            displayEntries = blurStyleEntries(),
            entryValues = blurStyleValues(),
            onValueChange = {
                onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBottomBarBlurStyle(it.toInt())))
            },
        )
    }
    AnimatedVisibility(visible = floatingBottomBar) {
        TinySwitchSettingItem(
            title = stringResource(R.string.read_menu_bar_liquid_glass),
            description = stringResource(R.string.read_menu_bar_liquid_glass_summary),
            checked = preferences.readMenuBottomBarBlurMode == ReadMenuBlurMode.LiquidGlass,
            onCheckedChange = {
                onIntent(
                    ReadBookIntent.UpdateConfig(
                        ConfigUpdate.MenuBottomBarBlurMode(
                            if (it) {
                                ReadMenuBlurMode.LiquidGlass
                            } else if (bottomBarBlurMode != ReadMenuBlurMode.None) {
                                ReadMenuBlurMode.Haze
                            } else {
                                ReadMenuBlurMode.None
                            }
                        )
                    )
                )
            },
        )
    }
    TinySwitchSettingItem(
        title = stringResource(R.string.read_menu_bar_liquid_glass_buttons),
        description = stringResource(R.string.read_menu_bottom_bar_liquid_glass_buttons_summary),
        checked = preferences.readMenuBottomBarLiquidGlassButtons,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuBottomBarLiquidGlassButtons(it)))
        },
    )
}

@Composable
private fun iconContainerStyleEntries(): Array<String> = arrayOf(
    stringResource(R.string.read_menu_icon_style_plain),
    stringResource(R.string.read_menu_icon_style_tonal),
    stringResource(R.string.read_menu_icon_style_outlined),
)

private fun iconContainerStyleValues(): Array<String> = arrayOf("0", "1", "2")

@Composable
private fun blurStyleEntries(): Array<String> = arrayOf(
    stringResource(R.string.read_menu_blur_style_solid),
    stringResource(R.string.read_menu_blur_style_progressive),
)

private fun blurStyleValues(): Array<String> = arrayOf(
    ReadMenuBlurStyle.Solid.toString(),
    ReadMenuBlurStyle.Progressive.toString(),
)

private fun countCustomIcons(value: String): Int {
    if (value.isBlank()) return 0
    return GSON.fromJsonObject<Map<String, String>>(value)
        .getOrNull()
        ?.count { it.value.isNotBlank() }
        ?: 0
}
