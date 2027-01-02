package io.legado.app.feature.settings.reading

import androidx.annotation.StringRes
import io.legado.app.R

/** Presentation metadata only: these IDs are independent of preference/storage keys. */
enum class ReadSettingSection(@param:StringRes val titleRes: Int) {
    Display(R.string.read_section_display),
    PageGesture(R.string.read_section_page_gesture),
    ReadingAids(R.string.read_section_aids),
    MenuInterface(R.string.read_section_menu_interface),
}

enum class ReadSetting(
    val id: String,
    @param:StringRes val titleRes: Int,
    val section: ReadSettingSection,
    @param:StringRes val descriptionRes: Int? = null,
    @param:StringRes val keywordsRes: Int? = null,
) {
    // 显示与排版
    Orientation("reading.orientation", R.string.screen_direction, ReadSettingSection.Display),
    KeepLight("reading.keep_light", R.string.keep_light, ReadSettingSection.Display),
    HideStatusBar("reading.hide_status_bar", R.string.pt_hide_status_bar, ReadSettingSection.Display,
        R.string.read_hide_status_bar_summary),
    HideNavigationBar("reading.hide_navigation_bar", R.string.pt_hide_navigation_bar, ReadSettingSection.Display,
        R.string.read_hide_navigation_bar_summary),
    DisplayCutouts("reading.display_cutouts", R.string.padding_display_cutouts, ReadSettingSection.Display),
    BodyToLineHeight("reading.body_line_height", R.string.read_body_to_lh, ReadSettingSection.Display),
    FullJustify("reading.full_justify", R.string.text_full_justify, ReadSettingSection.Display),
    BottomJustify("reading.bottom_justify", R.string.text_bottom_justify, ReadSettingSection.Display),
    SpecialStyle("reading.special_style", R.string.adapt_special_style, ReadSettingSection.Display),
    ChineseLayout("reading.chinese_layout", R.string.use_zh_layout, ReadSettingSection.Display),
    Underline("reading.underline", R.string.use_underline, ReadSettingSection.Display),

    // 翻页与手势
    EdgeBrightnessGesture("reading.edge_brightness", R.string.read_brightness_edge_gesture_title, ReadSettingSection.PageGesture,
        R.string.edge_brightness_gesture_summary,
        keywordsRes = R.string.settings_search_brightness_keywords),
    BrightnessMode("reading.brightness_mode", R.string.show_brightness_view, ReadSettingSection.PageGesture,
        keywordsRes = R.string.settings_search_brightness_keywords),
    BrightnessPosition("reading.brightness_position", R.string.brightness_bar_position, ReadSettingSection.PageGesture,
        R.string.settings_search_brightness_condition),
    EyeProtection("reading.eye_protection", R.string.eye_protection, ReadSettingSection.PageGesture,
        keywordsRes = R.string.settings_search_eye_keywords),
    SliderMode("reading.slider_mode", R.string.read_slider_mode, ReadSettingSection.PageGesture),
    DoublePage("reading.double_page", R.string.double_page_horizontal, ReadSettingSection.PageGesture),
    ProgressBar("reading.progress_bar", R.string.progress_bar_behavior, ReadSettingSection.PageGesture),
    MouseWheel("reading.mouse_wheel", R.string.mouse_wheel_page, ReadSettingSection.PageGesture),
    VolumeKeys("reading.volume_keys", R.string.volume_key_page, ReadSettingSection.PageGesture,
        keywordsRes = R.string.settings_search_volume_keywords),
    VolumeKeysWhilePlaying("reading.volume_keys_playing", R.string.volume_key_page_on_play, ReadSettingSection.PageGesture),
    LongPressKeys("reading.long_press_keys", R.string.key_page_on_long_press, ReadSettingSection.PageGesture),
    TouchSlop("reading.touch_slop", R.string.page_touch_slop_title, ReadSettingSection.PageGesture),
    SliderVibration("reading.slider_vibration", R.string.enable_slider_vibrator, ReadSettingSection.PageGesture),
    SelectionVibration("reading.selection_vibration", R.string.enable_select_vibrator, ReadSettingSection.PageGesture),
    SelectText("reading.select_text", R.string.selectText, ReadSettingSection.PageGesture),
    ScrollAnimation("reading.scroll_animation", R.string.no_anim_scroll_page, ReadSettingSection.PageGesture),
    ImageClick("reading.image_click", R.string.click_image_way, ReadSettingSection.PageGesture),
    FlingNoChapterCross("reading.fling_no_chapter_cross", R.string.fling_no_chapter_cross, ReadSettingSection.PageGesture,
        R.string.fling_no_chapter_cross_summary),
    ClickRegions("reading.click_regions", R.string.click_regional_config, ReadSettingSection.PageGesture,
        keywordsRes = R.string.settings_search_touch_keywords),
    DisableBack("reading.disable_back", R.string.disable_return_key, ReadSettingSection.PageGesture),
    PageKeys("reading.page_keys", R.string.custom_page_key, ReadSettingSection.PageGesture,
        keywordsRes = R.string.settings_search_key_keywords),
    MagnifierZoom("reading.magnifier_zoom", R.string.selection_magnifier_zoom,
        ReadSettingSection.PageGesture, R.string.selection_magnifier_zoom_summary),

    // 阅读辅助
    ChangeAllSources("reading.change_all_sources", R.string.read_change_all, ReadSettingSection.ReadingAids, R.string.read_change_all_s),
    TocSheet("reading.toc_sheet", R.string.use_new_toc_sheet, ReadSettingSection.ReadingAids),
    TocSplitLength("reading.toc_split_length", R.string.no_toc_split_length_title, ReadSettingSection.ReadingAids),
    AutoChangeSource("reading.auto_change_source", R.string.auto_change_source, ReadSettingSection.ReadingAids),
    ThemeReminder("reading.theme_reminder", R.string.auto_switch_theme_reminder_title, ReadSettingSection.ReadingAids,
        R.string.auto_switch_theme_reminder_desc),
    ReadingAnchor("reading.anchor", R.string.reading_anchor, ReadSettingSection.ReadingAids, R.string.reading_anchor_summary),
    AloudDetachReminder("reading.aloud_detach_reminder", R.string.read_aloud_detach_reminder, ReadSettingSection.ReadingAids,
        R.string.read_aloud_detach_reminder_summary),
    OptimizeRender("reading.optimize_render", R.string.enable_optimize_render, ReadSettingSection.ReadingAids),

    // 菜单与界面
    TitleBar("reading.title_bar", R.string.title_bar_mode, ReadSettingSection.MenuInterface),
    MenuOpacity("reading.menu_opacity", R.string.menu_alpha, ReadSettingSection.MenuInterface),
    TitleAddition("reading.title_addition", R.string.show_read_title_addition, ReadSettingSection.MenuInterface),
    MenuIcons("reading.menu_icons", R.string.show_menu_icon, ReadSettingSection.MenuInterface);

    /** Searching must never enable a prerequisite on the user's behalf. */
    fun navigationTarget(brightnessMode: String): ReadSetting =
        if (this == BrightnessPosition && brightnessMode != "2") BrightnessMode else this

    companion object {
        fun fromId(id: String?): ReadSetting? = entries.firstOrNull { it.id == id }
    }
}
