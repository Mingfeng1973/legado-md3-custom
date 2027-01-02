package io.legado.app.ui.rss.read

import android.content.Context
import androidx.annotation.StringRes
import io.legado.app.R

/**
 * 长按选中文字时浮动工具条（复制 / 全选 / 词典 / 分享）的项目顺序。
 *
 * 顺序保存在 SharedPreferences 中，WebView 每次弹出工具条前重新读取，
 * 因此在设置页里调完立刻生效，不需要重启应用。
 * 没在顺序表里列出的系统项（例如「网页搜索」）不会丢失，固定排在最后。
 */
object SelectionActionBarOrder {

    /** 词典菜单项的 id，与系统 WebView 自带项（android.R.id.*）区分开。 */
    const val DICT_ITEM_ID = 1001

    enum class Entry(val key: String, val itemId: Int, @StringRes val labelRes: Int) {
        Copy("copy", android.R.id.copy, R.string.copy),
        SelectAll("selectAll", android.R.id.selectAll, R.string.select_all),
        Dict("dict", DICT_ITEM_ID, R.string.dict),
        Share("share", android.R.id.shareText, R.string.share),
    }

    private const val PREFS_NAME = "selection_action_bar"
    private const val ORDER_KEY = "order"
    private val DEFAULT_ORDER = listOf(
        Entry.Copy.key,
        Entry.SelectAll.key,
        Entry.Dict.key,
        Entry.Share.key,
    )

    /**
     * 当前的工具条顺序。存储内容缺项、多出未知项或整体不可解析时，
     * 回退到默认顺序，保证工具条不会缺项。
     */
    fun entries(context: Context): List<Entry> {
        val stored = prefs(context).getString(ORDER_KEY, null)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val parsed = stored.mapNotNull { key -> Entry.entries.firstOrNull { it.key == key } }
        return if (parsed.size == Entry.entries.size) parsed else defaultEntries()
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
