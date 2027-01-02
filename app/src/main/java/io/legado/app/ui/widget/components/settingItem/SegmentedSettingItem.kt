package io.legado.app.ui.widget.components.settingItem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.card.CompactCardCornerRadius
import io.legado.app.ui.widget.components.card.NormalCard
import io.legado.app.ui.widget.components.icon.AppIcon
import io.legado.app.ui.widget.components.text.AppText

/**
 * 2～4 个选项的分段选择器：把原本要展开下拉框才能看到的选项直接摊开，
 * 选中状态一眼可见，点一下即可切换。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TinySegmentedSettingItem(
    title: String,
    selectedValue: String,
    displayEntries: Array<String>,
    entryValues: Array<String>,
    modifier: Modifier = Modifier,
    description: String? = null,
    imageVector: ImageVector? = null,
    enabled: Boolean = true,
    onValueChange: (String) -> Unit,
) {
    val selectedIndex = entryValues.indexOf(selectedValue).coerceAtLeast(0)
    val alpha = if (enabled) 1f else 0.5f
    NormalCard(
        modifier = modifier
            .padding(bottom = 4.dp)
            .fillMaxWidth(),
        cornerRadius = CompactCardCornerRadius,
        containerColor = LegadoTheme.colorScheme.surfaceContainerLow.copy(alpha = alpha),
        contentColor = LegadoTheme.colorScheme.onSurface.copy(alpha = alpha),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                imageVector?.let {
                    AppIcon(
                        imageVector = it,
                        contentDescription = null,
                        tint = LegadoTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    AppText(
                        text = title,
                        style = LegadoTheme.typography.titleSmallEmphasized,
                        color = LegadoTheme.colorScheme.onSurface.copy(alpha = alpha),
                    )
                    description?.let {
                        AppText(
                            text = it,
                            style = LegadoTheme.typography.labelSmall,
                            color = LegadoTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                        )
                    }
                }
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                displayEntries.forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = index == selectedIndex,
                        onClick = {
                            if (enabled) {
                                entryValues.getOrNull(index)?.let(onValueChange)
                            }
                        },
                        enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = displayEntries.size,
                        ),
                        modifier = Modifier.weight(1f),
                        icon = {},
                        label = {
                            AppText(
                                text = label,
                                style = LegadoTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
    }
}
