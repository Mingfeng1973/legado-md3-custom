package io.legado.app.ui.widget.components.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import io.legado.app.R
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.AppTextField
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.modalBottomSheet.SheetAction
import io.legado.app.ui.widget.components.text.AppText
import io.legado.app.utils.isHex
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.ColorPicker
import top.yukonga.miuix.kmp.basic.ColorSpace

/**
 * 取色面板。
 *
 * @param windowPresentation 调用点位于独立窗口（如划词浮层 Popup）时置 true，强制面板用
 * 独立窗口呈现，避免被该窗口盖住；见 [AppModalBottomSheet]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorPickerSheet(
    show: Boolean,
    initialColor: Int,
    onDismissRequest: () -> Unit,
    onColorSelected: (Int) -> Unit,
    windowPresentation: Boolean = false,
) {
    var currentColor by remember { mutableStateOf(Color(initialColor)) }
    var hexInput by remember { mutableStateOf(initialColor.asHexColorString()) }
    var isHexInputError by remember { mutableStateOf(false) }

    LaunchedEffect(show, initialColor) {
        if (show) {
            currentColor = Color(initialColor)
            hexInput = initialColor.asHexColorString()
            isHexInputError = false
        }
    }

    val parsedHexColor = parseHexColor(hexInput)

    val compactLandscape = LocalConfiguration.current.let {
        it.screenHeightDp < 480 && it.screenWidthDp > it.screenHeightDp
    }
    val resetColor = {
        currentColor = Color.Transparent
        hexInput = "#00000000"
        isHexInputError = false
    }
    val saveEnabled = parsedHexColor != null && !isHexInputError
    val saveColor = {
        if (saveEnabled) {
            onColorSelected(currentColor.toArgb())
            onDismissRequest()
        }
    }

    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        windowPresentation = windowPresentation,
        title = if (compactLandscape) null else stringResource(R.string.select_color),
        startSheetAction = if (compactLandscape) null else SheetAction(
            onClick = resetColor,
            icon = Icons.Default.Restore,
            contentDescription = stringResource(R.string.reset),
        ),
        endSheetAction = if (compactLandscape) null else SheetAction(
            onClick = saveColor,
            icon = Icons.Default.Save,
            enabled = saveEnabled,
            contentDescription = stringResource(R.string.action_save),
        ),
    ) {
        val hexRow: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compactLandscape) 34.dp else 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(currentColor)
                        .border(
                            1.dp,
                            LegadoTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(8.dp)
                        )
                )
                Spacer(modifier = Modifier.width(10.dp))
                AppTextField(
                    value = hexInput,
                    onValueChange = { value ->
                        hexInput = normalizeHexInput(value)
                        val parsedColor = parseHexColor(hexInput)
                        if (parsedColor != null) {
                            currentColor = Color(parsedColor)
                            isHexInputError = false
                        } else {
                            isHexInputError = hexInput.isNotBlank()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.color_value),
                    singleLine = true,
                    isError = isHexInputError,
                    backgroundColor = LegadoTheme.colorScheme.surfaceContainerLow,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done
                    )
                )
            }
        }

        if (compactLandscape) {
            // 横屏高度很紧张：去掉大标题栏，把色板与十六进制/透明度信息并排，
            // 保证 8 行色板与下方透明度滑条都在可视区内。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PickerCompactActionButton(
                        icon = Icons.Default.Restore,
                        contentDescription = stringResource(R.string.reset),
                        enabled = true,
                        onClick = resetColor,
                    )
                    Text(
                        text = stringResource(R.string.select_color),
                        modifier = Modifier.weight(1f),
                        style = LegadoTheme.typography.titleMedium,
                        color = LegadoTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    PickerCompactActionButton(
                        icon = Icons.Default.Save,
                        contentDescription = stringResource(R.string.action_save),
                        enabled = saveEnabled,
                        onClick = saveColor,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    ColorPalette(
                        color = currentColor,
                        onColorChanged = { color ->
                            currentColor = color
                            hexInput = color.toArgb().asHexColorString()
                            isHexInputError = false
                        },
                        rows = 8,
                        hueColumns = 12,
                        modifier = Modifier.weight(1.12f),
                        showPreview = false
                    )
                    Column(
                        modifier = Modifier.weight(0.88f),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(currentColor)
                                    .border(
                                        1.dp,
                                        LegadoTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(9.dp)
                                    ),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "${stringResource(R.string.theme_manage_section_opacity)} " +
                                        "${(currentColor.alpha * 100f).roundToInt()}%",
                                    style = LegadoTheme.typography.labelSmall,
                                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = currentColor.toArgb().asHexColorString(),
                                    style = LegadoTheme.typography.labelSmall,
                                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        hexRow()
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ColorPalette(
                    color = currentColor,
                    onColorChanged = { color ->
                        currentColor = color
                        hexInput = color.toArgb().asHexColorString()
                        isHexInputError = false
                    },
                    rows = 8,
                    hueColumns = 12,
                    modifier = Modifier.fillMaxWidth(),
                    showPreview = false
                )

                Spacer(modifier = Modifier.height(20.dp))
                hexRow()
            }
        }
    }
}

@Composable
private fun PickerCompactActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (enabled) {
        LegadoTheme.colorScheme.onSurface
    } else {
        LegadoTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(LegadoTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.08f else 0.04f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun normalizeHexInput(input: String): String {
    val trimmed = input.trim().uppercase()
    return if (trimmed.startsWith("#")) {
        "#${trimmed.removePrefix("#")}"
    } else {
        trimmed
    }
}

private fun parseHexColor(input: String): Int? {
    val hex = input.trim().removePrefix("#")
    if (hex.length !in setOf(6, 8) || !hex.isHex()) return null
    val argb = if (hex.length == 6) "FF$hex" else hex
    return argb.toLong(16).toInt()
}

private fun Int.asHexColorString(): String =
    "#${Integer.toHexString(this).uppercase().padStart(8, '0')}"
