package org.noadiah.navi.open.ui.keyboard

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.voice.VoiceAudioMeter
import org.noadiah.navi.open.voice.VoiceBigBangState
import kotlin.math.roundToInt

/**
 * 對齊 iOS `VoiceBigBangOverlayView.swift` 的 Apple Intelligence 柔和粉彩六色盤。
 */
private val NaviIntelligenceColors = listOf(
    Color(0xFFBC82F3),
    Color(0xFFF5B9EA),
    Color(0xFF8D9FFF),
    Color(0xFFFF6778),
    Color(0xFFFFBA71),
    Color(0xFFC686FF)
)

private class CapsuleGlowPainterCache {
    val pastelInts = NaviIntelligenceColors.map { it.toArgb() }.toIntArray()
    val spotlightColors = intArrayOf(
        0x00FFFFFF,
        0x59FFFFFF, // ~0.35
        0xD9FFFFFF.toInt(), // ~0.85
        0xFFFFFFFF.toInt(), // 1.00
        0xD9FFFFFF.toInt(), // ~0.85
        0x59FFFFFF, // ~0.35
        0x00FFFFFF,
        0x00FFFFFF
    )
    val spotlightPositions = floatArrayOf(
        0.00f, 0.10f, 0.21f, 0.32f, 0.43f, 0.54f, 0.64f, 1.00f
    )

    val outerRect = RectF()
    val innerRect = RectF()
    val strokeRect = RectF()

    val layerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val fillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.FILL
    }
    val strokePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
    }
    val dstOutPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    val dstInPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    val spotlightMatrix = Matrix()
    var cachedW = -1f
    var cachedH = -1f
    var cachedBlurPx = -1f
    var diagonalShader: android.graphics.LinearGradient? = null
    var spotlightShader: android.graphics.SweepGradient? = null

    fun ensureSize(w: Float, h: Float, featherBlurPx: Float) {
        if (w != cachedW || h != cachedH) {
            cachedW = w
            cachedH = h
            diagonalShader = android.graphics.LinearGradient(
                0f, 0f, w, h,
                pastelInts,
                null,
                Shader.TileMode.CLAMP
            )
            spotlightShader = android.graphics.SweepGradient(
                w * 0.5f, h * 0.5f,
                spotlightColors,
                spotlightPositions
            )
        }
        if (featherBlurPx != cachedBlurPx && featherBlurPx > 0.5f) {
            cachedBlurPx = featherBlurPx
            dstOutPaint.maskFilter = BlurMaskFilter(featherBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
    }
}

/**
 * 頂欄語音即時狀態膠囊（精準復刻 iOS `VoiceIntelligenceSweepCapsule` 的 Liquid Glass ＋ 高斯羽化流光）：
 * - 置中緊湊玻璃膠囊（`minWidth = 92.dp`、`height = 32.dp`），僅顯示單行狀態或串流文字；
 * - 採用原生理論的高斯 `.destinationOut` 內緣羽化（`featherInset = 4.5.dp`、`featherBlur = 6.5.dp`）取代多層階梯描邊，無生硬色帶；
 * - 聚光波束採橢圓矩陣映射 `SweepGradient`（`3400ms` 均勻呼吸式流轉），完全避免扁膠囊四角裁切與「跑馬燈」式跳躍閃爍。
 */
@Composable
fun VoiceIntelligenceSweepCapsule(
    state: VoiceBigBangState,
    @Suppress("UNUSED_PARAMETER") meter: VoiceAudioMeter,
    theme: NaviKeyboardTheme,
    onClickSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voiceSweepCapsule")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepRotation"
    )
    val painterCache = remember { CapsuleGlowPainterCache() }

    val capsuleShape = CircleShape
    val glassFill = if (theme.isDark) {
        Color(0xFF232630).copy(alpha = 0.78f)
    } else {
        Color.White.copy(alpha = 0.80f)
    }
    val topHighlight = if (theme.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.55f)
    }

    Box(
        modifier = modifier
            .widthIn(min = 92.dp)
            .height(32.dp)
            .shadow(
                elevation = if (theme.isDark) 4.dp else 3.dp,
                shape = capsuleShape,
                ambientColor = Color.Black.copy(alpha = 0.12f),
                spotColor = Color.Black.copy(alpha = 0.12f)
            )
            .clip(capsuleShape)
            .background(glassFill, capsuleShape)
            .border(0.6.dp, topHighlight, capsuleShape)
            .let { base ->
                if (state.requiresSettingsAction) {
                    base.clickable(onClick = onClickSettings)
                } else {
                    base
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            val cornerR = h * 0.5f
            val inset = 4.5.dp.toPx().coerceAtMost(h * 0.42f)
            val blurPx = 6.5.dp.toPx()
            painterCache.ensureSize(w, h, blurPx)

            val diag = painterCache.diagonalShader ?: return@Canvas
            val spot = painterCache.spotlightShader ?: return@Canvas
            painterCache.outerRect.set(0f, 0f, w, h)
            painterCache.innerRect.set(inset, inset, w - inset, h - inset)
            val innerR = ((h - 2f * inset) * 0.5f).coerceAtLeast(0f)

            val ambientAlpha = if (theme.isDark) 0.28f else 0.34f
            val waveAlpha = if (theme.isDark) 0.72f else 0.82f
            val ambientStrokeAlpha = if (theme.isDark) 0.28f else 0.34f
            val waveStrokeAlpha = if (theme.isDark) 0.78f else 0.88f

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas

                fun drawNativeRimGlow(alphaFraction: Float) {
                    painterCache.layerPaint.alpha = (alphaFraction * 255f).roundToInt().coerceIn(0, 255)
                    val rimSave = nc.saveLayer(0f, 0f, w, h, painterCache.layerPaint)
                    painterCache.fillPaint.shader = diag
                    painterCache.fillPaint.alpha = 255
                    nc.drawRoundRect(painterCache.outerRect, cornerR, cornerR, painterCache.fillPaint)
                    nc.drawRoundRect(painterCache.innerRect, innerR, innerR, painterCache.dstOutPaint)
                    nc.restoreToCount(rimSave)
                }

                // 1. 全周柔和內緣彩光底襯
                drawNativeRimGlow(ambientAlpha)

                // 2. 橢圓映射之 230° 柔光波束：純著色器矩陣變換，無矩形裁切與突變
                val cx = w * 0.5f
                val cy = h * 0.5f
                val aspectX = (w / h.coerceAtLeast(1f)).coerceAtLeast(1f) * 0.65f
                painterCache.spotlightMatrix.setRotate(rotation + 200f, cx, cy)
                painterCache.spotlightMatrix.postScale(aspectX, 1f, cx, cy)
                spot.setLocalMatrix(painterCache.spotlightMatrix)

                painterCache.layerPaint.alpha = 255
                val spotSave = nc.saveLayer(0f, 0f, w, h, painterCache.layerPaint)
                drawNativeRimGlow(waveAlpha)

                val waveStrokeW = 1.35.dp.toPx()
                val waveHalf = waveStrokeW * 0.5f
                painterCache.strokeRect.set(waveHalf, waveHalf, w - waveHalf, h - waveHalf)
                painterCache.strokePaint.shader = diag
                painterCache.strokePaint.strokeWidth = waveStrokeW
                painterCache.strokePaint.alpha = (waveStrokeAlpha * 255f).roundToInt()
                nc.drawRoundRect(
                    painterCache.strokeRect,
                    (cornerR - waveHalf).coerceAtLeast(0f),
                    (cornerR - waveHalf).coerceAtLeast(0f),
                    painterCache.strokePaint
                )

                painterCache.dstInPaint.shader = spot
                nc.drawRect(0f, 0f, w, h, painterCache.dstInPaint)
                nc.restoreToCount(spotSave)

                // 3. 常駐全周細緻粉彩描邊
                val baseStrokeW = 0.85.dp.toPx()
                val baseHalf = baseStrokeW * 0.5f
                painterCache.strokeRect.set(baseHalf, baseHalf, w - baseHalf, h - baseHalf)
                painterCache.strokePaint.shader = diag
                painterCache.strokePaint.strokeWidth = baseStrokeW
                painterCache.strokePaint.alpha = (ambientStrokeAlpha * 255f).roundToInt()
                nc.drawRoundRect(
                    painterCache.strokeRect,
                    (cornerR - baseHalf).coerceAtLeast(0f),
                    (cornerR - baseHalf).coerceAtLeast(0f),
                    painterCache.strokePaint
                )
            }
        }

        Text(
            text = state.statusText.ifBlank { " " },
            color = theme.primaryTextColor.copy(alpha = if (state.statusText.isBlank()) 0f else 0.90f),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

/**
 * 鍵盤區上方的極簡覆層（對齊 iOS 輕量化呈現）：
 * - 底層鍵區僅施以 `2.dp` 微模糊，維持乾淨透視並攔截大面積按壓期間誤觸；
 * - 缺權限或未下載本地模型時，於中央顯示克制的磨砂「前往設定」膠囊。
 */
@Composable
fun VoiceBigBangFrostOverlay(
    state: VoiceBigBangState,
    @Suppress("UNUSED_PARAMETER") meter: VoiceAudioMeter,
    appScript: ScriptOutput,
    theme: NaviKeyboardTheme,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val veilColor = theme.keyboardBackground.copy(alpha = if (theme.isDark) 0.14f else 0.12f)
    val pillFill = theme.characterKeyFill.copy(alpha = if (theme.isDark) 0.90f else 0.92f)
    val pillBorder = theme.primaryTextColor.copy(alpha = if (theme.isDark) 0.14f else 0.10f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(veilColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (state.requiresSettingsAction) onOpenSettings()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (state.requiresSettingsAction) {
            Box(
                modifier = Modifier
                    .shadow(4.dp, CircleShape, ambientColor = theme.keyShadowColor)
                    .clip(CircleShape)
                    .background(pillFill, CircleShape)
                    .border(0.8.dp, pillBorder, CircleShape)
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    text = NaviI18n.text("前往設定", appScript),
                    color = theme.primaryTextColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
