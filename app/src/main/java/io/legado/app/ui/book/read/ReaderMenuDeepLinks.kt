package io.legado.app.ui.book.read

/**
 * Reader-menu settings that are not part of the full reading settings screen.
 * Search results use these ids to open the reader menu on the matching tab or sheet.
 */
sealed interface ReaderMenuDeepLink {
    data class ReadStyle(
        val page: Int,
        val menuTab: Int = 0,
        val expandAdvancedAppearance: Boolean = false,
    ) : ReaderMenuDeepLink

    data class ShowSheet(
        val sheet: ReadBookSheet,
        val moreConfigTab: Int? = null,
    ) : ReaderMenuDeepLink

    data class OpenRoute(val route: ReadBookMenuRoute) : ReaderMenuDeepLink
}

object ReaderMenuDeepLinks {
    private const val PREFIX = "reader_"

    fun isTarget(id: String?): Boolean = id?.startsWith(PREFIX) == true

    fun resolve(id: String?): ReaderMenuDeepLink? = when (id) {
        "reader_menu.appearance",
        "reader_menu.tool_bar_style",
        "reader_menu.palette_style",
        "reader_menu.color_source",
        "reader_menu.background_color",
        "reader_menu.container_color",
        "reader_menu.accent_color",
            -> ReaderMenuDeepLink.ReadStyle(page = 1, menuTab = 0)

        "reader_menu.advanced_appearance",
        "reader_menu.text_color",
        "reader_menu.corner_radius",
        "reader_menu.border",
        "reader_menu.blur_radius",
        "reader_menu.blur_color",
            -> ReaderMenuDeepLink.ReadStyle(page = 1, menuTab = 0, expandAdvancedAppearance = true)

        "reader_menu.layout",
        "reader_menu.top_bar_title_capsule",
        "reader_menu.top_bar_compact",
        "reader_menu.top_bar_merge",
        "reader_menu.top_bar_blur",
        "reader_menu.floating_icons",
        "reader_menu.floating_position",
        "reader_menu.bottom_icon_text",
        "reader_menu.icon_container_style",
        "reader_menu.icons_per_row",
        "reader_menu.icon_row_count",
        "reader_menu.floating_bottom_bar",
        "reader_menu.bottom_bar_glass",
        "reader_menu.bottom_corner_radius",
            -> ReaderMenuDeepLink.ReadStyle(page = 1, menuTab = 1)

        "reader_menu.button_top" -> ReaderMenuDeepLink.ShowSheet(ReadBookSheet.TitleBarActionConfig)
        "reader_menu.button_floating" -> ReaderMenuDeepLink.ShowSheet(ReadBookSheet.FloatingBarIconConfig)
        "reader_menu.button_bottom" -> ReaderMenuDeepLink.ShowSheet(ReadBookSheet.ToolButtonConfig)
        "reader_more.bookmark_badge" -> ReaderMenuDeepLink.ShowSheet(ReadBookSheet.MoreConfig, moreConfigTab = 1)
        "reader_more.select_menu" -> ReaderMenuDeepLink.ShowSheet(ReadBookSheet.MoreConfig, moreConfigTab = 2)
        "reader_more.paragraph_comment_height" ->
            ReaderMenuDeepLink.ShowSheet(ReadBookSheet.MoreConfig, moreConfigTab = 0)

        "reader_style.header_footer" -> ReaderMenuDeepLink.OpenRoute(ReadBookMenuRoute.InformationConfig)
        "reader_style.typography" -> ReaderMenuDeepLink.OpenRoute(ReadBookMenuRoute.TypographyConfig)
        "reader_style.padding" -> ReaderMenuDeepLink.OpenRoute(ReadBookMenuRoute.PaddingConfig)
        else -> null
    }
}
