package io.legado.app.ui.rss.read

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.legado.app.R
import io.legado.app.ui.dict.DictActivity
import io.legado.app.ui.widget.components.WebViewContainerCompose
import io.legado.app.utils.toastOnUi

@SuppressLint("SetJavaScriptEnabled")
class VisibleWebView(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    private var lastSelectedText: String = ""

    init {
        setBackgroundColor(0)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true

        addJavascriptInterface(object {
            @JavascriptInterface
            fun onTextSelected(text: String) {
                lastSelectedText = text
            }
        }, "TextSelectionBridge")

        val js = """
            document.addEventListener('selectionchange', function() {
                const text = window.getSelection().toString();
                if (text) {
                    TextSelectionBridge.onTextSelected(text);
                }
            });
        """.trimIndent()
        evaluateJavascript(js, null)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode {
        return super.startActionMode(createWrappedCallback(callback))
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode {
        return super.startActionMode(createWrappedCallback(callback), type)
    }

    private fun createWrappedCallback(original: ActionMode.Callback?): ActionMode.Callback {
        return object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                val result = original?.onCreateActionMode(mode, menu) ?: false
                menu.add(Menu.NONE, MENU_ID_DICT, 0, R.string.dict)
                menu.add(Menu.NONE, MENU_ID_DICT_TANGO, 1, R.string.dict_tango_label)
                rebuildMenuInConfiguredOrder(menu)
                getSelectedText { }
                return result
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                val result = original?.onPrepareActionMode(mode, menu) ?: false
                updateDictMenuItem(menu)
                return result
            }

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                return when (item.itemId) {
                    MENU_ID_DICT -> {
                        postDelayed({
                            getSelectedText { selectedText ->
                                if (selectedText.isNotBlank()) {
                                    showDictSheet(selectedText)
                                } else {
                                    context.toastOnUi("未获取到选中文本，请重试")
                                }
                            }
                        }, 200)
                        mode.finish()
                        true
                    }

                    MENU_ID_DICT_TANGO -> {
                        postDelayed({
                            getSelectedText { selectedText ->
                                DictTangoLauncher.open(context, selectedText)
                            }
                        }, 200)
                        mode.finish()
                        true
                    }

                    else -> original?.onActionItemClicked(mode, item) ?: false
                }
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                original?.onDestroyActionMode(mode)
            }
        }
    }

    /**
     * 按用户在设置页里配置的顺序重排菜单项。
     *
     * 系统 WebView 的菜单项由系统添加，Menu 接口只暴露 [Menu.add] 的 order 参数、
     * 没有修改已有项顺序的方法，所以这里先快照全部菜单项，再按目标顺序重建：
     * 菜单项 id、标题、分享用的 Intent、可用状态都原样保留，点击仍由原回调按 id 处理。
     * 没在配置里列出的项（如系统自带的「网页搜索」）不会丢，排在后面并保持原有相对顺序。
     */
    private fun rebuildMenuInConfiguredOrder(menu: Menu) {
        if (menu.size() < 2) return
        val snapshot = (0 until menu.size()).map { index ->
            val item = menu.getItem(index)
            MenuEntry(
                groupId = item.groupId,
                itemId = item.itemId,
                title = item.title ?: "",
                intent = item.intent,
                icon = item.icon,
                enabled = item.isEnabled,
                visible = item.isVisible,
            )
        }
        val configuredOrder = SelectionActionBarOrder.entries(context).map { it.itemId }
        val ordered = snapshot.sortedBy { entry ->
            configuredOrder.indexOf(entry.itemId).takeIf { it >= 0 } ?: Int.MAX_VALUE
        }
        menu.clear()
        ordered.forEachIndexed { index, entry ->
            val item = menu.add(entry.groupId, entry.itemId, index, entry.title)
            entry.intent?.let { item.intent = it }
            entry.icon?.let { item.icon = it }
            item.isEnabled = entry.enabled
            item.isVisible = entry.visible
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }
    }

    private data class MenuEntry(
        val groupId: Int,
        val itemId: Int,
        val title: CharSequence,
        val intent: Intent?,
        val icon: Drawable?,
        val enabled: Boolean,
        val visible: Boolean,
    )

    private fun updateDictMenuItem(menu: Menu) {
        val dictItem = menu.findItem(MENU_ID_DICT)
        dictItem?.let { item ->
            getSelectedText { selectedText ->
                item.isEnabled = selectedText.isNotBlank()
            }
        }
    }

    private fun getSelectedText(callback: (String) -> Unit) {
        if (lastSelectedText.isNotBlank()) {
            callback(lastSelectedText)
        } else {
            evaluateJavascript("(function(){return window.getSelection().toString();})()") { result ->
                val selectedText = result?.removeSurrounding("\"") ?: ""
                lastSelectedText = selectedText
                callback(selectedText)
            }
        }
    }

    private fun showDictSheet(selectedText: String) {
        context.startActivity(DictActivity.startIntent(context, selectedText))
    }

    companion object {
        /** 词典项 id 由 [SelectionActionBarOrder] 统一维护，排序配置和菜单项共用同一个值。 */
        private const val MENU_ID_DICT = SelectionActionBarOrder.DICT_ITEM_ID
        private const val MENU_ID_DICT_TANGO = SelectionActionBarOrder.DICT_TANGO_ITEM_ID
    }
}

@Composable
fun VisibleWebViewCompose(
    modifier: Modifier = Modifier,
    onCreated: (VisibleWebView) -> Unit,
    onDestroyed: (() -> Unit)? = null
) {
    WebViewContainerCompose(
        modifier = modifier,
        createWebView = { context -> VisibleWebView(context).also(onCreated) },
        onDestroyed = onDestroyed
    )
}
