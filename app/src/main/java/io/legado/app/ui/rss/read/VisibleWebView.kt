package io.legado.app.ui.rss.read

import android.annotation.SuppressLint
import android.content.Context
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
                menu.add(Menu.NONE, MENU_ID_DICT, menuOrderRank(MENU_ID_DICT) ?: 0, R.string.dict)
                applyMenuOrder(menu)
                getSelectedText { }
                return result
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                val result = original?.onPrepareActionMode(mode, menu) ?: false
                updateDictMenuItem(menu)
                // 系统可能在 prepare 阶段补项，这里再排一次，保证顺序稳定。
                applyMenuOrder(menu)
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

                    else -> original?.onActionItemClicked(mode, item) ?: false
                }
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                original?.onDestroyActionMode(mode)
            }
        }
    }

    private fun applyMenuOrder(menu: Menu) {
        val hasRecognizedSystemItem = (0 until menu.size()).any { index ->
            val itemId = menu.getItem(index).itemId
            itemId != MENU_ID_DICT && MENU_ORDER.indexOf(itemId) >= 0
        }
        if (!hasRecognizedSystemItem) {
            // 认不出系统项时（不同 WebView 实现下菜单 id 可能不同），退化为"词典排在第二位"，
            // 至少不会把词典抢到工具条最前面。
            var systemSlot = 0
            for (index in 0 until menu.size()) {
                val item = menu.getItem(index)
                val targetOrder = if (item.itemId == MENU_ID_DICT) {
                    1
                } else {
                    val order = if (systemSlot == 0) 0 else systemSlot + 1
                    systemSlot++
                    order
                }
                if (item.order != targetOrder) {
                    item.order = targetOrder
                }
            }
            return
        }
        var nextOrder = MENU_ORDER.size
        for (index in 0 until menu.size()) {
            val item = menu.getItem(index)
            val targetOrder = menuOrderRank(item.itemId) ?: nextOrder++
            if (item.order != targetOrder) {
                item.order = targetOrder
            }
        }
    }

    private fun menuOrderRank(itemId: Int): Int? {
        val index = MENU_ORDER.indexOf(itemId)
        return if (index >= 0) index else null
    }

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
        private const val MENU_ID_DICT = 1001

        /**
         * 长按选中文本时浮动工具条的显示顺序。
         *
         * 这里列出的菜单项按数组先后排在最前面；没列出的项（如系统自带的「网页搜索」）
         * 不会消失，而是排在它们之后并保持原有相对顺序。
         * 想换顺序只需调整这个数组；被当前选择内容隐藏的项（如「剪切」「粘贴」）会自动跳过。
         */
        private val MENU_ORDER = intArrayOf(
            android.R.id.copy,      // 复制
            android.R.id.selectAll,  // 全选
            MENU_ID_DICT,            // 词典
            android.R.id.shareText,  // 分享
        )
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
