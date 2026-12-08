package org.noadiah.navi.open.ui.keyboard

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noadiah.navi.open.core.KeyCapStyle
import org.noadiah.navi.open.core.KeyboardLayoutClass
import org.noadiah.navi.open.core.KeyboardSkinID
import org.noadiah.navi.open.core.NaviKeyboardDimensions
import org.noadiah.navi.open.ui.NaviFonts

/**
 * 鍵盤皮膚與視覺參數系統（開源版內建 2 款純向量皮膚 + Android Material Design 3 / Material You）：
 * - `SYSTEM`：Android 12+ 動態取色（Material You Dynamic Color）與 M3 Surface Container 色階，扁平鍵帽（`FLAT`）；
 * - `TANAKH`：Kosher *Klaf* 素羊皮紙底、*sirtut* 極細欄線鍵帽（`MANUSCRIPT_SEAL`）、襯線字體、朱砂雙線框印章確認鍵。
 *
 * 所有皮膚嚴格共用同一套鍵高、間距與總高度（依 `KeyboardLayoutClass` 自動縮放手機／平板豎屏／平板橫屏），零額外點陣圖記憶體開銷。
 */
@Immutable
data class NaviKeyboardTheme(
    val skin: KeyboardSkinID = KeyboardSkinID.SYSTEM,
    val dimensions: NaviKeyboardDimensions = NaviKeyboardDimensions.standard,
    val capStyle: KeyCapStyle = dimensions.capStyle,
    val keyHeight: Dp = dimensions.keyHeight.dp,
    val keySpacing: Dp = dimensions.keySpacing.dp,
    val rowSpacing: Dp = dimensions.rowSpacing.dp,
    val horizontalPadding: Dp = dimensions.horizontalPadding.dp,
    val keyCornerRadius: Dp = dimensions.keyCornerRadius.dp,
    val pillCornerRadius: Dp = if (skin == KeyboardSkinID.SYSTEM) 22.dp else dimensions.keyCornerRadius.dp,
    val topBarHeight: Dp = dimensions.topBarHeight.dp,
    val t9SyllableBarHeight: Dp = dimensions.t9SyllableBarHeight.dp,
    val dictionaryPopupHeight: Dp = dimensions.dictionaryPopupHeight.dp,
    val dictionaryReverseButtonHeight: Dp = dimensions.dictionaryReverseButtonHeight.dp,
    val fontFamily: FontFamily = FontFamily.Default,
    val characterFontWeight: FontWeight = FontWeight.Normal,
    val characterFontSize: TextUnit = when (dimensions.layoutClass) {
        KeyboardLayoutClass.COMPACT -> 22.5.sp
        KeyboardLayoutClass.PAD_PORTRAIT -> 24.sp
        KeyboardLayoutClass.PAD_LANDSCAPE -> 26.sp
    },
    val uppercaseCharacterFontSize: TextUnit = when (dimensions.layoutClass) {
        KeyboardLayoutClass.COMPACT -> 20.5.sp
        KeyboardLayoutClass.PAD_PORTRAIT -> 22.sp
        KeyboardLayoutClass.PAD_LANDSCAPE -> 24.sp
    },
    val functionFontSize: TextUnit = when (dimensions.layoutClass) {
        KeyboardLayoutClass.COMPACT -> 14.5.sp
        KeyboardLayoutClass.PAD_PORTRAIT -> 15.5.sp
        KeyboardLayoutClass.PAD_LANDSCAPE -> 16.5.sp
    },
    val symbolFontSize: TextUnit = when (dimensions.layoutClass) {
        KeyboardLayoutClass.COMPACT -> 19.sp
        KeyboardLayoutClass.PAD_PORTRAIT -> 21.sp
        KeyboardLayoutClass.PAD_LANDSCAPE -> 23.sp
    },
    val isDark: Boolean = false,
    val keyboardBackground: Color = if (isDark) Color(0xFF191C20) else Color(0xFFEAEEF6),
    val characterKeyFill: Color = if (isDark) Color(0xFF2B2E35) else Color(0xFFFFFFFF),
    val functionKeyFill: Color = if (isDark) Color(0xFF373C47) else Color(0xFFD5DCE8),
    val activeFunctionKeyFill: Color = if (isDark) Color(0xFF0842A0) else Color(0xFFD3E3FD),
    val activeFunctionTextColor: Color = if (isDark) Color(0xFFD3E3FD) else Color(0xFF041E49),
    val pressedKeyFill: Color = if (isDark) Color(0xFF474C58) else Color(0xFFCAD2E0),
    val returnKeyFill: Color = if (isDark) Color(0xFF0842A0) else Color(0xFFA8C7FA),
    val returnKeyPressedFill: Color = if (isDark) Color(0xFF0B57D0) else Color(0xFF8AB4F8),
    val returnKeyTextColor: Color = if (isDark) Color(0xFFD3E3FD) else Color(0xFF041E49),
    val prominentReturnKeyFill: Color = if (isDark) Color(0xFFA8C7FA) else Color(0xFF0B57D0),
    val prominentReturnKeyPressedFill: Color = if (isDark) Color(0xFF8AB4F8) else Color(0xFF0842A0),
    val prominentReturnKeyTextColor: Color = if (isDark) Color(0xFF062E6F) else Color(0xFFFFFFFF),
    val keyBorderColor: Color = Color.Transparent,
    val keyBottomLipColor: Color = Color.Transparent,
    val returnKeyBottomLipColor: Color = Color.Transparent,
    val keyHighlightColor: Color = Color.Transparent,
    val keyRingOuterColor: Color = Color.Transparent,
    val boardAuroraColors: List<Color> = emptyList(),
    val neonRimColors: List<Color> = emptyList(),
    val prominentReturnGradientColors: List<Color> = emptyList(),
    val keyShadowColor: Color = if (isDark) Color.Black.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.14f),
    val capsuleFill: Color = if (isDark) Color(0xFF2F343F) else Color(0xFFD8E0EC),
    val capsuleBorderColor: Color = Color.Transparent,
    val primaryCandidateFill: Color = activeFunctionKeyFill,
    val primaryCandidateBorderColor: Color = Color.Transparent,
    val primaryCandidateTextColor: Color = activeFunctionTextColor,
    val toolbarTintColor: Color? = null,
    val primaryTextColor: Color = if (isDark) Color(0xFFE2E2E9) else Color(0xFF191C20),
    val functionTextColor: Color = primaryTextColor,
    val secondaryTextColor: Color = if (isDark) Color(0xFFC3C6CF) else Color(0xFF43474E),
    val tertiaryTextColor: Color = if (isDark) Color(0xFF8D9199) else Color(0xFF73777F),
    val accentTextColor: Color = if (isDark) Color(0xFFA8C7FA) else Color(0xFF0B57D0),
    val separatorColor: Color = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.11f),
    val variantMenuFill: Color = if (isDark) Color(0xFF2B2E35) else Color(0xFFFFFFFF),
    val variantMenuSelectedFill: Color = if (isDark) Color(0xFF474C58) else Color(0xFFD5DCE8)
) {
    val keysAreaHeight: Dp
        get() = dimensions.keysAreaHeight.dp

    val totalHeight: Dp
        get() = dimensions.totalHeight.dp

    fun dictionaryHeight(isReverseLookup: Boolean): Dp =
        dimensions.dictionaryHeight(isReverseLookup).dp

    fun height(
        showingDictionaryPopup: Boolean = false,
        isReverseLookup: Boolean = false,
        showingT9Syllables: Boolean = false
    ): Dp = dimensions.height(showingDictionaryPopup, isReverseLookup, showingT9Syllables).dp

    fun applyingT9CompactMetrics(): NaviKeyboardTheme {
        if (dimensions.layoutClass != KeyboardLayoutClass.COMPACT) return this
        val d = dimensions.applyingT9CompactMetrics()
        return copy(
            dimensions = d,
            keyHeight = d.keyHeight.dp,
            keySpacing = d.keySpacing.dp,
            rowSpacing = d.rowSpacing.dp,
            horizontalPadding = d.horizontalPadding.dp,
            keyCornerRadius = d.keyCornerRadius.dp
        )
    }

    fun toMaterialColorScheme(): ColorScheme = if (isDark) {
        darkColorScheme(
            primary = accentTextColor,
            onPrimary = prominentReturnKeyTextColor,
            primaryContainer = activeFunctionKeyFill,
            onPrimaryContainer = activeFunctionTextColor,
            secondaryContainer = capsuleFill,
            onSecondaryContainer = primaryTextColor,
            background = keyboardBackground,
            onBackground = primaryTextColor,
            surface = characterKeyFill,
            onSurface = primaryTextColor,
            surfaceVariant = functionKeyFill,
            onSurfaceVariant = secondaryTextColor,
            outline = tertiaryTextColor,
            outlineVariant = separatorColor
        )
    } else {
        lightColorScheme(
            primary = accentTextColor,
            onPrimary = prominentReturnKeyTextColor,
            primaryContainer = activeFunctionKeyFill,
            onPrimaryContainer = activeFunctionTextColor,
            secondaryContainer = capsuleFill,
            onSecondaryContainer = primaryTextColor,
            background = keyboardBackground,
            onBackground = primaryTextColor,
            surface = characterKeyFill,
            onSurface = primaryTextColor,
            surfaceVariant = functionKeyFill,
            onSurfaceVariant = secondaryTextColor,
            outline = tertiaryTextColor,
            outlineVariant = separatorColor
        )
    }

    companion object {
        val Light = forSkin(KeyboardSkinID.SYSTEM, isDark = false)
        val Dark = forSkin(KeyboardSkinID.SYSTEM, isDark = true)

        fun forSkin(
            skin: KeyboardSkinID,
            isDark: Boolean,
            layoutClass: KeyboardLayoutClass = KeyboardLayoutClass.COMPACT
        ): NaviKeyboardTheme {
            val dims = NaviKeyboardDimensions.forSkinAndLayout(skin, layoutClass)
            return when (skin) {
                KeyboardSkinID.SYSTEM -> NaviKeyboardTheme(
                    skin = skin,
                    dimensions = dims,
                    isDark = isDark
                )

                KeyboardSkinID.TANAKH -> {
                    val bg = if (isDark) Color(0xFF1C1A17) else Color(0xFFF5EFE3)
                    val charKey = if (isDark) Color(0xFF292520) else Color(0xFFFCF9F2)
                    val funcKey = if (isDark) Color(0xFF221F1B) else Color(0xFFEDE4D3)
                    val pressed = if (isDark) Color(0xFF38322B) else Color(0xFFE3D8C3)
                    val sealRed = if (isDark) Color(0xFFB84D41) else Color(0xFFA54136)
                    val sealPressed = if (isDark) Color(0xFF9E3E33) else Color(0xFF8C352B)
                    val ink = if (isDark) Color(0xFFEDE6DA) else Color(0xFF2B231D)
                    val subInk = if (isDark) Color(0xFFB5AA99) else Color(0xFF6B5E52)
                    val border = if (isDark) Color(0xFF423B32) else Color(0xFFDAD0BE)
                    NaviKeyboardTheme(
                        skin = skin,
                        dimensions = dims,
                        fontFamily = FontFamily.Serif,
                        isDark = isDark,
                        keyboardBackground = bg,
                        characterKeyFill = charKey,
                        functionKeyFill = funcKey,
                        activeFunctionKeyFill = sealRed.copy(alpha = if (isDark) 0.28f else 0.16f).compositeOver(bg),
                        activeFunctionTextColor = if (isDark) Color(0xFFF5CFCB) else Color(0xFF7A261D),
                        pressedKeyFill = pressed,
                        returnKeyFill = sealRed,
                        returnKeyPressedFill = sealPressed,
                        returnKeyTextColor = Color(0xFFFCF8F0),
                        prominentReturnKeyFill = sealRed,
                        prominentReturnKeyPressedFill = sealPressed,
                        prominentReturnKeyTextColor = Color(0xFFFCF8F0),
                        keyBorderColor = border,
                        keyHighlightColor = if (isDark) Color.White.copy(alpha = 0.05f) else Color(0xFFE6DEC8),
                        capsuleFill = if (isDark) Color(0xFF292520) else Color(0xFFECE3D2),
                        capsuleBorderColor = border.copy(alpha = 0.7f),
                        primaryCandidateFill = sealRed.copy(alpha = if (isDark) 0.30f else 0.15f).compositeOver(bg),
                        primaryCandidateBorderColor = sealRed.copy(alpha = 0.45f),
                        primaryCandidateTextColor = if (isDark) Color(0xFFFAD8D4) else Color(0xFF7A261D),
                        toolbarTintColor = subInk,
                        primaryTextColor = ink,
                        functionTextColor = ink,
                        secondaryTextColor = subInk,
                        tertiaryTextColor = subInk.copy(alpha = 0.72f),
                        accentTextColor = sealRed,
                        separatorColor = border.copy(alpha = 0.65f),
                        variantMenuFill = charKey,
                        variantMenuSelectedFill = pressed
                    )
                }

                KeyboardSkinID.HANUKKAH -> {
                    val bg = if (isDark) Color(0xFF0E132A) else Color(0xFFE5ECF9)
                    val charKey = if (isDark) Color(0xFF1A2346) else Color(0xFFFCFDFF)
                    val funcKey = if (isDark) Color(0xFF151C39) else Color(0xFFD8E3F6)
                    val pressed = if (isDark) Color(0xFF344B8A) else Color(0xFFB5D0F6)
                    val border = if (isDark) Color(0xFF3F6BBD).copy(alpha = 0.68f) else Color(0xFFACC3E8)
                    val lip = if (isDark) Color(0xFF0B0F22) else Color(0xFFB5C8E9)
                    val ink = if (isDark) Color(0xFFEDF3FE) else Color(0xFF182A5B)
                    val subInk = if (isDark) Color(0xFFBAD1F5) else Color(0xFF334F8F)
                    val toolbarTint = if (isDark) Color(0xFFA3CCFA) else Color(0xFF2752AB)
                    val shamashTop = if (isDark) Color(0xFFDBA638) else Color(0xFFDAA22F)
                    val shamashBottom = if (isDark) Color(0xFFB87A25) else Color(0xFFB6791D)
                    val shamashFlat = if (isDark) Color(0xFFC78F2E) else Color(0xFFC88E24)
                    val shamashPressed = if (isDark) Color(0xFF96651C) else Color(0xFF996316)
                    val shamashLip = if (isDark) Color(0xFF754D14) else Color(0xFF855513)
                    val shamashInk = Color(0xFFFEFBF5)
                    val aurora = listOf(
                        if (isDark) Color(0xFF1F75F5).copy(alpha = 0.22f) else Color(0xFF2470EB).copy(alpha = 0.14f),
                        if (isDark) Color(0xFF5238B8).copy(alpha = 0.18f) else Color(0xFF5C47D1).copy(alpha = 0.10f),
                        if (isDark) Color(0xFFF5BD42).copy(alpha = 0.16f) else Color(0xFFEBB847).copy(alpha = 0.14f)
                    )
                    val rimColors = listOf(
                        if (isDark) Color(0xFF61ADFF).copy(alpha = 0.55f) else Color(0xFF598FEB).copy(alpha = 0.55f),
                        if (isDark) Color(0xFF6B5CD1).copy(alpha = 0.45f) else Color(0xFF94ADE6).copy(alpha = 0.45f),
                        if (isDark) Color(0xFFE0B85C).copy(alpha = 0.42f) else Color(0xFFD9BA70).copy(alpha = 0.45f)
                    )
                    val capFill = if (isDark) Color(0xFF253462) else Color(0xFFDAE6F9)
                    val capBorder = if (isDark) Color(0xFFE6B84D).copy(alpha = 0.72f) else Color(0xFFC7A657).copy(alpha = 0.75f)
                    val candInk = if (isDark) Color(0xFFF9D574) else Color(0xFF1B46A3)
                    NaviKeyboardTheme(
                        skin = skin,
                        dimensions = dims,
                        fontFamily = FontFamily.SansSerif,
                        characterFontWeight = FontWeight.Medium,
                        isDark = isDark,
                        keyboardBackground = bg,
                        characterKeyFill = charKey,
                        functionKeyFill = funcKey,
                        activeFunctionKeyFill = capFill,
                        activeFunctionTextColor = candInk,
                        pressedKeyFill = pressed,
                        returnKeyFill = shamashFlat,
                        returnKeyPressedFill = shamashPressed,
                        returnKeyTextColor = shamashInk,
                        prominentReturnKeyFill = shamashFlat,
                        prominentReturnKeyPressedFill = shamashPressed,
                        prominentReturnKeyTextColor = shamashInk,
                        keyBorderColor = border,
                        keyBottomLipColor = lip,
                        returnKeyBottomLipColor = shamashLip,
                        boardAuroraColors = aurora,
                        neonRimColors = rimColors,
                        prominentReturnGradientColors = listOf(shamashTop, shamashBottom),
                        capsuleFill = capFill,
                        capsuleBorderColor = capBorder,
                        primaryCandidateFill = capFill,
                        primaryCandidateBorderColor = capBorder,
                        primaryCandidateTextColor = candInk,
                        toolbarTintColor = toolbarTint,
                        primaryTextColor = ink,
                        functionTextColor = subInk,
                        secondaryTextColor = subInk,
                        tertiaryTextColor = subInk.copy(alpha = 0.72f),
                        accentTextColor = shamashFlat,
                        separatorColor = border.copy(alpha = 0.65f),
                        variantMenuFill = if (isDark) Color(0xFF1B2446) else Color(0xFFFCFDFF),
                        variantMenuSelectedFill = if (isDark) Color(0xFF32467C) else Color(0xFFD5E3F9)
                    )
                }
            }
        }
    }
}

val LocalNaviKeyboardTheme = staticCompositionLocalOf { NaviKeyboardTheme.Light }

@Composable
@ReadOnlyComposable
fun resolveNaviKeyboardTheme(
    skin: KeyboardSkinID = KeyboardSkinID.SYSTEM,
    layoutClass: KeyboardLayoutClass = KeyboardLayoutClass.COMPACT,
    darkOverride: Boolean? = null
): NaviKeyboardTheme {
    val isDark = darkOverride ?: isSystemInDarkTheme()
    val context = LocalContext.current
    val fallbackFont = when (skin) {
        KeyboardSkinID.TANAKH -> NaviFonts.serif(context)
        KeyboardSkinID.SYSTEM, KeyboardSkinID.HANUKKAH -> NaviFonts.sansSerif(context)
    }
    if (skin != KeyboardSkinID.SYSTEM) {
        return NaviKeyboardTheme
            .forSkin(skin = skin, isDark = isDark, layoutClass = layoutClass)
            .copy(fontFamily = fallbackFont)
    }
    val dims = NaviKeyboardDimensions.forSkinAndLayout(KeyboardSkinID.SYSTEM, layoutClass)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val scheme = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        val bg = if (isDark) scheme.surfaceContainerLow else scheme.surfaceContainer
        val charKey = if (isDark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest
        val funcKey = scheme.secondaryContainer
            .copy(alpha = if (isDark) 0.72f else 0.78f)
            .compositeOver(bg)
        val pressed = if (isDark) {
            scheme.surfaceBright
        } else {
            scheme.secondaryContainer.compositeOver(scheme.surfaceContainerHighest)
        }
        return NaviKeyboardTheme(
            skin = KeyboardSkinID.SYSTEM,
            dimensions = dims,
            fontFamily = fallbackFont,
            isDark = isDark,
            keyboardBackground = bg,
            characterKeyFill = charKey,
            functionKeyFill = funcKey,
            activeFunctionKeyFill = scheme.primaryContainer,
            activeFunctionTextColor = scheme.onPrimaryContainer,
            pressedKeyFill = pressed,
            returnKeyFill = scheme.primaryContainer,
            returnKeyPressedFill = scheme.primary.copy(alpha = 0.25f).compositeOver(scheme.primaryContainer),
            returnKeyTextColor = scheme.onPrimaryContainer,
            prominentReturnKeyFill = scheme.primary,
            prominentReturnKeyPressedFill = scheme.primary.copy(alpha = 0.85f).compositeOver(Color.Black),
            prominentReturnKeyTextColor = scheme.onPrimary,
            capsuleFill = scheme.secondaryContainer.copy(alpha = if (isDark) 0.55f else 0.65f).compositeOver(bg),
            primaryCandidateFill = scheme.primaryContainer,
            primaryCandidateTextColor = scheme.onPrimaryContainer,
            primaryTextColor = scheme.onSurface,
            functionTextColor = scheme.onSurface,
            secondaryTextColor = scheme.onSurfaceVariant,
            tertiaryTextColor = scheme.outline,
            accentTextColor = scheme.primary,
            separatorColor = scheme.outlineVariant.copy(alpha = 0.55f),
            variantMenuFill = charKey,
            variantMenuSelectedFill = pressed
        )
    }
    return NaviKeyboardTheme
        .forSkin(skin = KeyboardSkinID.SYSTEM, isDark = isDark, layoutClass = layoutClass)
        .copy(fontFamily = fallbackFont)
}

@Composable
@ReadOnlyComposable
fun currentNaviKeyboardTheme(): NaviKeyboardTheme = LocalNaviKeyboardTheme.current
