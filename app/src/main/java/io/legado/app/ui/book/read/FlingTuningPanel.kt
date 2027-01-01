package io.legado.app.ui.book.read

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.feature.reader.core.model.FlingTuning
import io.legado.app.ui.widget.components.AppSlider
import io.legado.app.ui.widget.components.text.AppText
import kotlin.math.roundToInt

private val PanelBackground = Color(0xFFFFF8E8)
private val PanelShape = RoundedCornerShape(12.dp)

/**
 * 滑动惯性参数面板。
 *
 * 由阅读按钮区的“滑动参数”按钮控制开关，调整初速度倍率 / 最低 / 最高速度、衰减方式等；
 * 参数同时作用于 PDF 连续画布与电子书滚动，写入专用 SharedPreferences，重启后继续生效。
 */
@Composable
fun FlingTuningPanel() {
    if (!FlingTuning.panelVisible) return
    DisposableEffect(Unit) {
        onDispose { FlingTuning.panelVisible = false }
    }
    val draft = remember { FlingTuningDraft() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        // 横屏可用高度只有竖屏的一半左右：压掉顶部大留白并把控件排成双列，
        // 同时给卡片限制最大高度并允许滚动，保证最下面的参数也能滑到、能操作。
        val topPadding = if (landscape) 52.dp else 72.dp
        val endPadding = if (landscape) 14.dp else 10.dp
        val panelWidth = if (landscape) {
            minOf(600.dp, maxWidth - 24.dp)
        } else {
            286.dp
        }
        val maxPanelHeight = (maxHeight - topPadding - 8.dp).coerceAtLeast(160.dp)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = topPadding, end = endPadding)
                .width(panelWidth)
                .heightIn(max = maxPanelHeight)
                .clip(PanelShape)
                .background(PanelBackground)
                .verticalScroll(rememberScrollState())
                .padding(if (landscape) 10.dp else 12.dp),
        ) {
            PanelHeader(onClose = { FlingTuning.panelVisible = false })
            if (landscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        draft.EnableRow()
                        draft.HintText()
                        draft.GainSlider()
                        draft.MinSpeedSlider()
                        draft.MaxSpeedSlider()
                    }
                    Column(Modifier.weight(1f)) {
                        draft.DecayRow()
                        if (draft.decayMode == FlingTuning.DECAY_EXPONENTIAL) {
                            draft.FrictionSlider()
                            draft.ThresholdSlider()
                        }
                        draft.ResetText()
                    }
                }
            } else {
                draft.EnableRow()
                draft.HintText()
                draft.GainSlider()
                draft.MinSpeedSlider()
                draft.MaxSpeedSlider()
                draft.DecayRow()
                if (draft.decayMode == FlingTuning.DECAY_EXPONENTIAL) {
                    draft.FrictionSlider()
                    draft.ThresholdSlider()
                }
                draft.ResetText()
            }
        }
    }
}

@Composable
private fun PanelHeader(onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppText("滑动参数", color = Color(0xFF2A2A2A), fontSize = 14.sp)
        Box(Modifier.weight(1f))
        AppText(
            "关闭",
            color = Color(0xFF2F6FA3),
            modifier = Modifier.clickable(onClick = onClose).padding(6.dp),
        )
    }
}

@Composable
private fun FlingTuningDraft.EnableRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppText("启用到电子书", color = Color(0xFF2A2A2A), fontSize = 12.sp)
        Box(Modifier.weight(1f))
        AppText(
            if (enabled) "已开启" else "关闭（默认手感）",
            color = Color(0xFF2F6FA3),
            fontSize = 12.sp,
            modifier = Modifier
                .clickable {
                    val next = !enabled
                    enabled = next
                    FlingTuning.enabled = next
                }
                .padding(4.dp),
        )
    }
}

@Composable
private fun FlingTuningDraft.HintText() {
    AppText(
        "PDF 始终使用下面参数；电子书仅在开启时使用",
        color = Color(0xFF6B6B6B),
        fontSize = 10.sp,
    )
}

@Composable
private fun FlingTuningDraft.GainSlider() {
    ParameterSlider(
        label = "初速度倍率",
        value = gain,
        range = FlingTuning.MIN_GAIN..FlingTuning.MAX_GAIN,
        display = "${"%.2f".format(gain)}×",
        onValueChange = { gain = it },
        onFinished = { FlingTuning.gain = gain },
    )
}

@Composable
private fun FlingTuningDraft.MinSpeedSlider() {
    ParameterSlider(
        label = "最低初速度",
        value = minSpeed,
        range = FlingTuning.MIN_FLOOR..FlingTuning.MAX_FLOOR,
        display = "${minSpeed.roundToInt()} px/s",
        onValueChange = { minSpeed = it },
        onFinished = { FlingTuning.minSpeed = minSpeed },
    )
}

@Composable
private fun FlingTuningDraft.MaxSpeedSlider() {
    ParameterSlider(
        label = "最高初速度",
        value = maxSpeed,
        range = FlingTuning.MIN_CEIL..FlingTuning.MAX_CEIL,
        display = "${maxSpeed.roundToInt()} px/s",
        onValueChange = { maxSpeed = it },
        onFinished = { FlingTuning.maxSpeed = maxSpeed },
    )
}

@Composable
private fun FlingTuningDraft.DecayRow() {
    Row(
        modifier = Modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppText("衰减方式", color = Color(0xFF2A2A2A), fontSize = 12.sp)
        Box(Modifier.weight(1f))
        AppText(
            if (decayMode == FlingTuning.DECAY_EXPONENTIAL) "指数（可调摩擦）" else "系统",
            color = Color(0xFF2F6FA3),
            fontSize = 12.sp,
            modifier = Modifier
                .clickable {
                    val next = if (decayMode == FlingTuning.DECAY_EXPONENTIAL) {
                        FlingTuning.DECAY_SPLINE
                    } else {
                        FlingTuning.DECAY_EXPONENTIAL
                    }
                    decayMode = next
                    FlingTuning.decayMode = next
                }
                .padding(4.dp),
        )
    }
}

@Composable
private fun FlingTuningDraft.FrictionSlider() {
    ParameterSlider(
        label = "指数摩擦",
        value = friction,
        range = FlingTuning.MIN_FRICTION..FlingTuning.MAX_FRICTION,
        display = "%.2f".format(friction),
        onValueChange = { friction = it },
        onFinished = { FlingTuning.frictionMultiplier = friction },
    )
}

@Composable
private fun FlingTuningDraft.ThresholdSlider() {
    ParameterSlider(
        label = "停止阈值",
        value = threshold,
        range = FlingTuning.MIN_THRESHOLD..FlingTuning.MAX_THRESHOLD,
        display = "%.1f px/s".format(threshold),
        onValueChange = { threshold = it },
        onFinished = { FlingTuning.absVelocityThreshold = threshold },
    )
}

@Composable
private fun FlingTuningDraft.ResetText() {
    AppText(
        "恢复默认",
        color = Color(0xFF9A6120),
        modifier = Modifier
            .clickable {
                FlingTuning.resetDefaults()
                gain = FlingTuning.gain
                minSpeed = FlingTuning.minSpeed
                maxSpeed = FlingTuning.maxSpeed
                decayMode = FlingTuning.decayMode
                friction = FlingTuning.frictionMultiplier
                threshold = FlingTuning.absVelocityThreshold
                enabled = FlingTuning.enabled
            }
            .padding(top = 6.dp, bottom = 2.dp),
    )
}

private class FlingTuningDraft {
    var gain by mutableFloatStateOf(FlingTuning.gain)
    var minSpeed by mutableFloatStateOf(FlingTuning.minSpeed)
    var maxSpeed by mutableFloatStateOf(FlingTuning.maxSpeed)
    var decayMode by mutableIntStateOf(FlingTuning.decayMode)
    var friction by mutableFloatStateOf(FlingTuning.frictionMultiplier)
    var threshold by mutableFloatStateOf(FlingTuning.absVelocityThreshold)
    var enabled by mutableStateOf(FlingTuning.enabled)
}

@Composable
private fun ParameterSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Column(Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(label, color = Color(0xFF2A2A2A), fontSize = 12.sp)
            Box(Modifier.weight(1f))
            AppText(display, color = Color(0xFF3B3B3B), fontSize = 12.sp)
        }
        AppSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
