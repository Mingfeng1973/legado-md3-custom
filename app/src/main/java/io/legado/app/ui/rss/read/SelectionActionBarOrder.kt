package io.legado.app.ui.rss.read

import android.content.Context
import androidx.annotation.StringRes
import io.legado.app.R

/**
 * 长按选中文字时浮动工具条（复制 / 全选 / 词典 / DictTango / 分享）的项目顺序。
 *
 * 顺序保存在 SharedPreferences 中，WebView 每次弹出工具条前重新读取，
 * 因此在设置页里调完立刻生效，不需要重启应用。
 * 工具条改成自绘后，全部按钮（含「网页搜索」）都参与排序。
 */
object SelectionActionBarOrder {

    /** 词典菜单项的 id，与系统 WebView 自带项（android.R.id.*）区分开。 */
    const val DICT_ITEM_ID = 1001

    /** DictTango 菜单项的 id。 */
    const val DICT_TANGO_ITEM_ID = 1002

    /** 「网页搜索」菜单项的 id。 */
    const val WEB_SEARCH_ITEM_ID = 1003

    enum class Entry(val key: String, val itemId: Int, @StringRes val labelRes: Int) {
        Copy("copy", android.R.id.copy, R.string.copy),
        SelectAll("selectAll", android.R.id.selectAll, R.string.select_all),
        Dict("dict", DICT_ITEM_ID, R.string.dict),
        DictTango("dictTango", DICT_TANGO_ITEM_ID, R.string.dict_tango_label),
        Share("share", android.R.id.shareText, R.string.share),
        WebSearch("webSearch", WEB_SEARCH_ITEM_ID, R.string.selection_menu_web_search),
    }

    private const val PREFS_NAME = "selection_action_bar"
    private const val ORDER_KEY = "order"
    // DictTango 放第一位：工具条一级按钮数量有限（通常 4 个），
    // 排在最前才能默认直接露出来，其余项进「更多」。
    private val DEFAULT_ORDER = listOf(
        Entry.DictTango.key,
        Entry.Copy.key,
        Entry.SelectAll.key,
        Entry.Dict.key,
        Entry.Share.key,
        Entry.WebSearch.key,
    )

    /**
     * 当前的工具条顺序。未知项会被忽略，旧版本缺少的新项目按默认顺序补在后面；
     * 存储内容整体不可解析时回退到默认顺序，保证工具条不会缺项。
     */
    fun entries(context: Context): List<Entry> {
        val stored = prefs(context).getString(ORDER_KEY, null)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val parsed = stored.mapNotNull { key -> Entry.entries.firstOrNull { it.key == key } }.distinct()
        if (parsed.isEmpty()) return defaultEntries()
        // 旧版本存的顺序里还没有 DictTango：直接放到最前面，让它默认露在一级工具条上；
        // 其余项目保留用户已调好的顺序，其他缺少的项目补在后面。
        val ordered = buildList {
            if (Entry.DictTango !in parsed) add(Entry.DictTango)
            addAll(parsed)
            defaultEntries().forEach { entry -> if (entry !in parsed) add(entry) }
        }.distinct()
        return ordered.ifEmpty { defaultEntries() }
    }

    fun defaultEntries(): List<Entry> = DEFAULT_ORDER.mapNotNull { key ->
        Entry.entries.firstOrNull { it.key == key }
    }

    fun save(context: Context, ordered: List<Entry>) {
        prefs(context).edit()
            .putString(ORDER_KEY, ordered.joinToString(",") { it.key })
            .apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().remove(ORDER_KEY).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
