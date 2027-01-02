package io.legado.app.ui.rss.read

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.ActionMode
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.PopupMenu
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.legado.app.R
import io.legado.app.ui.dict.DictActivity
import io.legado.app.ui.widget.components.WebViewContainerCompose
import io.legado.app.utils.toastOnUi
import kotlin.math.roundToInt

@SuppressLint("SetJavaScriptEnabled")
class VisibleWebView(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    private var lastSelectedText: String = ""

    /**
     * 是否使用自绘的选区工具条。
     *
     * 开启后不再让系统绘制悬浮 ActionMode 工具条（Android 13+ 固定在屏幕顶端），
     * 改由 [onWebSelectionChanged] 把选区位置交给 Compose 自绘的浮动菜单。
     * 只有订阅阅读页开启，登录页、内置浏览器等其他场景保持系统行为。
     */
    var useCustomSelectionMenu: Boolean = false

    /** 选区变化回调，null 表示选区已清除。回调在主线程。 */
    var onWebSelectionChanged: ((WebSelectionMenuState?) -> Unit)? = null

    /** 自绘模式下交给系统的空壳菜单，只用来满足 ActionMode 的接口要求。 */
    private val stubMenu: Menu by lazy { PopupMenu(context, this).menu }

    init {
        setBackgroundColor(0)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true

        addJavascriptInterface(object {
            @JavascriptInterface
            fun onTextSelected(text: String) {
                lastSelectedText = text
            }

            @JavascriptInterface
            fun onSelectionRect(
                text: String,
                startX: Double,
                startTopY: Double,
                startBottomY: Double,
                endX: Double,
                endBottomY: Double,
            ) {
                lastSelectedText = text
                if (!useCustomSelectionMenu) return
                post {
                    if (!useCustomSelectionMenu) return@post
                    val location = IntArray(2).also { getLocationInWindow(it) }
                    val anchor = WebSelectionAnchor(
                        startX = (startX + location[0]).roundToInt(),
                        startTopY = (startTopY + location[1]).roundToInt(),
                        startBottomY = (startBottomY + location[1]).roundToInt(),
                        endX = (endX + location[0]).roundToInt(),
                        endBottomY = (endBottomY + location[1]).roundToInt(),
                    )
                    onWebSelectionChanged?.invoke(WebSelectionMenuState(text, anchor))
                }
            }

            @JavascriptInterface
            fun onSelectionCleared() {
                if (!useCustomSelectionMenu) return
                post {
                    if (!useCustomSelectionMenu) return@post
                    onWebSelectionChanged?.invoke(null)
                }
            }
        }, "TextSelectionBridge")
    }

    /**
     * 把选区上报脚本装进当前页面。
     *
     * 页面每次导航后注入的脚本都会失效，需要在 onPageFinished 时重新调用一次。
     */
    fun installSelectionBridge() {
        evaluateJavascript(SELECTION_BRIDGE_JS, null)
    }

    /** 选中整页内容（自绘工具条的「全选」）。 */
    fun selectAllText() {
        evaluateJavascript(SELECT_ALL_JS, null)
    }

    /** 收起当前选区，工具条随之关闭。 */
    fun clearSelection() {
        evaluateJavascript("window.getSelection().removeAllRanges();", null)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode {
        if (useCustomSelectionMenu) return startStubActionMode(callback)
        return super.startActionMode(createWrappedCallback(callback))
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode {
        if (useCustomSelectionMenu) return startStubActionMode(callback)
        return super.startActionMode(createWrappedCallback(callback), type)
    }

    /**
     * 交一个空壳 ActionMode 给系统，而不是让它创建悬浮工具条。
     *
     * 之所以不直接返回 null：Chromium 用「动作模式是否已启动」来决定是否显示选区的两个拖动柄，
     * 返回 null 会让部分机型上的手柄一起消失。空壳对象既让手柄照常出现，系统又没有工具条可画，
     * 位置就完全交给 App 自己决定。
     */
    private fun startStubActionMode(callback: ActionMode.Callback?): ActionMode {
        val mode = StubActionMode()
        callback?.onCreateActionMode(mode, stubMenu)
        return mode
    }

    private inner class StubActionMode : ActionMode() {
        override fun setTitle(title: CharSequence?) = Unit

        override fun setTitle(resId: Int) = Unit

        override fun setSubtitle(subtitle: CharSequence?) = Unit

        override fun setSubtitle(resId: Int) = Unit

        override fun setCustomView(view: View?) = Unit

        override fun invalidate() = Unit

        override fun finish() {
            if (useCustomSelectionMenu) {
                post { onWebSelectionChanged?.invoke(null) }
            }
        }

        override fun getMenu(): Menu = stubMenu

        override fun getTitle(): CharSequence? = null

        override fun getSubtitle(): CharSequence? = null

        override fun getCustomView(): View? = null

        override fun getMenuInflater(): MenuInflater = MenuInflater(context)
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

        /**
         * 选区上报脚本：把首行/末行的矩形换算成 WebView 内的设备像素后交给原生。
         *
         * 坐标换算：CSS 像素减去 visualViewport 的偏移、乘上缩放与 devicePixelRatio，
         * 得到的就是 WebView 视图坐标（pinch 缩放、页面 initial-scale 都已包含在内）。
         * 拖动选择柄、页面滚动、缩放都会重新上报，用 requestAnimationFrame 合并高频事件。
         */
        private val SELECTION_BRIDGE_JS = """
            (function() {
                if (window.__legadoSelectionBridgeInstalled) return;
                window.__legadoSelectionBridgeInstalled = true;
                var pending = false;
                function measure() {
                    var selection = window.getSelection();
                    if (!selection || selection.rangeCount === 0 || selection.isCollapsed) return null;
                    var range = selection.getRangeAt(0);
                    var rects = range.getClientRects();
                    if (!rects || rects.length === 0) return null;
                    var text = selection.toString();
                    if (!text) return null;
                    var first = rects[0];
                    var last = rects[rects.length - 1];
                    var viewport = window.visualViewport;
                    var scale = viewport ? viewport.scale : 1;
                    var offsetX = viewport ? viewport.offsetLeft : 0;
                    var offsetY = viewport ? viewport.offsetTop : 0;
                    var ratio = (window.devicePixelRatio || 1) * scale;
                    return {
                        text: text,
                        startX: (first.left - offsetX) * ratio,
                        startTopY: (first.top - offsetY) * ratio,
                        startBottomY: (first.bottom - offsetY) * ratio,
                        endX: (last.right - offsetX) * ratio,
                        endBottomY: (last.bottom - offsetY) * ratio
                    };
                }
                function report() {
                    if (pending) return;
                    pending = true;
                    window.requestAnimationFrame(function() {
                        pending = false;
                        var data;
                        try {
                            data = measure();
                        } catch (error) {
                            data = null;
                        }
                        if (data) {
                            TextSelectionBridge.onSelectionRect(
                                data.text, data.startX, data.startTopY,
                                data.startBottomY, data.endX, data.endBottomY);
                        } else {
                            TextSelectionBridge.onSelectionCleared();
                        }
                    });
                }
                document.addEventListener('selectionchange', function() {
                    var selection = window.getSelection();
                    var text = selection ? selection.toString() : '';
                    if (text) TextSelectionBridge.onTextSelected(text);
                    report();
                }, true);
                window.addEventListener('scroll', report, true);
                document.addEventListener('scroll', report, true);
                document.addEventListener('touchend', report, true);
                document.addEventListener('selectstart', report, true);
                if (window.visualViewport) {
                    window.visualViewport.addEventListener('resize', report);
                    window.visualViewport.addEventListener('scroll', report);
                }
                report();
            })();
        """.trimIndent()

        private const val SELECT_ALL_JS = """
            (function() {
                var selection = window.getSelection();
                if (!selection) return;
                var range = document.createRange();
                range.selectNodeContents(document.body);
                selection.removeAllRanges();
                selection.addRange(range);
            })();
        """.trimIndent()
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
