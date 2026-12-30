package io.legado.app.ui.book.read

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import java.time.LocalTime


object EyeProtection {
    const val MIN_INTENSITY = 0
    const val MAX_INTENSITY = 100

    private const val MIN_FILTER_TEMPERATURE = 2596
    private const val MAX_FILTER_TEMPERATURE = 5500

    private val coefficients = floatArrayOf(
        0f, 0f, 1f,
        -9.623533E-9f, 1.5304548E-4f, 0.39078277f,
        -1.8935904E-8f, 3.024122E-4f, -0.1986509f,
    )

    fun temperatureForIntensity(intensity: Int): Int {
        val normalized = intensity.coerceIn(MIN_INTENSITY, MAX_INTENSITY)
        return (MAX_FILTER_TEMPERATURE - (MAX_FILTER_TEMPERATURE - MIN_FILTER_TEMPERATURE) * normalized / MAX_INTENSITY.toFloat())
            .toInt()
    }

    fun matrixValuesForIntensity(intensity: Int): FloatArray {
        if (intensity <= MIN_INTENSITY) return IDENTITY_MATRIX.copyOf()

        val cct = temperatureForIntensity(intensity).toFloat()
        val cctSquared = cct * cct
        val red = cctSquared * coefficients[0] + cct * coefficients[1] + coefficients[2]
        val green = cctSquared * coefficients[3] + cct * coefficients[4] + coefficients[5]
        val blue = cctSquared * coefficients[6] + cct * coefficients[7] + coefficients[8]
        return floatArrayOf(
            red, 0f, 0f, 0f, 0f,
            0f, green, 0f, 0f, 0f,
            0f, 0f, blue, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /**
     * 计算护眼在给定时刻是否应生效。全 App 共用这一处判定，不落盘、不回写总开关。
     * - 手动开关开启，或「跟随深色模式」开启且当前为深色 → 进入护眼候选状态；
     * - 未启用定时 → 上一条为真即生效；
     * - 启用定时但时间无法解析 → 退化为不看时段；
     * - 启用定时 → 仅在 [startTime, endTime) 时段内生效（支持跨零点，如 22:00–07:00）。
     */
    fun isActiveAt(
        enabled: Boolean,
        autoNight: Boolean,
        isDark: Boolean,
        schedule: Boolean,
        startTime: String,
        endTime: String,
        now: LocalTime,
    ): Boolean {
        if (!(enabled || (autoNight && isDark))) return false
        if (!schedule) return true
        val start = parseTime(startTime) ?: return true
        val end = parseTime(endTime) ?: return true
        if (start == end) return true
        return if (start < end) {
            now >= start && now < end
        } else {
            now >= start || now < end
        }
    }

    private fun parseTime(value: String): LocalTime? = runCatching {
        val normalized = buildString {
            value.trim().forEach { char ->
                val digit = Character.digit(char, 10)
                append(if (digit >= 0) ('0'.code + digit).toChar() else char)
            }
        }
        LocalTime.parse(normalized)
    }.getOrNull()

    /**
     * 仿静读天下「蓝色光波过滤」的遮罩色（ARGB）。
     * 静读天下不是缩放 RGB 通道，而是在阅读视图上盖一层随强度变化的暖色纯色：
     * 0..80 档内 R 从 200 降到 10、G 从 180 降到 10、B 从 60 降到 0，同时 Alpha 从 0 升到 180。
     * 颜色本身逐步变深变暖、叠加透明度又逐步提高，浅底会过渡成暖棕/牛皮纸色，而不是单纯的黄绿。
     * 本项目的强度是 0..100，按比例映射到静读天下的 0..80 档。
     */
    fun overlayColorForIntensity(intensity: Int): Int {
        val clamped = intensity.coerceIn(MIN_INTENSITY, MAX_INTENSITY)
        if (clamped <= MIN_INTENSITY) return 0
        val level = clamped * 80f / MAX_INTENSITY
        val alpha = (level * 180f / 80f).roundToInt().coerceIn(0, 230)
        val red = (200f - level * 190f / 80f).roundToInt().coerceIn(0, 255)
        val green = (180f - level * 170f / 80f).roundToInt().coerceIn(0, 255)
        val blue = (60f - level * 60f / 80f).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private val IDENTITY_MATRIX = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

/**
 * 阅读画布专用护眼遮罩：只在调用它的阅读视图上叠一层暖色，不污染菜单、弹窗等 UI。
 */
@Composable
fun Modifier.eyeProtectionOverlay(
    enabled: Boolean,
    intensity: Int,
): Modifier {
    val overlayColor = remember(enabled, intensity) {
        if (enabled && intensity > EyeProtection.MIN_INTENSITY) {
            Color(EyeProtection.overlayColorForIntensity(intensity))
        } else {
            Color.Transparent
        }
    }
    if (overlayColor.alpha <= 0f) return this
    return drawWithContent {
        drawContent()
        drawRect(overlayColor)
    }
}

/**
 * 解析护眼当前是否生效，启用定时时按分钟自动重算，使时段边界能实时切换。
 */
@Composable
fun rememberEyeProtectionActive(
    enabled: Boolean,
    autoNight: Boolean,
    isDark: Boolean,
    schedule: Boolean,
    startTime: String,
    endTime: String,
): Boolean {
    if (!(enabled || (autoNight && isDark))) return false
    if (!schedule) return true
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(startTime, endTime) {
        while (true) {
            now = LocalTime.now()
            delay(60_000L)
        }
    }
    return EyeProtection.isActiveAt(
        enabled = enabled,
        autoNight = autoNight,
        isDark = isDark,
        schedule = schedule,
        startTime = startTime,
        endTime = endTime,
        now = now,
    )
}
