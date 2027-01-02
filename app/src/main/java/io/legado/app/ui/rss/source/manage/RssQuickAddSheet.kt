package io.legado.app.ui.rss.source.manage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.AppTextField
import io.legado.app.ui.widget.components.button.series.MediumTonalButton
import io.legado.app.ui.widget.components.button.series.SmallPlainButton
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.modalBottomSheet.MochiSheetLayout
import io.legado.app.ui.widget.components.text.AppText

/**
 * 面向普通用户的快速添加订阅面板：只要求 RSS / Atom 链接和可选名称，
 * 自动探测页面里的 feed 地址和标题；复杂解析规则收进「高级」入口。
 */
@Composable
fun RssQuickAddSheet(
    state: RssQuickAddState,
    onDismiss: () -> Unit,
    onSave: (url: String, name: String) -> Unit,
    onAdvanced: () -> Unit,
) {
    var url by rememberSaveable(state.visible) { mutableStateOf("") }
    var name by rememberSaveable(state.visible) { mutableStateOf("") }
    AppModalBottomSheet(
        show = state.visible,
        onDismissRequest = { if (!state.loading) onDismiss() },
        title = stringResource(R.string.rss_quick_add_title),
        mochiLayout = MochiSheetLayout.FitContent,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppText(
                text = stringResource(R.string.rss_quick_add_desc),
                style = LegadoTheme.typography.bodyMedium,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
            AppTextField(
                value = url,
                onValueChange = { url = it },
                label = stringResource(R.string.rss_quick_add_url),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.loading,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                ),
            )
            AppTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.rss_quick_add_name_hint),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.loading,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
            state.error?.let { message ->
                AppText(
                    text = message,
                    style = LegadoTheme.typography.labelMedium,
                    color = LegadoTheme.colorScheme.error,
                )
            }
            MediumTonalButton(
                onClick = { onSave(url, name) },
                enabled = url.isNotBlank() && !state.loading,
                text = stringResource(
                    if (state.loading) R.string.rss_quick_add_loading
                    else R.string.rss_quick_add_confirm
                ),
                containerColor = LegadoTheme.colorScheme.primary,
                contentColor = LegadoTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth(),
            )
            SmallPlainButton(
                onClick = onAdvanced,
                enabled = !state.loading,
                text = stringResource(R.string.rss_quick_add_advanced),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
