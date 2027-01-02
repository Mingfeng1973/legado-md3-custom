package io.legado.app.ui.book.read.sheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.data.repository.ReadPreferences
import io.legado.app.domain.model.settings.ReadSettings
import io.legado.app.feature.settings.reading.ReadSettingSection
import io.legado.app.feature.reader.core.model.ReaderBookmarkBadgePosition
import io.legado.app.ui.book.read.ConfigUpdate
import io.legado.app.ui.book.read.ReadBookIntent
import io.legado.app.ui.book.read.ReadBookSheet
import io.legado.app.ui.widget.components.SectionTitle
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.settingItem.TinyClickableSettingItem
import io.legado.app.ui.widget.components.settingItem.TinyDropdownSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySliderSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySwitchSettingItem
import io.legado.app.ui.widget.components.tabRow.CardTabRow
import kotlin.math.roundToInt

@Composable
fun MoreConfigSheet(
    show: Boolean,
    initialTab: Int = 0,
    onDismissRequest: () -> Unit,
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
    onOpenAllReadSettings: () -> Unit,
    onOpenClickRegionalConfig: () -> Unit,
    onOpenPageKeyConfig: () -> Unit,
    onOpenTextSelectMenuConfig: () -> Unit,
    onPickBookmarkBadgeImage: () -> Unit,
    onResetBookmarkBadge: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val scrollState = rememberScrollState()
    val tabTitles = ReadSettingSection.entries.map { stringResource(it.titleRes) }
    LaunchedEffect(selectedTab) { scrollState.scrollTo(0) }

    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.read_settings_center),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            TinyClickableSettingItem(
                title = stringResource(R.string.read_settings_all_entry),
                description = stringResource(R.string.read_settings_all_summary),
                imageVector = Icons.Default.Tune,
                modifier = Modifier.padding(horizontal = 16.dp),
                onClick = onOpenAllReadSettings,
            )
            CardTabRow(
                tabTitles = tabTitles,
                selectedTabIndex = selectedTab,
                onTabSelected = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                scrollable = true,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp),
            ) {
                when (selectedTab) {
                    0 -> DisplayTab(
                        preferences = preferences,
                        onIntent = onIntent,
                    )
                    1 -> PageGestureTab(
                        preferences = preferences,
                        onIntent = onIntent,
                        onOpenEyeProtectionConfig = {
                            onIntent(ReadBookIntent.ShowSheet(ReadBookSheet.EyeProtection))
                        },
                        onOpenClickRegionalConfig = onOpenClickRegionalConfig,
                        onOpenPageKeyConfig = onOpenPageKeyConfig,
                        onPickBookmarkBadgeImage = onPickBookmarkBadgeImage,
                        onResetBookmarkBadge = onResetBookmarkBadge,
                    )
                    2 -> ReadingAidsTab(
                        preferences = preferences,
                        onIntent = onIntent,
                        onOpenTextSelectMenuConfig = onOpenTextSelectMenuConfig,
                    )
                    else -> MenuInterfaceTab(preferences = preferences, onIntent = onIntent)
                }
            }
        }
    }
}

@Composable
private fun DisplayTab(
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
) {
    val screenDirectionEntries = stringArrayResource(R.array.screen_direction_title)
    val screenDirectionValues = stringArrayResource(R.array.screen_direction_value)
    val keepLightEntries = stringArrayResource(R.array.screen_time_out)
    val keepLightValues = stringArrayResource(R.array.screen_time_out_value)
    val heightOptions = ReadSettings.paragraphCommentHeightOptions

    TinyDropdownSettingItem(
        title = stringResource(R.string.screen_direction),
        selectedValue = preferences.screenOrientation,
        displayEntries = screenDirectionEntries,
        entryValues = screenDirectionValues,
        onValueChange = { onIntent(ReadBookIntent.SetOrientation(it)) },
    )
    TinyDropdownSettingItem(
        title = stringResource(R.string.keep_light),
        selectedValue = preferences.keepLight,
        displayEntries = keepLightEntries,
        entryValues = keepLightValues,
        onValueChange = { onIntent(ReadBookIntent.KeepLightChanged(it)) },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.pt_hide_status_bar),
        description = stringResource(R.string.read_hide_status_bar_summary),
        checked = preferences.hideStatusBar,
        onCheckedChange = { onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.HideStatusBar(it))) },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.pt_hide_navigation_bar),
        description = stringResource(R.string.read_hide_navigation_bar_summary),
        checked = preferences.hideNavigationBar,
        onCheckedChange = { onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.HideNavigationBar(it))) },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.padding_display_cutouts),
        checked = preferences.paddingDisplayCutouts,
        onCheckedChange = { onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.PaddingDisplayCutouts(it))) },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.read_body_to_lh),
        checked = preferences.readBodyToLh,
        onCheckedChange = { onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ReadBodyToLh(it))) },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.adapt_special_style),
        checked = preferences.adaptSpecialStyle,
        onCheckedChange = { onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.AdaptSpecialStyle(it))) },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.use_zh_layout),
        checked = preferences.useZhLayout,
        onCheckedChange = { onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.UseZhLayout(it))) },
    )
    TinyDropdownSettingItem(
        title = stringResource(R.string.paragraph_comment_height),
        selectedValue = preferences.paragraphCommentHeightPercent.toString(),
        displayEntries = heightOptions.map { percent ->
            if (percent == 0) {
                stringResource(R.string.paragraph_comment_height_follow_source)
            } else {
                stringResource(R.string.paragraph_comment_height_percent, percent)
            }
        }.toTypedArray(),
        entryValues = heightOptions.map(Int::toString).toTypedArray(),
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ParagraphCommentHeight(it.toInt())))
        },
    )
}

@Composable
private fun PageGestureTab(
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
    onOpenEyeProtectionConfig: () -> Unit,
    onOpenClickRegionalConfig: () -> Unit,
    onOpenPageKeyConfig: () -> Unit,
    onPickBookmarkBadgeImage: () -> Unit,
    onResetBookmarkBadge: () -> Unit,
) {
    val doublePageEntries = stringArrayResource(R.array.double_page_title)
    val doublePageValues = stringArrayResource(R.array.double_page_value)
    val progressBarEntries = stringArrayResource(R.array.progress_bar_behavior_title)
    val progressBarValues = stringArrayResource(R.array.progress_bar_behavior_value)
    val badgePositionEntries = stringArrayResource(R.array.bookmark_badge_position_title)
    val badgePositionValues = stringArrayResource(R.array.bookmark_badge_position_value)
    val clickImageWayEntries = stringArrayResource(R.array.click_image_way_title)
    val clickImageWayValues = stringArrayResource(R.array.click_image_way_value)
    var badgeOffsetXDraft by remember(preferences.bookmarkBadgeOffsetX) {
        mutableFloatStateOf(preferences.bookmarkBadgeOffsetX.toFloat())
    }
    var badgeOffsetYDraft by remember(preferences.bookmarkBadgeOffsetY) {
        mutableFloatStateOf(preferences.bookmarkBadgeOffsetY.toFloat())
    }

    SectionTitle(stringResource(R.string.read_brightness_section))
    TinySwitchSettingItem(
        title = stringResource(R.string.read_brightness_edge_gesture_title),
        description = stringResource(R.string.edge_brightness_gesture_summary),
        checked = preferences.edgeBrightnessGesture,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.EdgeBrightnessGesture(it)))
        },
    )
    TinyDropdownSettingItem(
        title = stringResource(R.string.show_brightness_view),
        selectedValue = preferences.showBrightnessView,
        displayEntries = stringArrayResource(R.array.brightness_bar_mode_title),
        entryValues = stringArrayResource(R.array.brightness_bar_mode_value),
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ShowBrightnessView(it)))
        },
    )
    if (preferences.showBrightnessView == "2") {
        TinyDropdownSettingItem(
            title = stringResource(R.string.brightness_bar_position),
            selectedValue = preferences.brightnessVwPos,
            displayEntries = stringArrayResource(R.array.brightness_bar_position_title),
            entryValues = stringArrayResource(R.array.brightness_bar_position_value),
            onValueChange = {
                onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BrightnessVwPos(it)))
            },
        )
    }
    TinyClickableSettingItem(
        title = stringResource(R.string.eye_protection),
        description = stringResource(R.string.read_brightness_eye_protection_summary),
        onClick = onOpenEyeProtectionConfig,
    )

    SectionTitle(stringResource(R.string.page_control))
    TinyDropdownSettingItem(
        title = stringResource(R.string.double_page_horizontal),
        selectedValue = preferences.doubleHorizontalPage,
        displayEntries = doublePageEntries,
        entryValues = doublePageValues,
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.DoubleHorizontalPage(it)))
        },
    )
    TinyDropdownSettingItem(
        title = stringResource(R.string.progress_bar_behavior),
        selectedValue = preferences.progressBarBehavior,
        displayEntries = progressBarEntries,
        entryValues = progressBarValues,
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ProgressBarBehavior(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.mouse_wheel_page),
        checked = preferences.mouseWheelPage,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MouseWheelPage(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.volume_key_page),
        checked = preferences.volumeKeyPage,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.VolumeKeyPage(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.volume_key_page_on_play),
        checked = preferences.volumeKeyPageOnPlay,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.VolumeKeyPageOnPlay(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.key_page_on_long_press),
        checked = preferences.keyPageOnLongPress,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.KeyPageOnLongPress(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.swipe_to_add_bookmark),
        checked = preferences.swipeToAddBookmark,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.SwipeToAddBookmark(it)))
        },
    )
    TinyClickableSettingItem(
        title = stringResource(R.string.bookmark_badge),
        description = if (preferences.bookmarkBadgeImage.isBlank()) {
            stringResource(R.string.bookmark_badge_default)
        } else {
            stringResource(R.string.bookmark_badge_custom)
        },
        onClick = onPickBookmarkBadgeImage,
    )
    if (preferences.bookmarkBadgeImage.isNotBlank()) {
        TinyClickableSettingItem(
            title = stringResource(R.string.bookmark_badge_reset),
            onClick = onResetBookmarkBadge,
        )
    }
    TinyDropdownSettingItem(
        title = stringResource(R.string.bookmark_badge_position),
        selectedValue = preferences.bookmarkBadgePosition,
        displayEntries = badgePositionEntries,
        entryValues = badgePositionValues,
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BookmarkBadgePosition(it)))
        },
    )
    if (preferences.bookmarkBadgePosition == ReaderBookmarkBadgePosition.CUSTOM.preferenceValue) {
        val configuration = LocalConfiguration.current
        TinySliderSettingItem(
            title = stringResource(R.string.bookmark_badge_offset_x),
            description = stringResource(R.string.bookmark_badge_offset_origin),
            value = preferences.bookmarkBadgeOffsetX.toFloat(),
            valueRange = 0f..configuration.screenWidthDp.toFloat().coerceAtLeast(1f),
            valueFormat = { "${it.roundToInt()}dp" },
            onValueChange = { badgeOffsetXDraft = it },
            onValueChangeFinished = {
                onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BookmarkBadgeOffsetX(badgeOffsetXDraft.roundToInt())))
            },
        )
        TinySliderSettingItem(
            title = stringResource(R.string.bookmark_badge_offset_y),
            value = preferences.bookmarkBadgeOffsetY.toFloat(),
            valueRange = 0f..configuration.screenHeightDp.toFloat().coerceAtLeast(1f),
            valueFormat = { "${it.roundToInt()}dp" },
            onValueChange = { badgeOffsetYDraft = it },
            onValueChangeFinished = {
                onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BookmarkBadgeOffsetY(badgeOffsetYDraft.roundToInt())))
            },
        )
    }
    TinySliderSettingItem(
        title = stringResource(R.string.bookmark_badge_size),
        value = preferences.bookmarkBadgeSize.toFloat(),
        valueRange = 0f..50f,
        valueFormat = { "${it.roundToInt()}dp" },
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.BookmarkBadgeSize(it.roundToInt())))
        },
    )

    SectionTitle(stringResource(R.string.other))
    TinySwitchSettingItem(
        title = stringResource(R.string.enable_slider_vibrator),
        checked = preferences.sliderVibrator,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.SliderVibrator(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.enable_select_vibrator),
        checked = preferences.selectVibrator,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.SelectVibrator(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.no_anim_scroll_page),
        checked = preferences.noAnimScrollPage,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.NoAnimScrollPage(it)))
        },
    )
    TinyDropdownSettingItem(
        title = stringResource(R.string.click_image_way),
        selectedValue = preferences.clickImgWay,
        displayEntries = clickImageWayEntries,
        entryValues = clickImageWayValues,
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ClickImgWay(it)))
        },
    )
    TinyClickableSettingItem(
        title = stringResource(R.string.click_regional_config),
        onClick = onOpenClickRegionalConfig,
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.disable_return_key),
        checked = preferences.disableReturnKey,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.DisableReturnKey(it)))
        },
    )
    TinyClickableSettingItem(
        title = stringResource(R.string.custom_page_key),
        onClick = onOpenPageKeyConfig,
    )
}

@Composable
private fun ReadingAidsTab(
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
    onOpenTextSelectMenuConfig: () -> Unit,
) {
    TinySwitchSettingItem(
        title = stringResource(R.string.use_new_toc_sheet),
        checked = preferences.useNewTocSheet,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.UseNewTocSheet(it)))
        },
    )
    TinySliderSettingItem(
        title = stringResource(R.string.no_toc_split_length_title),
        description = stringResource(
            R.string.no_toc_split_length_summary,
            preferences.maxLengthWithNoToc
        ),
        value = preferences.maxLengthWithNoToc.toFloat(),
        valueRange = 3000f..100000f,
        stepSize = 100f,
        valueFormat = { it.roundToInt().toString() },
        onValueChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MaxLengthWithNoToc(it.roundToInt())))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.auto_change_source),
        checked = preferences.autoChangeSource,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.AutoChangeSource(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.read_change_all),
        description = stringResource(R.string.read_change_all_s),
        checked = preferences.defaultSourceChangeAll,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.DefaultSourceChangeAll(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.auto_switch_theme_reminder_title),
        description = stringResource(R.string.auto_switch_theme_reminder_desc),
        checked = preferences.autoSuggestDayNight,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.AutoSuggestDayNight(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.reading_anchor),
        description = stringResource(R.string.reading_anchor_summary),
        checked = preferences.readingAnchorEnabled,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ReadingAnchorEnabled(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.read_aloud_detach_reminder),
        description = stringResource(R.string.read_aloud_detach_reminder_summary),
        checked = preferences.readAloudDetachReminderEnabled,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ReadAloudDetachReminderEnabled(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.selectText),
        checked = preferences.selectText,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.SelectText(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.enable_optimize_render),
        checked = preferences.optimizeRender,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.OptimizeRender(it)))
        },
    )
    TinyClickableSettingItem(
        title = stringResource(R.string.edit_select_menu),
        onClick = onOpenTextSelectMenuConfig,
    )
}

@Composable
private fun MenuInterfaceTab(
    preferences: ReadPreferences,
    onIntent: (ReadBookIntent) -> Unit,
) {
    TinySwitchSettingItem(
        title = stringResource(R.string.show_read_title_addition),
        checked = preferences.showReadTitleAddition,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ShowReadTitleAddition(it)))
        },
    )
    TinySwitchSettingItem(
        title = stringResource(R.string.show_menu_icon),
        checked = preferences.showMenuIcon,
        onCheckedChange = {
            onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.ShowMenuIcon(it)))
        },
    )
}
