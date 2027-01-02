package io.legado.app.ui.config

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import io.legado.app.R
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.theme.adaptiveContentPadding
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.SectionTitle
import io.legado.app.ui.widget.components.SplicedColumnGroup
import io.legado.app.ui.widget.components.settingItem.ClickableSettingItem
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.ui.widget.components.topbar.GlassMediumFlexibleTopAppBar
import io.legado.app.ui.widget.components.topbar.GlassTopAppBarDefaults
import io.legado.app.ui.widget.components.topbar.TopBarNavigationButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigNavScreen(
    onBackClick: () -> Unit,
    onNavigateToOther: () -> Unit,
    onNavigateToRead: () -> Unit,
    onNavigateToManga: () -> Unit,
    onNavigateToReadAloud: () -> Unit,
    onNavigateToCover: () -> Unit,
    onNavigateToTheme: () -> Unit,
    onNavigateToBackup: () -> Unit,
    onNavigateToAi: () -> Unit,
    onNavigateToDownloadCache: () -> Unit,
    onNavigateToTranslation: () -> Unit,
    onNavigateToLab: () -> Unit,
    onNavigateToPrivate: () -> Unit,
    onNavigateToBubble: () -> Unit,
    onSearchSettings: () -> Unit,
) {
    val scrollBehavior = GlassTopAppBarDefaults.defaultScrollBehavior()

    val groups = listOf(
        ConfigGroup(
            titleRes = R.string.settings_group_reading_display,
            entries = listOf(
                ConfigEntry(R.string.theme_setting, R.string.theme_setting_summary, Icons.Outlined.Palette, onNavigateToTheme),
                ConfigEntry(R.string.read_config, R.string.read_config_summary, Icons.Outlined.AutoStories, onNavigateToRead),
                ConfigEntry(R.string.manga_config, R.string.manga_config_summary, Icons.Outlined.PhotoLibrary, onNavigateToManga),
                ConfigEntry(R.string.aloud_config, R.string.aloud_config_summary, Icons.Outlined.RecordVoiceOver, onNavigateToReadAloud),
                ConfigEntry(R.string.cover_config, R.string.cover_config_summary, Icons.Outlined.Image, onNavigateToCover),
                ConfigEntry(R.string.bubble_config, R.string.bubble_config_entry_summary, Icons.Outlined.ChatBubbleOutline, onNavigateToBubble),
            ),
        ),
        ConfigGroup(
            titleRes = R.string.settings_group_ai_language,
            entries = listOf(
                ConfigEntry(R.string.ai_config, R.string.ai_config_summary, Icons.Outlined.SmartToy, onNavigateToAi),
                ConfigEntry(R.string.translation_config, R.string.translation_config_summary, Icons.Outlined.Translate, onNavigateToTranslation),
            ),
        ),
        ConfigGroup(
            titleRes = R.string.settings_group_data_sync,
            entries = listOf(
                ConfigEntry(R.string.download_cache_config, R.string.download_cache_config_summary, Icons.Outlined.CloudDownload, onNavigateToDownloadCache),
                ConfigEntry(R.string.backup_restore, R.string.backup_restore_summary, Icons.Outlined.Backup, onNavigateToBackup),
            ),
        ),
        ConfigGroup(
            titleRes = R.string.settings_group_system_advanced,
            entries = listOf(
                ConfigEntry(R.string.privacy, R.string.privacy_summary, Icons.Outlined.Lock, onNavigateToPrivate),
                ConfigEntry(R.string.other_setting, R.string.other_setting_summary, Icons.Outlined.Settings, onNavigateToOther),
                ConfigEntry(R.string.lab_setting, R.string.lab_setting_summary, Icons.Outlined.Science, onNavigateToLab),
            ),
        ),
    )

    AppScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            GlassMediumFlexibleTopAppBar(
                title = stringResource(R.string.setting),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    TopBarNavigationButton(onClick = onBackClick)
                },
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = adaptiveContentPadding(
                top = paddingValues.calculateTopPadding(),
                bottom = 120.dp
            )
        ) {
            item(key = "settings-search") {
                SettingsSearchEntry(
                    onClick = dropUnlessResumed(block = onSearchSettings),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            groups.forEachIndexed { groupIndex, group ->
                item(key = "group-title-$groupIndex") {
                    SectionTitle(stringResource(group.titleRes))
                }
                item(key = "group-$groupIndex") {
                    SplicedColumnGroup {
                        group.entries.forEach { entry ->
                            ClickableSettingItem(
                                title = stringResource(entry.titleRes),
                                description = stringResource(entry.descriptionRes),
                                imageVector = entry.icon,
                                onClick = entry.onClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchEntry(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(LegadoTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = LegadoTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        AppText(
            text = stringResource(R.string.settings_home_search_hint),
            style = LegadoTheme.typography.bodyLarge,
            color = LegadoTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class ConfigEntry(
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

private data class ConfigGroup(
    @param:StringRes val titleRes: Int,
    val entries: List<ConfigEntry>,
)
