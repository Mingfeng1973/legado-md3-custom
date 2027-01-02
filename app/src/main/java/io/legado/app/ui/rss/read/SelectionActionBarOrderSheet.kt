package io.legado.app.ui.rss.read

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.button.series.SmallPlainButton
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.modalBottomSheet.MochiSheetLayout
import io.legado.app.ui.widget.components.text.AppText

/**
 * 选中文本工具条顺序设置：列出可排序的项目，用上移/下移调整，
 * 每次调整立即写入 [SelectionActionBarOrder]，下一次长按选中文字就按新顺序显示。
 */
@Composable
fun SelectionActionBarOrderSheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var entries by remember(show) {
        mutableStateOf(SelectionActionBarOrder.entries(context))
    }
    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.selection_action_bar_order_title),
        mochiLayout = MochiSheetLayout.FitContent,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AppText(
                text = stringResource(R.string.selection_action_bar_order_summary),
                style = LegadoTheme.typography.bodyMedium,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
            entries.forEachIndexed { index, entry ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppText(
                        text = stringResource(entry.labelRes),
                        style = LegadoTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            val moved = entries.swap(index, index - 1)
                            entries = moved
                            SelectionActionBarOrder.save(context, moved)
                        },
                        enabled = index > 0,
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = stringResource(R.string.move_up),
                        )
                    }
                    IconButton(
                        onClick = {
                            val moved = entries.swap(index, index + 1)
                            entries = moved
                            SelectionActionBarOrder.save(context, moved)
                        },
                        enabled = index < entries.lastIndex,
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = stringResource(R.string.move_down),
                        )
                    }
                }
            }
            AppText(
                text = stringResource(R.string.selection_action_bar_order_note),
                style = LegadoTheme.typography.labelMedium,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
            SmallPlainButton(
                onClick = {
                    SelectionActionBarOrder.reset(context)
                    entries = SelectionActionBarOrder.defaultEntries()
                },
                text = stringResource(R.string.reset),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

private fun List<SelectionActionBarOrder.Entry>.swap(from: Int, to: Int): List<SelectionActionBarOrder.Entry> {
    if (from !in indices || to !in indices) return this
    return toMutableList().apply {
        val moved = removeAt(from)
        add(to, moved)
    }
}
