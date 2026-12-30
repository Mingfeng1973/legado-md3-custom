package io.legado.app.ui.book.read

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.help.config.ReadStyleResolver
import io.legado.app.model.ReadBook
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.dialog.ColorPickerSheet
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.utils.ChineseUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 同一本书的“注释对照”面板：屏幕右侧的小圆按钮切换，底部半屏以内显示任意章节纯文本。
 * 面板内有调色按钮，可即时改按钮色与面板色（本次阅读会话有效）。
 */
@Composable
fun AnnotationDrawer(
    onLoadChapter: suspend (Int) -> Pair<String, String>,
    readFabColor: () -> Int,
    readPanelColor: () -> Int,
    readTextColor: () -> Int,
    onSaveColor: (Boolean, Int) -> Unit,
    onSaveTextColor: (Int) -> Unit,
    readFontSize: () -> Int,
    readFontWeight: () -> Int,
    onSaveFontSize: (Int) -> Unit,
    onSaveFontWeight: (Int) -> Unit,
    mainChapterIndex: Int,
    showPanel: Boolean,
    onShowPanelChange: (Boolean) -> Unit,
    panelHeight: Dp = 300.dp,
) {
    val isNight = ReadStyleResolver.isNightTheme()
    // 从持久化设置读色（未设置时回退菜单配色）；切换日/夜主题时重新读取
    var fabColorInt by remember { mutableIntStateOf(readFabColor()) }
    var panelColorInt by remember { mutableIntStateOf(readPanelColor()) }
    var textColorInt by remember { mutableIntStateOf(readTextColor()) }
    var fontSize by remember { mutableIntStateOf(readFontSize()) }
    var fontWeight by remember { mutableIntStateOf(readFontWeight()) }
    LaunchedEffect(isNight) {
        fabColorInt = readFabColor()
        panelColorInt = readPanelColor()
        textColorInt = readTextColor()
        fontSize = readFontSize()
        fontWeight = readFontWeight()
    }
    var showPicker by remember { mutableStateOf(false) }
    // 0=按钮色 1=面板色 2=文字色
    var pickerTarget by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchBody by remember { mutableStateOf("") }
    var searchTarget by remember { mutableIntStateOf(-1) }

    Box(Modifier.fillMaxSize()) {
        if (showPanel) {
            AnnotationPanel(
                fabColorInt = fabColorInt,
                panelColorInt = panelColorInt,
                textColorInt = textColorInt,
                fontSize = fontSize,
                fontWeight = fontWeight,
                onOpenSettings = { showSettings = true },
                onOpenSearch = { text -> searchBody = text; showSearch = true },
                searchTarget = searchTarget,
                onSearchTargetConsumed = { searchTarget = -1 },
                onLoadChapter = onLoadChapter,
                mainChapterIndex = mainChapterIndex,
                panelHeight = panelHeight,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        AnnotationFab(
            expanded = showPanel,
            panelHeight = panelHeight,
            colorInt = fabColorInt,
            onClick = { onShowPanelChange(!showPanel) },
            modifier = Modifier.align(Alignment.BottomEnd),
        )
    }

    if (showSearch) {
        AnnotationSearchDialog(
            body = searchBody,
            onDismiss = { showSearch = false },
            onPick = { target -> showSearch = false; searchTarget = target },
        )
    }

    ColorPickerSheet(
        show = showPicker,
        initialColor = when (pickerTarget) {
            0 -> fabColorInt
            1 -> panelColorInt
            else -> effectiveTextColor(panelColorInt, textColorInt)
        },
        onDismissRequest = { showPicker = false },
        onColorSelected = { color ->
            when (pickerTarget) {
                0 -> {
                    fabColorInt = color
                    onSaveColor(true, color)
                }
                1 -> {
                    panelColorInt = color
                    onSaveColor(false, color)
                }
                else -> {
                    textColorInt = color
                    onSaveTextColor(color)
                }
            }
            showPicker = false
        },
    )

    if (showSettings) {
        val compactSettingsLandscape = LocalConfiguration.current.let {
            it.screenHeightDp < 480 && it.screenWidthDp > it.screenHeightDp
        }
        AppModalBottomSheet(
            show = true,
            onDismissRequest = { showSettings = false },
            title = if (compactSettingsLandscape) null else stringResource(R.string.annotation_settings_title),
        ) {
            AnnotationSettingsPanel(
                fabColorInt = fabColorInt,
                panelColorInt = panelColorInt,
                textColorInt = textColorInt,
                fontSize = fontSize,
                fontWeight = fontWeight,
                showCompactTitle = compactSettingsLandscape,
                onPickColor = { target ->
                    pickerTarget = target
                    showPicker = true
                },
                onFontSizeChange = { fontSize = it },
                onFontSizeChangeFinished = { onSaveFontSize(fontSize) },
                onFontWeightChange = {
                    fontWeight = it
                    onSaveFontWeight(it)
                },
            )
        }
    }
}

@Composable
private fun AnnotationSettingsPanel(
    fabColorInt: Int,
    panelColorInt: Int,
    textColorInt: Int,
    fontSize: Int,
    fontWeight: Int,
    onPickColor: (Int) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onFontSizeChangeFinished: () -> Unit,
    onFontWeightChange: (Int) -> Unit,
    showCompactTitle: Boolean = false,
) {
    val compactLandscape = LocalConfiguration.current.let {
        it.screenHeightDp < 480 && it.screenWidthDp > it.screenHeightDp
    }
    val scrollState = rememberScrollState()
    if (compactLandscape) {
        // 横屏改成一张横向铺开的紧凑设置卡：颜色三项并排，下面用左标签+右控件对齐，
        // 避免两张卡片一高一矮留下大片空白，也让弹窗高度明显缩小。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(bottom = 4.dp),
        ) {
            if (showCompactTitle) {
                Text(
                    text = stringResource(R.string.annotation_settings_title),
                    style = LegadoTheme.typography.titleSmall,
                    color = LegadoTheme.colorScheme.onSurface,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
                )
            }
            AnnotationCompactLandscapeSettingsCard(
                fabColorInt = fabColorInt,
                panelColorInt = panelColorInt,
                textColorInt = textColorInt,
                fontSize = fontSize,
                fontWeight = fontWeight,
                onPickColor = onPickColor,
                onFontSizeChange = onFontSizeChange,
                onFontSizeChangeFinished = onFontSizeChangeFinished,
                onFontWeightChange = onFontWeightChange,
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(bottom = 8.dp),
        ) {
            AnnotationColorSettingsCard(
                fabColorInt = fabColorInt,
                panelColorInt = panelColorInt,
                textColorInt = textColorInt,
                onPickColor = onPickColor,
            )
            Spacer(Modifier.height(10.dp))
            AnnotationTypographySettingsCard(
                fontSize = fontSize,
                fontWeight = fontWeight,
                onFontSizeChange = onFontSizeChange,
                onFontSizeChangeFinished = onFontSizeChangeFinished,
                onFontWeightChange = onFontWeightChange,
            )
        }
    }
}

@Composable
private fun AnnotationCompactLandscapeSettingsCard(
    fabColorInt: Int,
    panelColorInt: Int,
    textColorInt: Int,
    fontSize: Int,
    fontWeight: Int,
    onPickColor: (Int) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onFontSizeChangeFinished: () -> Unit,
    onFontWeightChange: (Int) -> Unit,
) {
    val outlineVariant = LegadoTheme.colorScheme.outlineVariant
    val labelWidth = 84.dp
    AnnotationSettingsCard {
        // 颜色：三个等宽色块并排，点击区域仍是整块。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnnotationColorTile(
                label = stringResource(R.string.annotation_fab_color),
                color = Color(fabColorInt),
                onClick = { onPickColor(0) },
                modifier = Modifier.weight(1f),
            )
            SettingsVerticalDivider(outlineVariant)
            AnnotationColorTile(
                label = stringResource(R.string.annotation_panel_color),
                color = Color(panelColorInt),
                onClick = { onPickColor(1) },
                modifier = Modifier.weight(1f),
            )
            SettingsVerticalDivider(outlineVariant)
            AnnotationColorTile(
                label = stringResource(R.string.annotation_text_color),
                color = Color(effectiveTextColor(panelColorInt, textColorInt)),
                onClick = { onPickColor(2) },
                modifier = Modifier.weight(1f),
            )
        }
        SettingsDivider(outlineVariant, startPadding = 0)
        // 字号
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.annotation_font_size, fontSize),
                style = LegadoTheme.typography.bodyMedium,
                color = LegadoTheme.colorScheme.onSurface,
                modifier = Modifier.width(labelWidth),
            )
            CompactChapterSlider(
                value = fontSize.toFloat(),
                valueRange = 16f..30f,
                onValueChange = { onFontSizeChange(it.roundToInt().coerceIn(16, 30)) },
                onValueChangeFinished = onFontSizeChangeFinished,
                activeColor = LegadoTheme.colorScheme.primary,
                inactiveColor = LegadoTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.weight(1f),
            )
        }
        SettingsDivider(outlineVariant, startPadding = 12)
        // 字重
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.annotation_font_weight),
                style = LegadoTheme.typography.bodyMedium,
                color = LegadoTheme.colorScheme.onSurface,
                modifier = Modifier.width(labelWidth),
            )
            val weights = listOf(
                0 to R.string.annotation_weight_follow,
                1 to R.string.annotation_weight_normal,
                2 to R.string.annotation_weight_bold,
                3 to R.string.annotation_weight_light,
            )
            val trackColor = LegadoTheme.colorScheme.surfaceContainerHighest
            val selectedBg = LegadoTheme.colorScheme.primaryContainer
            val selectedFg = LegadoTheme.colorScheme.onPrimaryContainer
            val unselectedFg = LegadoTheme.colorScheme.onSurfaceVariant
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(trackColor)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                weights.forEach { (value, labelRes) ->
                    val selected = fontWeight == value
                    val itemShape = RoundedCornerShape(9.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(itemShape)
                            .background(if (selected) selectedBg else Color.Transparent)
                            .clickable { onFontWeightChange(value) }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = LegadoTheme.typography.labelSmall,
                            color = if (selected) selectedFg else unselectedFg,
                            fontWeight = if (selected) {
                                androidx.compose.ui.text.font.FontWeight.SemiBold
                            } else {
                                androidx.compose.ui.text.font.FontWeight.Normal
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        SettingsDivider(outlineVariant, startPadding = 12)
        // 字体信息
        val rawFont = io.legado.app.help.config.ReadBookConfig.textFont
        val decodedFont = try {
            java.net.URLDecoder.decode(rawFont, "UTF-8")
        } catch (e: Exception) {
            rawFont
        }
        val fontName = decodedFont.takeIf { it.isNotBlank() }
            ?.let { java.io.File(it).name }
            ?.let { if (it.length > 24) it.take(24) + "…" else it }
            ?: stringResource(R.string.annotation_font_follow_system)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(LegadoTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Aa",
                    style = LegadoTheme.typography.labelSmall,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.annotation_font_follow, fontName),
                style = LegadoTheme.typography.bodySmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AnnotationColorTile(
    label: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val alphaPercent = (color.alpha * 100f).roundToInt().coerceIn(0, 100)
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(LegadoTheme.colorScheme.surfaceContainerHighest)
                .border(1.dp, LegadoTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(0.8.dp, LegadoTheme.colorScheme.outline.copy(alpha = 0.45f), CircleShape),
            )
        }
        Spacer(Modifier.width(7.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = LegadoTheme.typography.bodySmall,
                color = LegadoTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$alphaPercent%",
                style = LegadoTheme.typography.labelSmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = LegadoTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun SettingsVerticalDivider(color: Color) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(30.dp)
            .background(color.copy(alpha = 0.6f)),
    )
}

@Composable
private fun AnnotationColorSettingsCard(
    fabColorInt: Int,
    panelColorInt: Int,
    textColorInt: Int,
    onPickColor: (Int) -> Unit,
) {
    val outlineVariant = LegadoTheme.colorScheme.outlineVariant
    AnnotationSettingsCard {
        AnnotationColorRow(
            label = stringResource(R.string.annotation_fab_color),
            color = Color(fabColorInt),
            onClick = { onPickColor(0) },
        )
        SettingsDivider(outlineVariant, startPadding = 58)
        AnnotationColorRow(
            label = stringResource(R.string.annotation_panel_color),
            color = Color(panelColorInt),
            onClick = { onPickColor(1) },
        )
        SettingsDivider(outlineVariant, startPadding = 58)
        AnnotationColorRow(
            label = stringResource(R.string.annotation_text_color),
            color = Color(effectiveTextColor(panelColorInt, textColorInt)),
            onClick = { onPickColor(2) },
        )
    }
}

@Composable
private fun AnnotationTypographySettingsCard(
    fontSize: Int,
    fontWeight: Int,
    onFontSizeChange: (Int) -> Unit,
    onFontSizeChangeFinished: () -> Unit,
    onFontWeightChange: (Int) -> Unit,
) {
    val outlineVariant = LegadoTheme.colorScheme.outlineVariant
    AnnotationSettingsCard {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = stringResource(R.string.annotation_font_size, fontSize),
                style = LegadoTheme.typography.bodyMedium,
                color = LegadoTheme.colorScheme.onSurface,
            )
            CompactChapterSlider(
                value = fontSize.toFloat(),
                valueRange = 16f..30f,
                onValueChange = { onFontSizeChange(it.roundToInt().coerceIn(16, 30)) },
                onValueChangeFinished = onFontSizeChangeFinished,
                activeColor = LegadoTheme.colorScheme.primary,
                inactiveColor = LegadoTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SettingsDivider(outlineVariant, startPadding = 12)
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = stringResource(R.string.annotation_font_weight),
                style = LegadoTheme.typography.bodyMedium,
                color = LegadoTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            val weights = listOf(
                0 to R.string.annotation_weight_follow,
                1 to R.string.annotation_weight_normal,
                2 to R.string.annotation_weight_bold,
                3 to R.string.annotation_weight_light,
            )
            val trackColor = LegadoTheme.colorScheme.surfaceContainerHighest
            val selectedBg = LegadoTheme.colorScheme.primaryContainer
            val selectedFg = LegadoTheme.colorScheme.onPrimaryContainer
            val unselectedFg = LegadoTheme.colorScheme.onSurfaceVariant
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(trackColor)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                weights.forEach { (value, labelRes) ->
                    val selected = fontWeight == value
                    val itemShape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(itemShape)
                            .background(if (selected) selectedBg else Color.Transparent)
                            .clickable { onFontWeightChange(value) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = LegadoTheme.typography.labelSmall,
                            color = if (selected) selectedFg else unselectedFg,
                            fontWeight = if (selected) {
                                androidx.compose.ui.text.font.FontWeight.SemiBold
                            } else {
                                androidx.compose.ui.text.font.FontWeight.Normal
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        SettingsDivider(outlineVariant, startPadding = 12)
        val rawFont = io.legado.app.help.config.ReadBookConfig.textFont
        val decodedFont = try {
            java.net.URLDecoder.decode(rawFont, "UTF-8")
        } catch (e: Exception) {
            rawFont
        }
        val fontName = decodedFont.takeIf { it.isNotBlank() }
            ?.let { java.io.File(it).name }
            ?.let { if (it.length > 24) it.take(24) + "…" else it }
            ?: stringResource(R.string.annotation_font_follow_system)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(LegadoTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Aa",
                    style = LegadoTheme.typography.labelMedium,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                text = stringResource(R.string.annotation_font_follow, fontName),
                style = LegadoTheme.typography.bodySmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AnnotationSettingsCard(
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LegadoTheme.colorScheme.surfaceContainerHigh)
            .border(0.8.dp, LegadoTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), shape),
        content = content,
    )
}

@Composable
private fun AnnotationColorRow(
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    val alphaPercent = (color.alpha * 100f).roundToInt().coerceIn(0, 100)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 外圈提供稳定底色，内圈直接绘制用户原色（含 alpha），不固化透明度。
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(LegadoTheme.colorScheme.surfaceContainerHighest)
                .border(1.dp, LegadoTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(25.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(0.8.dp, LegadoTheme.colorScheme.outline.copy(alpha = 0.45f), CircleShape),
            )
        }
        Spacer(Modifier.width(10.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = LegadoTheme.typography.bodyMedium,
                color = LegadoTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "$alphaPercent%",
                style = LegadoTheme.typography.labelSmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = LegadoTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsDivider(
    color: Color,
    startPadding: Int,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding.dp)
            .height(1.dp)
            .background(color.copy(alpha = 0.6f)),
    )
}

@Composable
private fun AnnotationFab(
    expanded: Boolean,
    panelHeight: Dp,
    colorInt: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fabColor = Color(colorInt)
    val fabContent = if (fabColor.luminance() > 0.5f) Color.Black else Color.White
    val fabBorder = if (fabColor.luminance() > 0.5f) Color.Black.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.8f)
    Box(
        modifier = modifier
            .padding(end = 12.dp, bottom = if (expanded) panelHeight + 20.dp else 44.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(fabColor)
            .border(1.5.dp, fabBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.annotation_fab_label),
            style = LegadoTheme.typography.labelSmall,
            color = fabContent,
        )
    }
}

/** 注释文字颜色：已设置则用设置色，否则自动按面板深浅取黑/白 */
private fun effectiveTextColor(panelColorInt: Int, textColorInt: Int): Int =
    if (textColorInt != 0) textColorInt
    else if (Color(panelColorInt).luminance() > 0.5f) Color.Black.toArgb()
    else Color.White.toArgb()

@Composable
private fun AnnotationPanel(
    fabColorInt: Int,
    panelColorInt: Int,
    textColorInt: Int,
    fontSize: Int,
    fontWeight: Int,
    onOpenSettings: () -> Unit,
    onOpenSearch: (String) -> Unit,
    searchTarget: Int,
    onSearchTargetConsumed: () -> Unit,
    onLoadChapter: suspend (Int) -> Pair<String, String>,
    mainChapterIndex: Int,
    panelHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val chapterCount = ReadBook.chapterSize.coerceAtLeast(0)
    var chapterIndex by remember { mutableIntStateOf(ReadBook.durChapterIndex.coerceAtLeast(0)) }
    // 滑块用独立的浮点状态，避免拖动时被 roundToInt 拽回原位导致拖不动
    var sliderValue by remember { mutableFloatStateOf(ReadBook.durChapterIndex.coerceAtLeast(0).toFloat()) }
    var content by remember { mutableStateOf("") }
    var chapterTitle by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var loadGeneration by remember { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()
    // 正文已按换行/分段缩进重新排版，搜索定位需要向该 View 查询"原文字符索引 → 行 y"。
    val bodyViewHolder = remember {
        arrayOfNulls<io.legado.app.ui.widget.image.JustifiedTextView>(1)
    }

    fun load(index: Int) {
        if (chapterCount <= 0) {
            content = ""
            loading = false
            return
        }
        val generation = ++loadGeneration
        loading = true
        scope.launch {
            val (title, text) = onLoadChapter(index)
            // 只让最新一次请求生效，避免并发时旧章节覆盖新章节
            if (generation == loadGeneration) {
                chapterTitle = title
                content = text
                scrollState.animateScrollTo(0)
                loading = false
            }
        }
    }

    // 正文文本（去掉 img 标签、重复标题），供显示与搜索跳转共用
    val normalized = content.replace(Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE), "[图片]")
    val body = when {
        loading -> stringResource(R.string.annotation_loading)
        content.isBlank() -> stringResource(R.string.annotation_empty)
        else -> if (chapterTitle.isNotBlank() && normalized.trimStart().startsWith(chapterTitle)) {
            normalized.trimStart().removePrefix(chapterTitle)
        } else normalized
    }

    LaunchedEffect(Unit) { load(chapterIndex) }

    // 搜索结果选中后：用渲染后的行位置精确滚动（不再用字符占比估算）
    LaunchedEffect(searchTarget) {
        if (searchTarget >= 0 && body.isNotBlank()) {
            kotlinx.coroutines.delay(100)
            val max = scrollState.maxValue
            if (max > 0) {
                val targetY = bodyViewHolder[0]?.yForTextIndex(searchTarget)
                val target = targetY?.roundToInt() ?: (max * (
                        searchTarget.toFloat() / body.length.coerceAtLeast(1)
                        )).toInt()
                scrollState.animateScrollTo(target.coerceIn(0, max))
            }
            onSearchTargetConsumed()
        }
    }

    // 主窗口翻章时，小窗延迟跟随：等用户真停在新章再切，避免滑过头又滑回导致来回跳
    LaunchedEffect(mainChapterIndex) {
        delay(500)
        // LaunchedEffect 在新值到来时会取消旧协程，能走到这里说明用户已停在这一章 500ms
        if (mainChapterIndex != chapterIndex) {
            chapterIndex = mainChapterIndex
            sliderValue = mainChapterIndex.toFloat()
            load(mainChapterIndex)
        }
    }

    val panelColor = Color(panelColorInt)
    // 保留用户设置的面板色与透明度，不合成、不改写 alpha。
    val autoContent = if (panelColor.luminance() > 0.5f) Color.Black else Color.White
    val panelContent = if (textColorInt != 0) Color(textColorInt) else autoContent
    val secondaryContent = panelContent.copy(alpha = 0.68f)
    val accentColor = Color(fabColorInt)
    val sheetShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(panelHeight)
            .shadow(14.dp, sheetShape, clip = false)
            .clip(sheetShape)
            .background(panelColor)
            .border(0.8.dp, panelContent.copy(alpha = 0.10f), sheetShape)
            .padding(horizontal = 16.dp),
    ) {
        if (ReadBook.book == null || chapterCount <= 0) {
            Text(
                text = stringResource(R.string.annotation_no_book),
                modifier = Modifier.fillMaxWidth().height(120.dp).padding(16.dp),
                style = LegadoTheme.typography.bodyMedium,
                color = panelContent,
            )
        } else {
            // 章节标题只占一行，尽量窄；章节进度放在同一行右侧，省掉一整行高度。
            val titleDensity = androidx.compose.ui.platform.LocalDensity.current
            val titleSize = with(titleDensity) {
                (fontSize - 4).coerceAtLeast(14).dp.toSp()
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = chapterTitle,
                    style = LegadoTheme.typography.titleSmall.copy(
                        fontSize = titleSize,
                        lineHeight = titleSize * 1.2f,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    ),
                    color = panelContent,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.annotation_chapter_progress, chapterIndex + 1, chapterCount),
                    style = LegadoTheme.typography.labelSmall,
                    color = secondaryContent,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            // 字体跟随主窗；字重变化时重新加载 Typeface
            val bodyTypeface = androidx.compose.runtime.remember(fontWeight) {
                val cfg = io.legado.app.help.config.ReadBookConfig
                val weight = when (fontWeight) {
                    1 -> 400; 2 -> 700; 3 -> 300
                    else -> cfg.textBold
                }
                io.legado.app.feature.reader.platform.ReaderAndroidPaintFactory.loadTypeface(
                    cfg.textFont, weight, false,
                    when (cfg.systemTypefaces) { 1 -> "serif"; 2 -> "monospace"; else -> "sans-serif" }
                )
            }
            val density = androidx.compose.ui.platform.LocalDensity.current
            // 注释字号只由面板里的字号设置决定，不跟随系统/UI 字体缩放。
            val bodySize = fontSize.toFloat() * density.density
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(top = 6.dp, bottom = 4.dp),
            ) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        io.legado.app.ui.widget.image.JustifiedTextView(ctx).apply {
                            bodyViewHolder[0] = this
                            setContent(body, panelContent.toArgb(), bodySize, bodyTypeface, 1.45f)
                        }
                    },
                    update = { view ->
                        bodyViewHolder[0] = view
                        view.setContent(body, panelContent.toArgb(), bodySize, bodyTypeface, 1.45f)
                    },
                )
            }
            // 底部控制条只保留一行，使用紧凑滑条和 30dp 圆形按钮，尽量把高度留给注释正文。
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 1.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PanelIconButton(
                    icon = Icons.Default.ArrowBack,
                    tint = panelContent,
                    enabled = chapterIndex > 0,
                    onClick = {
                        if (chapterIndex > 0) {
                            chapterIndex -= 1
                            sliderValue = chapterIndex.toFloat()
                            load(chapterIndex)
                        }
                    },
                )
                CompactChapterSlider(
                    value = sliderValue.coerceIn(0f, (chapterCount - 1).toFloat()),
                    valueRange = 0f..(chapterCount - 1).toFloat(),
                    onValueChange = { sliderValue = it },
                    onValueChangeFinished = {
                        chapterIndex = sliderValue.roundToInt().coerceIn(0, chapterCount - 1)
                        sliderValue = chapterIndex.toFloat()
                        load(chapterIndex)
                    },
                    activeColor = accentColor,
                    inactiveColor = panelContent.copy(alpha = 0.20f),
                    modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                )
                PanelIconButton(
                    icon = Icons.Default.ArrowForward,
                    tint = panelContent,
                    enabled = chapterIndex < chapterCount - 1,
                    onClick = {
                        if (chapterIndex < chapterCount - 1) {
                            chapterIndex += 1
                            sliderValue = chapterIndex.toFloat()
                            load(chapterIndex)
                        }
                    },
                )
                PanelIconButton(
                    icon = Icons.Default.Search,
                    tint = panelContent,
                    onClick = { onOpenSearch(body) },
                )
                PanelIconButton(
                    icon = Icons.Default.Settings,
                    tint = panelContent,
                    onClick = onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun PanelIconButton(
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = if (enabled) 0.10f else 0.04f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint.copy(alpha = if (enabled) 0.88f else 0.28f),
            modifier = Modifier.size(17.dp),
        )
    }
}

/**
 * 注释窗底部章节滑条：只画细轨道和小圆点，整体高度 28dp，
 * 比 Material Slider 的 48dp 最小触控高度更适合横屏窄条场景。
 */
@Composable
private fun CompactChapterSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
) {
    val currentOnValueChange = rememberUpdatedState(onValueChange)
    val currentOnFinished = rememberUpdatedState(onValueChangeFinished)
    val range = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
    Canvas(
        modifier = modifier
            .height(28.dp)
            .pointerInput(range, valueRange.start) {
                val inset = 4.5.dp.toPx()
                fun update(x: Float) {
                    val usable = (size.width - inset * 2f).coerceAtLeast(1f)
                    val fraction = ((x - inset) / usable).coerceIn(0f, 1f)
                    currentOnValueChange.value(valueRange.start + fraction * range)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    update(down.position.x)
                    down.consume()
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            pressed = false
                        } else {
                            update(change.position.x)
                            change.consume()
                        }
                    }
                    currentOnFinished.value()
                }
            },
    ) {
        val fraction = ((value - valueRange.start) / range).coerceIn(0f, 1f)
        val cy = size.height / 2f
        val inset = 4.5.dp.toPx()
        val trackHeight = 2.5.dp.toPx()
        val startX = inset
        val endX = size.width - inset
        val thumbX = startX + (endX - startX) * fraction
        val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
        drawRoundRect(
            color = inactiveColor,
            topLeft = Offset(startX, cy - trackHeight / 2f),
            size = Size((endX - startX).coerceAtLeast(0f), trackHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = activeColor,
            topLeft = Offset(startX, cy - trackHeight / 2f),
            size = Size((thumbX - startX).coerceAtLeast(0f), trackHeight),
            cornerRadius = radius,
        )
        drawCircle(
            color = activeColor,
            radius = 4.5.dp.toPx(),
            center = Offset(thumbX, cy),
        )
    }
}

/** 注释窗全文搜索大弹窗：输入框 + 结果列表，点结果跳到正文对应位置。 */
@Composable
private fun AnnotationSearchDialog(
    body: String,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    data class Hit(val index: Int, val snippet: String, val percent: Int)
    val hits = remember(query, body) {
        if (query.isBlank() || body.isBlank()) emptyList()
        else {
            val result = mutableListOf<Hit>()
            ChineseUtils.findVariantRanges(body, query, ignoreCase = true)
                .take(500)
                .forEach { match ->
                    val i = match.start
                    val start = (i - 20).coerceAtLeast(0)
                    val end = (match.endExclusive + 20).coerceAtMost(body.length)
                    val snippet = (if (start > 0) "…" else "") +
                            body.substring(start, end).replace("\n", " ") +
                            (if (end < body.length) "…" else "")
                    val pct = (i * 100 / body.length.coerceAtLeast(1))
                    result += Hit(i, snippet, pct)
                }
            result
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = LegadoTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .height(400.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.annotation_search_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.annotation_search_result_count, hits.size),
                    style = LegadoTheme.typography.labelMedium,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    itemsIndexed(hits) { idx, hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(hit.index) }
                                .padding(vertical = 6.dp),
                        ) {
                            val full = "${idx + 1}. ${hit.snippet}"
                            val annotated = androidx.compose.ui.text.buildAnnotatedString {
                                append(full)
                                if (query.isNotBlank()) {
                                    val prefixLength = "${idx + 1}. ".length
                                    ChineseUtils.findVariantRanges(hit.snippet, query, ignoreCase = true)
                                        .forEach { match ->
                                            addStyle(
                                                style = androidx.compose.ui.text.SpanStyle(
                                                    color = LegadoTheme.colorScheme.primary,
                                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                                    background = LegadoTheme.colorScheme.primaryContainer,
                                                ),
                                                start = prefixLength + match.start,
                                                end = prefixLength + match.endExclusive,
                                            )
                                        }
                                }
                            }
                            Text(
                                text = annotated,
                                style = LegadoTheme.typography.bodySmall,
                                color = LegadoTheme.colorScheme.onSurface,
                                maxLines = 3,
                            )
                            Text(
                                stringResource(R.string.annotation_search_position, hit.percent),
                                style = LegadoTheme.typography.labelSmall,
                                color = LegadoTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
