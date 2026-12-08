package org.noadiah.navi.open.voice

import android.view.MotionEvent
import kotlin.math.max

/**
 * 評估觸控事件是否符合「大面積指腹長按」條件：
 * - 部分機型（如 Xiaomi `M2103K19C`）雖然 `AXIS_TOUCH_MAJOR.max` 回報螢幕對角線 `2632`，
 *   實際上報的 `getTouchMajor` 仍為未校準之 8-bit 原始讀數（`0..255`，可由 `major / size ≈ 255` 識別）；
 * - 真正經螢幕像素校準的裝置，`major / size ≈ 螢幕對角線像素（> 400）`，直接以 `thresholdDp * density` 判定。
 */
object VoiceTouchAreaEvaluator {

    data class Sample(
        val effectiveMajor: Float,
        val size: Float,
        val rangeMax: Float,
        val isRawDriverScale: Boolean,
        val threshold: Float,
        val isLargeArea: Boolean
    )

    fun evaluate(
        event: MotionEvent,
        pointerIndex: Int,
        thresholdDp: Float,
        density: Float
    ): Sample {
        val touchMajor = event.getTouchMajor(pointerIndex)
        val toolMajor = event.getToolMajor(pointerIndex)
        val effectiveMajor = max(touchMajor, toolMajor)
        val size = event.getSize(pointerIndex)

        val device = event.device
        val majorRange = device?.getMotionRange(MotionEvent.AXIS_TOUCH_MAJOR, event.source)
            ?: device?.getMotionRange(MotionEvent.AXIS_TOOL_MAJOR, event.source)
        val reportedRangeMax = majorRange?.max ?: 0f

        val impliedFullScale = if (effectiveMajor > 0f && size > 0.001f) {
            effectiveMajor / size
        } else {
            reportedRangeMax
        }
        val isRawDriverScale = (reportedRangeMax in 10f..400f) || (impliedFullScale in 10f..400f)
        val sliderFrac = ((thresholdDp - 22f) / 20f).coerceIn(0f, 1f)

        return if (isRawDriverScale) {
            val effectiveMax = when {
                impliedFullScale in 10f..400f -> impliedFullScale
                reportedRangeMax in 10f..400f -> reportedRangeMax
                else -> 255f
            }
            val scale = effectiveMax / 255f
            val rawThreshold = (12f + sliderFrac * 18f) * scale
            val isLarge = if (effectiveMajor > 0f) {
                effectiveMajor >= rawThreshold
            } else {
                size >= (0.047f + sliderFrac * 0.070f)
            }
            Sample(
                effectiveMajor = effectiveMajor,
                size = size,
                rangeMax = effectiveMax,
                isRawDriverScale = true,
                threshold = rawThreshold,
                isLargeArea = isLarge
            )
        } else if (effectiveMajor > 0f) {
            val pxThreshold = thresholdDp * density
            Sample(
                effectiveMajor = effectiveMajor,
                size = size,
                rangeMax = reportedRangeMax,
                isRawDriverScale = false,
                threshold = pxThreshold,
                isLargeArea = effectiveMajor >= pxThreshold
            )
        } else {
            val sizeThreshold = 0.05f + sliderFrac * 0.07f
            Sample(
                effectiveMajor = effectiveMajor,
                size = size,
                rangeMax = reportedRangeMax,
                isRawDriverScale = false,
                threshold = sizeThreshold,
                isLargeArea = size >= sizeThreshold
            )
        }
    }
}
