package io.legado.app.ui.main.rss

import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.entities.RssSource
import io.legado.app.ui.main.LocalMainPageIndex
import io.legado.app.ui.main.LocalMainPagerTopBarHost
import io.legado.app.ui.main.MainPagerPageChromeEffect
import io.legado.app.ui.rss.source.manage.RssQuickAddSheet
import io.legado.app.ui.rss.source.manage.RssQuickAddState
import io.legado.app.ui.rss.source.manage.RssSourceEffect
import io.legado.app.ui.rss.source.manage.RssSourceIntent
import io.legado.app.ui.rss.source.manage.RssSourceUiState
import io.legado.app.ui.rss.source.manage.RssSourceViewModel
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.LocalBottomOverlayPadding
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.ActionItem
import io.legado.app.ui.widget.components.GroupManageBottomSheet
import io.legado.app.ui.widget.components.SearchBar
import io.legado.app.ui.widget.components.SelectionActions
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.card.GlassCard
import io.legado.app.ui.widget.components.card.ReorderableSelectionItem
import io.legado.app.ui.widget.components.dialog.TextListInputDialog
import io.legado.app.ui.widget.components.filePicker.FilePickerSheet
import io.legado.app.ui.widget.components.icon.AppIcon
import io.legado.app.ui.widget.components.icon.AppIcons
import io.legado.app.ui.widget.components.image.sourceIcon.SourceIcon
import io.legado.app.ui.widget.components.importComponents.BatchImportDialog
import io.legado.app.ui.widget.components.importComponents.SourceInputDialog
import io.legado.app.ui.widget.components.list.ListScaffold
import io.legado.app.ui.widget.components.menu.AppAction
import io.legado.app.ui.widget.components.menu.AppActionGroup
import io.legado.app.ui.widget.components.menu.AppActionMenu
import io.legado.app.ui.widget.components.menuItem.RoundDropdownMenuItem
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.ui.widget.components.topbar.TopBarActionButton
import io.legado.app.utils.openUrl
import io.legado.app.utils.toastOnUi
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RssRouteScreen(
    viewModel: RssViewModel = koinViewModel(),
    sourceViewModel: RssSourceViewModel = koinViewModel(),
    onOpenSort: (sourceUrl: String, sortUrl: String?, key: String?) -> Unit,
    onOpenRead: (
        title: String?,
        origin: String,
        link: String?,
        openUrl: String?,
        startPage: Boolean
    ) -> Unit,
    onOpenRuleSub: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenLogin: (sourceUrl: String) -> Unit,
    onOpenSourceEdit: (sourceUrl: String?) -> Unit,
    onOpenSourceManage: () -> Unit = {},
) {
    val context = LocalContext.current
    val sourceState by sourceViewModel.uiState.collectAsStateWithLifecycle()
    val quickAdd by sourceViewModel.quickAdd.collectAsStateWithLifecycle()
    val currentContext by rememberUpdatedState(context)
    val currentOnOpenSort by rememberUpdatedState(onOpenSort)
    val currentOnOpenRead by rememberUpdatedState(onOpenRead)
    val currentOnOpenRuleSub by rememberUpdatedState(onOpenRuleSub)
    val currentOnOpenFavorites by rememberUpdatedState(onOpenFavorites)
    val currentOnOpenLogin by rememberUpdatedState(onOpenLogin)
    val currentOnOpenSourceEdit by rememberUpdatedState(onOpenSourceEdit)

    LaunchedEffect(viewModel) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                is RssEffect.ShowMessage -> currentContext.toastOnUi(effect.message)
                is RssEffect.OpenSort -> {
                    currentOnOpenSort(effect.sourceUrl, effect.sortUrl, effect.key)
                }

                is RssEffect.OpenRead -> {
                    currentOnOpenRead(
                        effect.title,
                        effect.origin,
                        effect.link,
                        effect.openUrl,
                        effect.startPage
                    )
                }

                is RssEffect.OpenExternalUrl -> {
                    currentContext.openUrl(effect.url)
                }

                is RssEffect.OpenSourceEdit -> {
                    currentOnOpenSourceEdit(effect.sourceUrl)
                }

                is RssEffect.Login -> {
                    currentOnOpenLogin(effect.sourceUrl)
                }

                RssEffect.OpenRuleSub -> {
                    currentOnOpenRuleSub()
                }

                RssEffect.OpenFavorites -> {
                    currentOnOpenFavorites()
                }

                // 订阅源管理已并入订阅主页，不再从这里跳转独立管理页。
                RssEffect.OpenSourceManage -> Unit
            }
        }
    }

    RssScreen(
        state = sourceState,
        quickAdd = quickAdd,
        onIntent = sourceViewModel::onIntent,
        effects = sourceViewModel.effects,
        onOpenSource = { source ->
            viewModel.onIntent(RssIntent.OpenSource(source))
        },
        onRuleSub = { currentOnOpenRuleSub() },
        onFavorites = { currentOnOpenFavorites() },
        onEditSource = { source -> currentOnOpenSourceEdit(source.sourceUrl) },
        onLogin = { source -> currentOnOpenLogin(source.sourceUrl) },
        onAdvancedAdd = { currentOnOpenSourceEdit(null) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RssScreen(
    state: RssSourceUiState,
    quickAdd: RssQuickAddState = RssQuickAddState(),
    onIntent: (RssSourceIntent) -> Unit,
    effects: Flow<RssSourceEffect>,
    onOpenSource: (RssSource) -> Unit,
    onRuleSub: () -> Unit,
    onFavorites: () -> Unit,
    onEditSource: (RssSource) -> Unit,
    onLogin: (RssSource) -> Unit,
    onAdvancedAdd: () -> Unit,
) {
    val context = LocalContext.current
    val rules = state.items
    val selectedIds = state.selectedIds
    val inSelectionMode = selectedIds.isNotEmpty()
    val groups = state.groups

    val listState = rememberLazyListState()
    val hapticFeedback = LocalHapticFeedback.current
    val clipboardManager = LocalClipboard.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showDeleteRuleDialog by remember { mutableStateOf<RssSource?>(null) }
    var showUrlInput by remember { mutableStateOf(false) }
    var showFilePickerSheet by remember { mutableStateOf(false) }
    var showAddToGroupDialog by remember { mutableStateOf(false) }
    var showRemoveFromGroupDialog by remember { mutableStateOf(false) }
    var showGroupManageSheet by remember { mutableStateOf(false) }

    val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
        onIntent(RssSourceIntent.MoveItem(from.index, to.index))
        hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    LaunchedEffect(effects) {
        effects.collect { event ->
            when (event) {
                is RssSourceEffect.ShowSnackbar -> {
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = event.actionLabel,
                        withDismissAction = true
                    )
                    if (result == SnackbarResult.ActionPerformed && event.url != null) {
                        clipboardManager.setClipEntry(
                            ClipEntry(ClipData.newPlainText("url", event.url))
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            onIntent(RssSourceIntent.SaveSortOrder)
        }
    }

    val importDoc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let {
                context.contentResolver.openInputStream(it)?.use { stream ->
                    val text = stream.reader().readText()
                    onIntent(RssSourceIntent.Import(text))
                }
            }
        }
    )

    val exportDoc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { uri ->
            uri?.let { onIntent(RssSourceIntent.Export(it, rules, selectedIds)) }
        }
    )

    val allGroupLabel = stringResource(R.string.all)
    val filterLabel = state.groupFilterName ?: allGroupLabel
    val subtitleText = filterLabel

    val menuGroups = persistentListOf(
        AppActionGroup(
            id = "rss_home_commands",
            actions = persistentListOf(
                AppAction("batch_manage", stringResource(R.string.rss_batch_manage)),
                AppAction("group_manage", stringResource(R.string.group_manage)),
                AppAction("import_on_line", stringResource(R.string.import_on_line)),
                AppAction("import_local", stringResource(R.string.import_local)),
                AppAction("import_default_rule", stringResource(R.string.import_default_rule)),
            ),
        ),
        AppActionGroup(
            id = "rss_home_filter",
            actions = persistentListOf(
                AppAction(
                    "filter_all",
                    allGroupLabel,
                    selected = state.groupFilter == null,
                ),
                AppAction(
                    "filter_enabled",
                    stringResource(R.string.enabled),
                    selected = state.groupFilter == RssSourceViewModel.FILTER_ENABLED,
                ),
                AppAction(
                    "filter_disabled",
                    stringResource(R.string.disabled),
                    selected = state.groupFilter == RssSourceViewModel.FILTER_DISABLED,
                ),
                AppAction(
                    "filter_need_login",
                    stringResource(R.string.need_login),
                    selected = state.groupFilter == RssSourceViewModel.FILTER_LOGIN,
                ),
                AppAction(
                    "filter_no_group",
                    stringResource(R.string.no_group),
                    selected = state.groupFilter == RssSourceViewModel.FILTER_NO_GROUP,
                ),
            ),
        ),
        AppActionGroup(
            id = "rss_home_groups",
            actions = groups.map { group ->
                val id = "${RssSourceViewModel.PREFIX_GROUP}$group"
                AppAction(id = id, label = group, selected = state.groupFilter == id)
            }.toImmutableList(),
        ),
    )

    val onMenuAction: (String) -> Unit = { id ->
        when {
            id == "batch_manage" -> {
                if (rules.isNotEmpty()) {
                    onIntent(RssSourceIntent.SetSelection(rules.map { it.id }.toSet()))
                }
            }

            id == "group_manage" -> showGroupManageSheet = true
            id == "import_on_line" -> showUrlInput = true
            id == "import_local" ->
                importDoc.launch(arrayOf("text/plain", "application/json"))

            id == "import_default_rule" -> onIntent(RssSourceIntent.ImportDefault)
            id == "filter_all" -> onIntent(RssSourceIntent.SetGroupFilter(null))
            id == "filter_enabled" ->
                onIntent(RssSourceIntent.SetGroupFilter(RssSourceViewModel.FILTER_ENABLED))

            id == "filter_disabled" ->
                onIntent(RssSourceIntent.SetGroupFilter(RssSourceViewModel.FILTER_DISABLED))

            id == "filter_need_login" ->
                onIntent(RssSourceIntent.SetGroupFilter(RssSourceViewModel.FILTER_LOGIN))

            id == "filter_no_group" ->
                onIntent(RssSourceIntent.SetGroupFilter(RssSourceViewModel.FILTER_NO_GROUP))

            id.startsWith(RssSourceViewModel.PREFIX_GROUP) ->
                onIntent(RssSourceIntent.SetGroupFilter(id))
        }
    }

    val pagerTopBarHost = LocalMainPagerTopBarHost.current
    val mainPageIndex = LocalMainPageIndex.current
    if (pagerTopBarHost != null) {
        MainPagerPageChromeEffect(
            host = pagerTopBarHost,
            pageIndex = mainPageIndex,
            subtitle = subtitleText,
            actions = {
                TopBarActionButton(
                    onClick = { onIntent(RssSourceIntent.SetSearchMode(!state.isSearch)) },
                    imageVector = AppIcons.Search,
                    contentDescription = stringResource(R.string.search),
                )
                AppActionMenu(
                    groups = menuGroups,
                    onAction = onMenuAction,
                ) {
                    AppIcon(
                        imageVector = AppIcons.MoreVert,
                        contentDescription = stringResource(R.string.more_menu),
                        modifier = this.modifier,
                    )
                }
            },
            bottomContent = {
                AnimatedVisibility(
                    visible = state.isSearch,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    SearchBar(
                        query = state.searchKey,
                        onQueryChange = { onIntent(RssSourceIntent.SetSearchQuery(it)) },
                        onSearch = { onIntent(RssSourceIntent.SetSearchQuery(it)) },
                        placeholder = stringResource(R.string.search_rss_source),
                        onClear = { onIntent(RssSourceIntent.SetSearchQuery("")) },
                    )
                }
            },
        )
    }

    // 横划模式下主壳已经渲染顶栏，这里只保留一个空顶栏占位，避免出现两层顶栏。
    val rssTopBarOverride: (@Composable () -> Unit)? = if (pagerTopBarHost != null) {
        {}
    } else null

    RssQuickAddSheet(
        state = quickAdd,
        onDismiss = { onIntent(RssSourceIntent.DismissQuickAdd) },
        onSave = { url, name -> onIntent(RssSourceIntent.SaveQuickAdd(url, name)) },
        onAdvanced = {
            onIntent(RssSourceIntent.DismissQuickAdd)
            onAdvancedAdd()
        },
    )

    SourceInputDialog(
        show = showUrlInput,
        title = stringResource(R.string.import_on_line),
        onDismissRequest = { showUrlInput = false },
        onConfirm = {
            showUrlInput = false
            onIntent(RssSourceIntent.Import(it))
        }
    )

    TextListInputDialog(
        show = showAddToGroupDialog,
        title = stringResource(R.string.add_group),
        hint = stringResource(R.string.group_name),
        suggestions = groups,
        onDismissRequest = { showAddToGroupDialog = false },
        onConfirm = { text ->
            onIntent(RssSourceIntent.AddSelectionToGroup(selectedIds, text))
            showAddToGroupDialog = false
            onIntent(RssSourceIntent.SetSelection(emptySet()))
        }
    )

    TextListInputDialog(
        show = showRemoveFromGroupDialog,
        title = stringResource(R.string.remove_group),
        hint = stringResource(R.string.group_name),
        suggestions = groups,
        onDismissRequest = { showRemoveFromGroupDialog = false },
        onConfirm = { text ->
            onIntent(RssSourceIntent.RemoveSelectionFromGroup(selectedIds, text))
            showRemoveFromGroupDialog = false
            onIntent(RssSourceIntent.SetSelection(emptySet()))
        }
    )

    GroupManageBottomSheet(
        show = showGroupManageSheet,
        groups = groups,
        onDismissRequest = { showGroupManageSheet = false },
        onUpdateGroup = { old, new -> onIntent(RssSourceIntent.UpdateGroup(old, new)) },
        onDeleteGroup = { onIntent(RssSourceIntent.DeleteGroup(it)) },
        onDeleteGroups = { onIntent(RssSourceIntent.DeleteGroups(it)) }
    )

    FilePickerSheet(
        show = showFilePickerSheet,
        onDismissRequest = { showFilePickerSheet = false },
        onSelectSysDir = {
            showFilePickerSheet = false
            exportDoc.launch("exportRssSource.json")
        },
        onUpload = {
            showFilePickerSheet = false
            onIntent(RssSourceIntent.Upload(selectedIds, rules))
        },
        allowExtensions = arrayOf("json")
    )

    BatchImportDialog(
        title = stringResource(R.string.import_rss_source),
        importState = state.importState,
        onDismissRequest = { onIntent(RssSourceIntent.CancelImport) },
        onToggleItem = { onIntent(RssSourceIntent.ToggleImportItem(it)) },
        onToggleAll = { onIntent(RssSourceIntent.ToggleImportAll(it)) },
        onUpdateItem = { index, source ->
            onIntent(RssSourceIntent.UpdateImportItem(index, source))
        },
        onConfirm = { onIntent(RssSourceIntent.SaveImportedRules) },
        itemTitle = { rule -> rule.sourceName },
        itemSubtitle = { rule -> rule.sourceUrl.takeIf { it.isNotBlank() } }
    )

    AppAlertDialog(
        data = showDeleteRuleDialog,
        onDismissRequest = { showDeleteRuleDialog = null },
        title = stringResource(R.string.delete),
        text = stringResource(R.string.sure_del),
        confirmText = stringResource(R.string.ok),
        onConfirm = { rule ->
            onIntent(RssSourceIntent.Delete(rule))
            showDeleteRuleDialog = null
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { showDeleteRuleDialog = null }
    )

    ListScaffold(
        title = stringResource(R.string.rss),
        subtitle = subtitleText,
        state = state,
        onBackClick = null,
        onSearchToggle = { active -> onIntent(RssSourceIntent.SetSearchMode(active)) },
        onSearchQueryChange = { onIntent(RssSourceIntent.SetSearchQuery(it)) },
        searchPlaceholder = stringResource(R.string.search_rss_source),
        contentWindowInsets = WindowInsets(0),
        topBarOverride = rssTopBarOverride,
        menuGroups = menuGroups,
        onMenuAction = onMenuAction,
        onClearSelection = { onIntent(RssSourceIntent.SetSelection(emptySet())) },
        selectionActions = SelectionActions(
            onClearSelection = { onIntent(RssSourceIntent.SetSelection(emptySet())) },
            onSelectAll = { onIntent(RssSourceIntent.SetSelection(rules.map { it.id }.toSet())) },
            onSelectInvert = {
                val allIds = rules.map { it.id }.toSet()
                onIntent(RssSourceIntent.SetSelection(allIds - selectedIds))
            },
            primaryAction = ActionItem(
                text = stringResource(R.string.delete),
                icon = Icons.Default.Delete,
                onClick = {
                    onIntent(RssSourceIntent.DeleteSelection(selectedIds))
                    onIntent(RssSourceIntent.SetSelection(emptySet()))
                }
            ),
            secondaryActions = listOf(
                ActionItem(text = stringResource(R.string.enable), onClick = {
                    onIntent(RssSourceIntent.EnableSelection(selectedIds))
                    onIntent(RssSourceIntent.SetSelection(emptySet()))
                }),
                ActionItem(text = stringResource(R.string.disable_selection), onClick = {
                    onIntent(RssSourceIntent.DisableSelection(selectedIds))
                    onIntent(RssSourceIntent.SetSelection(emptySet()))
                }),
                ActionItem(
                    text = stringResource(R.string.add_group),
                    onClick = { showAddToGroupDialog = true }
                ),
                ActionItem(
                    text = stringResource(R.string.remove_group),
                    onClick = { showRemoveFromGroupDialog = true }
                ),
                ActionItem(
                    text = stringResource(R.string.export),
                    onClick = { showFilePickerSheet = true }
                ),
                ActionItem(
                    text = stringResource(R.string.check_selected_interval),
                    onClick = {
                        onIntent(RssSourceIntent.CheckSelectedInterval(selectedIds, rules))
                    }
                ),
            ),
        ),
        onAddClick = { onIntent(RssSourceIntent.OpenQuickAdd) },
        snackbarHostState = snackbarHostState,
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = adaptiveContentPadding(
                top = paddingValues.calculateTopPadding(),
                bottom = 120.dp.coerceAtLeast(LocalBottomOverlayPadding.current)
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "rss_shortcuts") {
                RssShortcutRow(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    onRuleSub = onRuleSub,
                    onFavorites = onFavorites,
                )
            }

            if (rules.isEmpty()) {
                item(key = "rss_empty") {
                    RssEmptyState(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 48.dp),
                        filtered = state.searchKey.isNotBlank() ||
                            state.groupFilter != null
                    )
                }
            }

            items(rules, key = { it.id }) { item ->
                val subtitle = item.group?.takeIf { it.isNotBlank() }
                    ?: item.source.sourceUrl
                        .removePrefix("https://")
                        .removePrefix("http://")
                ReorderableSelectionItem(
                    state = reorderableState,
                    key = item.id,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    reorderIndex = rules.indexOf(item),
                    reorderItemCount = rules.size,
                    onMoveItem = { from, to ->
                        onIntent(RssSourceIntent.MoveItem(from, to))
                    },
                    title = item.name,
                    subtitle = subtitle,
                    isEnabled = item.isEnabled,
                    isSelected = selectedIds.contains(item.id),
                    inSelectionMode = inSelectionMode,
                    onToggleSelection = {
                        if (inSelectionMode) {
                            onIntent(RssSourceIntent.ToggleSelection(item.id))
                        } else {
                            onOpenSource(item.source)
                        }
                    },
                    leadingContent = {
                        SourceIcon(
                            path = item.source.sourceIcon,
                            sourceOrigin = item.source.sourceUrl,
                            modifier = Modifier.size(36.dp)
                        )
                    },
                    onEnabledChange = { enabled ->
                        onIntent(RssSourceIntent.Update(item.source.copy(enabled = enabled)))
                    },
                    onClickEdit = { onEditSource(item.source) },
                    dropdownContent = { dismiss ->
                        RoundDropdownMenuItem(
                            text = stringResource(R.string.to_top),
                            leadingIcon = {
                                AppIcon(
                                    imageVector = Icons.Default.VerticalAlignTop,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                dismiss()
                                onIntent(RssSourceIntent.TopSource(item.source))
                            }
                        )
                        if (!item.source.loginUrl.isNullOrBlank()) {
                            RoundDropdownMenuItem(
                                text = stringResource(R.string.login),
                                leadingIcon = {
                                    AppIcon(
                                        imageVector = Icons.AutoMirrored.Filled.Login,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    dismiss()
                                    onLogin(item.source)
                                }
                            )
                        }
                        RoundDropdownMenuItem(
                            text = stringResource(R.string.delete),
                            color = LegadoTheme.colorScheme.error,
                            leadingIcon = {
                                AppIcon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = LegadoTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                dismiss()
                                showDeleteRuleDialog = item.source
                            }
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun RssShortcutRow(
    modifier: Modifier = Modifier,
    onRuleSub: () -> Unit,
    onFavorites: () -> Unit,
) {
    val ruleSubscriptionLabel = stringResource(R.string.rule_subscription)
    val favoriteLabel = stringResource(R.string.favorite)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {
                    contentDescription = ruleSubscriptionLabel
                    role = Role.Button
                },
            onClick = onRuleSub
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(all = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AppIcon(
                    imageVector = Icons.Default.Subscriptions,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(12.dp))
                AppText(
                    text = ruleSubscriptionLabel,
                    style = LegadoTheme.typography.labelMediumEmphasized
                )
            }
        }
        GlassCard(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {
                    contentDescription = favoriteLabel
                    role = Role.Button
                },
            onClick = onFavorites
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(all = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AppIcon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(12.dp))
                AppText(
                    text = favoriteLabel,
                    style = LegadoTheme.typography.labelMediumEmphasized
                )
            }
        }
    }
}

@Composable
private fun RssEmptyState(
    modifier: Modifier = Modifier,
    filtered: Boolean,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppText(
            text = stringResource(
                if (filtered) R.string.rss_no_match else R.string.rss_empty_title
            ),
            style = LegadoTheme.typography.titleMedium
        )
        if (!filtered) {
            Spacer(modifier = Modifier.padding(top = 6.dp))
            AppText(
                text = stringResource(R.string.rss_empty_hint),
                style = LegadoTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = LegadoTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
