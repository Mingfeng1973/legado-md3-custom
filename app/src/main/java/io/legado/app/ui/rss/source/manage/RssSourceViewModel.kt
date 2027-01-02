package io.legado.app.ui.rss.source.manage

import android.app.Application
import android.net.Uri
import android.text.Html
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import io.legado.app.R
import io.legado.app.base.BaseRuleEvent
import io.legado.app.base.BaseRuleViewModel
import io.legado.app.data.entities.RssSource
import io.legado.app.data.repository.RssRepository
import io.legado.app.data.repository.UploadRepository
import io.legado.app.help.DefaultData
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.analyzeRule.RuleData
import io.legado.app.utils.NetworkUtils
import io.legado.app.ui.widget.components.importComponents.BaseImportUiState
import io.legado.app.ui.widget.components.list.InteractionState
import io.legado.app.ui.widget.components.list.ListUiState
import io.legado.app.ui.widget.components.list.SelectableItem
import io.legado.app.utils.FileUtils
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonArray
import io.legado.app.utils.fromJsonObject
import io.legado.app.utils.isJsonArray
import io.legado.app.utils.isJsonObject
import io.legado.app.utils.stackTraceStr
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class RssSourceItemUi(
    override val id: String,
    val name: String,
    val group: String?,
    val isEnabled: Boolean,
    val source: RssSource
) : SelectableItem<String>

@Stable
data class RssQuickAddState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

@Stable
data class RssSourceUiState(
    override val items: ImmutableList<RssSourceItemUi> = persistentListOf(),
    override val selectedIds: ImmutableSet<String> = persistentSetOf(),
    override val searchKey: String = "",
    val groupFilterName: String? = null,
    /** 当前过滤键（null = 全部，`@enabled` 等为内置过滤，`group:<名>` 为分组过滤）：菜单用它标出选中项。 */
    val groupFilter: String? = null,
    val interaction: InteractionState = InteractionState(),
    val groups: ImmutableList<String> = persistentListOf(),
    val importState: BaseImportUiState<RssSource> = BaseImportUiState.Idle,
) : ListUiState<RssSourceItemUi> {
    override val isSearch: Boolean get() = interaction.isSearchMode
    override val isLoading: Boolean get() = interaction.isUploading
}

sealed interface RssSourceIntent {
    data class SetSearchMode(val enabled: Boolean) : RssSourceIntent
    data class SetSearchQuery(val query: String) : RssSourceIntent
    data class SetSelection(val ids: Set<String>) : RssSourceIntent
    data class ToggleSelection(val id: String) : RssSourceIntent
    data class SetGroupFilter(val filter: String?) : RssSourceIntent
    data class MoveItem(val from: Int, val to: Int) : RssSourceIntent
    data class Import(val text: String) : RssSourceIntent
    data class Export(val uri: Uri, val items: List<RssSourceItemUi>, val ids: Set<String>) : RssSourceIntent
    data class Upload(val ids: Set<String>, val items: List<RssSourceItemUi>) : RssSourceIntent
    data class ToggleImportItem(val index: Int) : RssSourceIntent
    data class ToggleImportAll(val selected: Boolean) : RssSourceIntent
    data class UpdateImportItem(val index: Int, val source: RssSource) : RssSourceIntent
    data class Delete(val source: RssSource) : RssSourceIntent
    data class TopSource(val source: RssSource) : RssSourceIntent
    data class DeleteSelection(val ids: Set<String>) : RssSourceIntent
    data class Update(val source: RssSource) : RssSourceIntent
    data class EnableSelection(val ids: Set<String>) : RssSourceIntent
    data class DisableSelection(val ids: Set<String>) : RssSourceIntent
    data class AddSelectionToGroup(val ids: Set<String>, val group: String) : RssSourceIntent
    data class RemoveSelectionFromGroup(val ids: Set<String>, val group: String) : RssSourceIntent
    data class UpdateGroup(val old: String, val new: String) : RssSourceIntent
    data class DeleteGroup(val group: String) : RssSourceIntent
    data class DeleteGroups(val groups: List<String>) : RssSourceIntent
    data class CheckSelectedInterval(val ids: Set<String>, val items: List<RssSourceItemUi>) : RssSourceIntent
    data object CancelImport : RssSourceIntent
    data object SaveImportedRules : RssSourceIntent
    data object SaveSortOrder : RssSourceIntent
    data object ImportDefault : RssSourceIntent
    data object OpenQuickAdd : RssSourceIntent
    data object DismissQuickAdd : RssSourceIntent
    data class SaveQuickAdd(val url: String, val name: String) : RssSourceIntent
}

sealed interface RssSourceEffect {
    data class ShowSnackbar(
        val message: String,
        val actionLabel: String? = null,
        val url: String? = null,
    ) : RssSourceEffect
}

class RssSourceViewModel(
    application: Application,
    uploadRepository: UploadRepository,
    private val repository: RssRepository,
) : BaseRuleViewModel<RssSourceItemUi, RssSource, String, RssSourceUiState>(
    application,
    RssSourceUiState(interaction = InteractionState(isLoading = true)),
    uploadRepository
) {
    companion object {
        const val FILTER_ENABLED = "@enabled"
        const val FILTER_DISABLED = "@disabled"
        const val FILTER_LOGIN = "@login"
        const val FILTER_NO_GROUP = "@noGroup"
        const val PREFIX_GROUP = "group:"
    }

    override val rawDataFlow: Flow<List<RssSource>> = repository.flowAll()

    val groupsFlow: StateFlow<List<String>> = repository.flowGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _groupFilterName = MutableStateFlow<String?>(null)
    val groupFilterName = _groupFilterName.asStateFlow()

    /** 过滤键本身（基类只存了展示名，菜单要标选中项）。 */
    private val groupFilterKey = _groupFilter.asStateFlow()
    private val _effects = MutableSharedFlow<RssSourceEffect>(extraBufferCapacity = 16)
    val effects = _effects.asSharedFlow()
    private val _quickAdd = MutableStateFlow(RssQuickAddState())
    val quickAdd = _quickAdd.asStateFlow()

    init {
        viewModelScope.launch {
            events.collect { event ->
                when (event) {
                    is BaseRuleEvent.ShowSnackbar -> _effects.emit(
                        RssSourceEffect.ShowSnackbar(event.message, event.actionLabel, event.url)
                    )
                }
            }
        }
    }

    override val uiState: StateFlow<RssSourceUiState> by lazy {
        combine(
            super.uiState,
            _groupFilterName,
            groupsFlow,
            groupFilterKey,
        ) { baseState, filterName, groups, filterKey ->
            baseState.copy(
                groupFilterName = filterName,
                groups = groups.toImmutableList(),
                groupFilter = filterKey.ifEmpty { null },
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = initialState
        )
    }

    override fun setGroupFilter(filter: String?) {
        super.setGroupFilter(filter)
        _groupFilterName.value = when {
            filter == null -> null
            filter == FILTER_ENABLED -> context.getString(R.string.enabled)
            filter == FILTER_DISABLED -> context.getString(R.string.disabled)
            filter == FILTER_LOGIN -> context.getString(R.string.need_login)
            filter == FILTER_NO_GROUP -> context.getString(R.string.no_group)
            filter.startsWith(PREFIX_GROUP) -> filter.substringAfter(PREFIX_GROUP)
            else -> filter
        }
    }

    override fun filterData(
        data: List<RssSource>,
        searchKey: String,
        groupFilter: String
    ): List<RssSource> {
        var filtered = data

        if (groupFilter.isNotEmpty()) {
            filtered = when {
                groupFilter == FILTER_ENABLED -> filtered.filter { it.enabled }
                groupFilter == FILTER_DISABLED -> filtered.filter { !it.enabled }
                groupFilter == FILTER_LOGIN -> filtered.filter { !it.loginUrl.isNullOrEmpty() }
                groupFilter == FILTER_NO_GROUP -> filtered.filter {
                    it.sourceGroup.isNullOrEmpty() || it.sourceGroup?.contains(
                        "未分组"
                    ) == true
                }

                groupFilter.startsWith(PREFIX_GROUP) -> {
                    val groupName = groupFilter.substringAfter(PREFIX_GROUP)
                    filtered.filter { it.sourceGroup?.split(",")?.contains(groupName) == true }
                }

                else -> filtered
            }
        }

        if (searchKey.isNotEmpty()) {
            filtered = filtered.filter {
                it.sourceName.contains(searchKey, ignoreCase = true) ||
                        it.sourceUrl.contains(searchKey, ignoreCase = true) ||
                        it.sourceGroup?.contains(searchKey, ignoreCase = true) == true ||
                        it.sourceComment?.contains(searchKey, ignoreCase = true) == true
            }
        }

        return filtered.sortedBy { it.customOrder }
    }

    override fun composeUiState(
        items: List<RssSourceItemUi>,
        selectedIds: Set<String>,
        isSearch: Boolean,
        isUploading: Boolean,
        importState: BaseImportUiState<RssSource>
    ): RssSourceUiState {
        return RssSourceUiState(
            items = items.toImmutableList(),
            selectedIds = selectedIds.toImmutableSet(),
            searchKey = _searchKey.value,
            interaction = InteractionState(
                isSearchMode = isSearch,
                isUploading = isUploading || (importState is BaseImportUiState.Loading),
                isLoading = false
            ),
            importState = importState,
        )
    }

    override fun RssSource.toUiItem() =
        RssSourceItemUi(sourceUrl, sourceName, sourceGroup, enabled, this)

    override fun ruleItemToEntity(item: RssSourceItemUi): RssSource = item.source

    override suspend fun generateJson(entities: List<RssSource>): String = GSON.toJson(entities)

    override fun parseImportRules(text: String): List<RssSource> {
        return when {
            text.isJsonArray() -> GSON.fromJsonArray<RssSource>(text).getOrThrow()
            text.isJsonObject() -> listOf(GSON.fromJsonObject<RssSource>(text).getOrThrow())
            else -> throw Exception("格式不正确")
        }
    }

    override fun hasChanged(newRule: RssSource, oldRule: RssSource): Boolean {
        return !newRule.equal(oldRule)
    }

    override suspend fun findOldRule(newRule: RssSource): RssSource? {
        return repository.getByKey(newRule.sourceUrl)
    }

    override fun saveImportedRules() {
        val state = _importState.value as? BaseImportUiState.Success<RssSource> ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val rulesToSave = state.items
                .filter { it.isSelected }
                .map { it.data }
            repository.insertSources(*rulesToSave.toTypedArray())
            withContext(Dispatchers.Main) {
                _importState.value = BaseImportUiState.Idle
            }
        }
    }

    fun onIntent(intent: RssSourceIntent) {
        when (intent) {
            is RssSourceIntent.SetSearchMode -> setSearchMode(intent.enabled)
            is RssSourceIntent.SetSearchQuery -> setSearchKey(intent.query)
            is RssSourceIntent.SetSelection -> setSelection(intent.ids)
            is RssSourceIntent.ToggleSelection -> toggleSelection(intent.id)
            is RssSourceIntent.SetGroupFilter -> setGroupFilter(intent.filter)
            is RssSourceIntent.MoveItem -> moveItemInList(intent.from, intent.to)
            is RssSourceIntent.Import -> importSource(intent.text)
            is RssSourceIntent.Export -> exportToUri(intent.uri, intent.items, intent.ids)
            is RssSourceIntent.Upload -> uploadSelectedRules(intent.ids, intent.items)
            is RssSourceIntent.ToggleImportItem -> toggleImportSelection(intent.index)
            is RssSourceIntent.ToggleImportAll -> toggleImportAll(intent.selected)
            is RssSourceIntent.UpdateImportItem -> updateImportItem(intent.index, intent.source)
            is RssSourceIntent.Delete -> del(intent.source)
            is RssSourceIntent.TopSource -> topSource(intent.source)
            is RssSourceIntent.DeleteSelection -> delSelectionByIds(intent.ids)
            is RssSourceIntent.Update -> update(intent.source)
            is RssSourceIntent.EnableSelection -> enableSelectionByIds(intent.ids)
            is RssSourceIntent.DisableSelection -> disableSelectionByIds(intent.ids)
            is RssSourceIntent.AddSelectionToGroup -> selectionAddToGroups(intent.ids, intent.group)
            is RssSourceIntent.RemoveSelectionFromGroup -> selectionRemoveFromGroups(intent.ids, intent.group)
            is RssSourceIntent.UpdateGroup -> upGroup(intent.old, intent.new)
            is RssSourceIntent.DeleteGroup -> delGroup(intent.group)
            is RssSourceIntent.DeleteGroups -> delGroups(intent.groups)
            is RssSourceIntent.CheckSelectedInterval -> checkSelectedInterval(intent.ids, intent.items)
            RssSourceIntent.CancelImport -> cancelImport()
            RssSourceIntent.SaveImportedRules -> saveImportedRules()
            RssSourceIntent.SaveSortOrder -> saveSortOrder()
            RssSourceIntent.ImportDefault -> importDefault()
            RssSourceIntent.OpenQuickAdd -> _quickAdd.value = RssQuickAddState(visible = true)
            RssSourceIntent.DismissQuickAdd -> {
                if (!_quickAdd.value.loading) _quickAdd.value = RssQuickAddState()
            }
            is RssSourceIntent.SaveQuickAdd -> saveQuickAdd(intent.url, intent.name)
        }
    }

    fun saveSortOrder() {
        val currentLocal = _localItems.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveOrder(currentLocal.map { it.source })
            withContext(Dispatchers.Main) {
                _localItems.value = null
            }
        }
    }

    fun topSource(vararg sources: RssSource) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.topSources(*sources)
        }
    }

    fun bottomSource(vararg sources: RssSource) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.bottomSources(*sources)
        }
    }

    fun del(vararg rssSource: RssSource) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSources(rssSource.toList())
        }
    }

    fun delSelectionByIds(ids: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteByIds(ids)
            _selectedIds.update { it - ids }
        }
    }

    fun update(vararg rssSource: RssSource) {
        viewModelScope.launch(Dispatchers.IO) { repository.updateSources(*rssSource) }
    }

    fun upOrder() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.normalizeOrder()
        }
    }

    fun enableSelectionByIds(ids: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setEnabled(ids, true)
        }
    }

    fun disableSelectionByIds(ids: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setEnabled(ids, false)
        }
    }

    fun saveToFile(sources: List<RssSource>, success: (file: File) -> Unit) {
        execute {
            val path = "${context.filesDir}/shareRssSource.json"
            FileUtils.delete(path)
            val file = FileUtils.createFileWithReplace(path)
            file.writeText(GSON.toJson(sources))
            file
        }.onSuccess {
            success.invoke(it)
        }.onError {
            _effects.tryEmit(RssSourceEffect.ShowSnackbar(it.stackTraceStr))
        }
    }

    fun selectionAddToGroups(ids: Set<String>, groups: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.addGroup(ids, groups)
        }
    }

    fun selectionRemoveFromGroups(ids: Set<String>, groups: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeGroup(ids, groups)
        }
    }

    fun upGroup(oldGroup: String, newGroup: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.renameGroup(oldGroup, newGroup)
        }
    }

    fun delGroup(group: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteGroup(group)
        }
    }

    fun delGroups(groups: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteGroups(groups)
        }
    }

    private fun saveQuickAdd(rawUrl: String, rawName: String) {
        val input = normalizeFeedUrl(rawUrl)
        if (input.isBlank()) {
            _quickAdd.update { it.copy(error = context.getString(R.string.rss_quick_add_invalid_url)) }
            return
        }
        _quickAdd.update { it.copy(loading = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.getByKey(input)?.let {
                    throw IllegalStateException(context.getString(R.string.rss_quick_add_existing))
                }
                val first = fetchFeed(input)
                var feedUrl = first.first
                var body = first.second
                if (!looksLikeFeed(body)) {
                    val discovered = findFeedLink(body, feedUrl)
                        ?: throw IllegalStateException(context.getString(R.string.rss_quick_add_not_feed))
                    val next = fetchFeed(discovered)
                    feedUrl = next.first
                    body = next.second
                    if (!looksLikeFeed(body)) {
                        throw IllegalStateException(context.getString(R.string.rss_quick_add_not_feed))
                    }
                }
                repository.getByKey(feedUrl)?.let {
                    throw IllegalStateException(context.getString(R.string.rss_quick_add_existing))
                }
                val name = rawName.trim().ifBlank { extractFeedTitle(body) }
                    .ifBlank { Uri.parse(feedUrl).host.orEmpty() }
                    .ifBlank { feedUrl }
                repository.insertSources(
                    RssSource(
                        sourceUrl = feedUrl,
                        sourceName = name,
                        enabled = true,
                        lastUpdateTime = System.currentTimeMillis(),
                    )
                )
                name
            }.onSuccess { name ->
                _quickAdd.value = RssQuickAddState()
                _effects.emit(
                    RssSourceEffect.ShowSnackbar(
                        context.getString(R.string.rss_quick_add_success, name)
                    )
                )
            }.onFailure { error ->
                _quickAdd.update {
                    it.copy(
                        loading = false,
                        error = error.localizedMessage
                            ?: context.getString(R.string.rss_quick_add_not_feed),
                    )
                }
            }
        }
    }

    private fun normalizeFeedUrl(raw: String): String {
        val text = raw.trim()
        if (text.isBlank()) return ""
        val withScheme = if ("://" in text) text else "https://$text"
        val scheme = withScheme.substringBefore("://").lowercase()
        return if (scheme == "http" || scheme == "https") withScheme else ""
    }

    private suspend fun fetchFeed(url: String): Pair<String, String> {
        val source = RssSource(sourceUrl = url, sourceName = url)
        val analyzeUrl = AnalyzeUrl(
            url,
            baseUrl = url,
            source = source,
            ruleData = RuleData(),
            coroutineContext = kotlin.coroutines.coroutineContext,
            hasLoginHeader = false,
        )
        val res = analyzeUrl.getStrResponseAwait()
        return (res.url.ifBlank { url }) to res.body.orEmpty()
    }

    private fun looksLikeFeed(body: String): Boolean {
        return Regex(
            "<\\s*(rss|feed|rdf:RDF|item|entry)\\b",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(body.take(200_000))
    }

    private fun findFeedLink(body: String, baseUrl: String): String? {
        val tagRegex = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        for (match in tagRegex.findAll(body.take(200_000))) {
            val tag = match.value
            if (!tag.contains("rss+xml", ignoreCase = true) &&
                !tag.contains("atom+xml", ignoreCase = true) &&
                !tag.contains("rdf+xml", ignoreCase = true)
            ) continue
            val href = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .find(tag)?.groupValues?.getOrNull(1) ?: continue
            val decoded = Html.fromHtml(href, Html.FROM_HTML_MODE_LEGACY).toString().trim()
            if (decoded.isNotEmpty()) {
                return NetworkUtils.getAbsoluteURL(baseUrl, decoded)
            }
        }
        return null
    }

    private fun extractFeedTitle(xml: String): String {
        val channelTitle = Regex(
            "<channel\\b[^>]*>[\\s\\S]*?<title\\b[^>]*>([\\s\\S]*?)</title>",
            RegexOption.IGNORE_CASE,
        ).find(xml)?.groupValues?.getOrNull(1)
        val raw = channelTitle ?: Regex(
            "<title\\b[^>]*>([\\s\\S]*?)</title>",
            RegexOption.IGNORE_CASE,
        ).find(xml)?.groupValues?.getOrNull(1) ?: return ""
        val text = raw.replace(Regex("<!\\[CDATA\\[([\\s\\S]*?)]]>")) { it.groupValues[1] }
            .replace(Regex("<[^>]+>"), " ")
        return Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString()
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun importDefault() {
        viewModelScope.launch(Dispatchers.IO) {
            DefaultData.importDefaultRssSources()
        }
    }

    fun checkSelectedInterval(selectedIds: Set<String>, allItems: List<RssSourceItemUi>) {
        if (selectedIds.isEmpty()) return
        val indices = allItems.mapIndexedNotNull { index, item ->
            if (selectedIds.contains(item.id)) index else null
        }
        val min = indices.minOrNull() ?: return
        val max = indices.maxOrNull() ?: return
        val newSelection = allItems.subList(min, max + 1).map { it.id }.toSet()
        _selectedIds.value = newSelection
    }

}
