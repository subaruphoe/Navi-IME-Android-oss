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
import java.io.File

/**
 * 吳語罕用擴展漢字（CJK Extension B+，如 `𡍲`、`𠲎`、`𣿂`、`𡋤` 等）子集字型回退與拼音排版字型中心：
 * - 內建精簡子集 `res/font/navi_cjk_ext.ttf`（取自 SIL OFL 1.1 開源字型 Plangothic 遍黑體，僅抽取 1,568 個吳語實用擴展漢字）；
 * - 混合漢字家族（`sansSerif` / `serif` / `monospace`）在 API 29+ 優先以系統拉丁字型（Roboto / NotoSerif / DroidSansMono）作為首家族（`mFamilies[0]`），
 *   再掛載 `navi_cjk_ext` 與 `setSystemFallback`，確保 `Paint.getFontMetricsInt()` 具備完整拉丁下伸部（`g`、`p`、`q`、`y`、`j`）高度，杜絕拼音底部像素被裁切；
 * - 純拉丁拼音與讀音標籤提供 `latinSans` 與 `latinCondensed`，直接使用系統原生拉丁字型度量。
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
    private var cachedLatinCondensed: FontFamily? = null

    @Volatile
    private var cachedTypography: Typography? = null

    /** 純拉丁拼音／音節標籤專用無襯線字型（完整保留 Roboto 下伸部度量，不混入 CJK 淺 descent）。 */
    val latinSans: FontFamily = FontFamily.SansSerif

    /** 純拉丁緊縮讀音標註專用字型（供候選詞滬語讀音、推薦欄讀音與詞典注音膠囊使用）。 */
    fun latinCondensed(): FontFamily {
        cachedLatinCondensed?.let { return it }
        synchronized(this) {
            cachedLatinCondensed?.let { return it }
            val tf = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            return FontFamily(tf).also { cachedLatinCondensed = it }
        }
    }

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

    private fun resolveSystemPrimaryFontFamily(systemFamilyName: String): PlatformFontFamily? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val candidates: List<Pair<String, List<String>>> = when (systemFamilyName) {
            "serif" -> listOf(
                "/system/fonts/NotoSerif-Regular.ttf" to listOf("/system/fonts/NotoSerif-Bold.ttf")
            )
            "monospace" -> listOf(
                "/system/fonts/DroidSansMono.ttf" to emptyList(),
                "/system/fonts/CutiveMono.ttf" to emptyList()
            )
            "sans-serif-condensed" -> listOf(
                "/system/fonts/RobotoCondensed-Regular.ttf" to listOf(
                    "/system/fonts/RobotoCondensed-Medium.ttf",
                    "/system/fonts/RobotoCondensed-Bold.ttf"
                ),
                "/system/fonts/Roboto-Regular.ttf" to listOf(
                    "/system/fonts/Roboto-Medium.ttf",
                    "/system/fonts/Roboto-Bold.ttf"
                ),
                "/system/fonts/RobotoStatic-Regular.ttf" to emptyList()
            )
            else -> listOf(
                "/system/fonts/Roboto-Regular.ttf" to listOf(
                    "/system/fonts/Roboto-Medium.ttf",
                    "/system/fonts/Roboto-Bold.ttf"
                ),
                "/system/fonts/RobotoStatic-Regular.ttf" to emptyList()
            )
        }
        for ((regularPath, extraPaths) in candidates) {
            val regularFile = File(regularPath)
            if (!regularFile.isFile) continue
            val built = runCatching {
                val b = PlatformFontFamily.Builder(PlatformFont.Builder(regularFile).build())
                for (extra in extraPaths) {
                    val f = File(extra)
                    if (f.isFile) {
                        runCatching { b.addFont(PlatformFont.Builder(f).build()) }
                    }
                }
                b.build()
            }.getOrNull()
            if (built != null) return built
        }
        return null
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
                val primaryLatin = resolveSystemPrimaryFontFamily(systemFamilyName)
                val typeface = if (primaryLatin != null) {
                    Typeface.CustomFallbackBuilder(primaryLatin)
                        .addCustomFallback(extFamily)
                        .setSystemFallback(systemFamilyName)
                        .build()
                } else {
                    Typeface.CustomFallbackBuilder(extFamily)
                        .setSystemFallback(systemFamilyName)
                        .build()
                }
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
