package org.noadiah.navi.open.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as PlatformFont
import android.graphics.fonts.FontFamily as PlatformFontFamily
import android.graphics.fonts.FontStyle
import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.noadiah.navi.open.R

/**
 * 吳語罕用擴展漢字（CJK Extension B+，如 `𡍲`、`𠲎`、`𣿂`、`𡋤` 等）子集字型回退中心：
 * - 內建精簡子集 `res/font/navi_cjk_ext.ttf`（取自 SIL OFL 1.1 開源字型 Plangothic 遍黑體，僅抽取 1,568 個吳語實用擴展漢字）；
 * - 由於子集僅含 U+20000 以上碼位，一般拉丁字母、符號與常用漢字 100% 維持系統原生 Roboto / Noto Sans CJK 字重與渲染，
 *   僅在系統字型缺字時自動無縫落入 `navi_cjk_ext` 顯示，徹底消除 `▯` 豆腐塊。
 */
object NaviFonts {
    @Volatile
    private var cachedSans: FontFamily? = null

    @Volatile
    private var cachedSansCondensed: FontFamily? = null

    @Volatile
    private var cachedSerif: FontFamily? = null

    @Volatile
    private var cachedMono: FontFamily? = null

    @Volatile
    private var cachedTypography: Typography? = null

    fun sansSerif(context: Context): FontFamily {
        cachedSans?.let { return it }
        synchronized(this) {
            cachedSans?.let { return it }
            return buildFallbackFamily(context.applicationContext, "sans-serif").also { cachedSans = it }
        }
    }

    fun sansSerifCondensed(context: Context): FontFamily {
        cachedSansCondensed?.let { return it }
        synchronized(this) {
            cachedSansCondensed?.let { return it }
            return buildFallbackFamily(context.applicationContext, "sans-serif-condensed").also { cachedSansCondensed = it }
        }
    }

    fun serif(context: Context): FontFamily {
        cachedSerif?.let { return it }
        synchronized(this) {
            cachedSerif?.let { return it }
            return buildFallbackFamily(context.applicationContext, "serif").also { cachedSerif = it }
        }
    }

    fun monospace(context: Context): FontFamily {
        cachedMono?.let { return it }
        synchronized(this) {
            cachedMono?.let { return it }
            return buildFallbackFamily(context.applicationContext, "monospace").also { cachedMono = it }
        }
    }

    fun appTypography(context: Context): Typography {
        cachedTypography?.let { return it }
        synchronized(this) {
            cachedTypography?.let { return it }
            val sans = sansSerif(context)
            val base = Typography()
            return Typography(
                displayLarge = base.displayLarge.copy(fontFamily = sans),
                displayMedium = base.displayMedium.copy(fontFamily = sans),
                displaySmall = base.displaySmall.copy(fontFamily = sans),
                headlineLarge = base.headlineLarge.copy(fontFamily = sans),
                headlineMedium = base.headlineMedium.copy(fontFamily = sans),
                headlineSmall = base.headlineSmall.copy(fontFamily = sans),
                titleLarge = base.titleLarge.copy(fontFamily = sans),
                titleMedium = base.titleMedium.copy(fontFamily = sans),
                titleSmall = base.titleSmall.copy(fontFamily = sans),
                bodyLarge = base.bodyLarge.copy(fontFamily = sans),
                bodyMedium = base.bodyMedium.copy(fontFamily = sans),
                bodySmall = base.bodySmall.copy(fontFamily = sans),
                labelLarge = base.labelLarge.copy(fontFamily = sans),
                labelMedium = base.labelMedium.copy(fontFamily = sans),
                labelSmall = base.labelSmall.copy(fontFamily = sans)
            ).also { cachedTypography = it }
        }
    }

    private fun buildFallbackFamily(context: Context, systemFamilyName: String): FontFamily {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val res = context.resources
                val builder = PlatformFontFamily.Builder(
                    PlatformFont.Builder(res, R.font.navi_cjk_ext)
                        .setWeight(FontStyle.FONT_WEIGHT_NORMAL)
                        .setSlant(FontStyle.FONT_SLANT_UPRIGHT)
                        .build()
                )
                for (weight in intArrayOf(500, 600, 700)) {
                    builder.addFont(
                        PlatformFont.Builder(res, R.font.navi_cjk_ext)
                            .setWeight(weight)
                            .setSlant(FontStyle.FONT_SLANT_UPRIGHT)
                            .build()
                    )
                }
                val extFamily = builder.build()
                val typeface = Typeface.CustomFallbackBuilder(extFamily)
                    .setSystemFallback(systemFamilyName)
                    .build()
                return FontFamily(typeface)
            }
        }
        return FontFamily(
            Font(R.font.navi_cjk_ext, FontWeight.Normal),
            Font(R.font.navi_cjk_ext, FontWeight.Medium),
            Font(R.font.navi_cjk_ext, FontWeight.SemiBold),
            Font(R.font.navi_cjk_ext, FontWeight.Bold)
        )
    }
}
