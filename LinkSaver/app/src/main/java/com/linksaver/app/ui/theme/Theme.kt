package com.linksaver.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Apple Human Interface Guidelines inspired design tokens.
 *
 * The palette mirrors the iOS system colour set (light and dark), while the type
 * scale follows the iOS text styles. SF Pro and SF Symbols are Apple-licensed and
 * cannot be bundled in an Android APK, so the platform sans-serif family is used
 * with matching sizes, weights and line heights instead.
 */
@Immutable
data class LinkSaverColors(
    val background: Color,
    val card: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val controlStroke: Color,
    val blue: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val purple: Color,
    val gray: Color,
    val fill: Color,
    val secondaryFill: Color,
    val track: Color,
    val tabBar: Color,
    val barBackground: Color,
    val alertBackground: Color,
    val onAccent: Color = Color.White
)

private val LightColors = LinkSaverColors(
    background = Color(0xFFF2F2F7),          // systemGroupedBackground
    card = Color(0xFFFFFFFF),                // secondarySystemGroupedBackground
    label = Color(0xFF000000),
    secondaryLabel = Color(0x993C3C43),      // 60 % label
    tertiaryLabel = Color(0x4D3C3C43),       // 30 % label
    separator = Color(0x4A3C3C43),           // separator / opaqueSeparator
    controlStroke = Color(0xFFC7C7CC),
    blue = Color(0xFF007AFF),                // systemBlue
    green = Color(0xFF34C759),               // systemGreen
    red = Color(0xFFFF3B30),                 // systemRed
    orange = Color(0xFFFF9500),              // systemOrange
    purple = Color(0xFFAF52DE),              // systemPurple
    gray = Color(0xFF8E8E93),                // systemGray
    fill = Color(0x1F787880),                // tertiarySystemFill
    secondaryFill = Color(0x14787880),       // quaternarySystemFill
    track = Color(0xFFE5E5EA),               // systemGray5
    tabBar = Color(0xFFF9F9F9),
    barBackground = Color(0xFFF2F2F7),
    alertBackground = Color(0xFFF2F2F7)
)

private val DarkColors = LinkSaverColors(
    background = Color(0xFF000000),
    card = Color(0xFF1C1C1E),
    label = Color(0xFFFFFFFF),
    secondaryLabel = Color(0x99EBEBF5),
    tertiaryLabel = Color(0x4DEBEBF5),
    separator = Color(0x99545458),
    controlStroke = Color(0xFF48484A),
    blue = Color(0xFF0A84FF),
    green = Color(0xFF30D158),
    red = Color(0xFFFF453A),
    orange = Color(0xFFFF9A0A),
    purple = Color(0xFFBF5AF2),
    gray = Color(0xFF8E8E93),
    fill = Color(0x5C787880),
    secondaryFill = Color(0x33787880),
    track = Color(0xFF2C2C2E),
    tabBar = Color(0xFF1C1C1E),
    barBackground = Color(0xFF000000),
    alertBackground = Color(0xFF1C1C1E)
)

/**
 * iOS text styles: Large Title, Title 2/3, Headline, Body, Subheadline, Footnote,
 * Caption 1/2. Values are expressed in sp, which maps closely to iOS points.
 */
@Immutable
data class LinkSaverTypography(
    val largeTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 41.sp,
        letterSpacing = 0.37.sp
    ),
    val title2: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 25.sp
    ),
    val headline: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    val body: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    val subheadline: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    val footnote: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    val caption: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    val caption2: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 13.sp
    ),
    val button: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    val tab: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp
    )
)

private val AppTypography = LinkSaverTypography()

val LocalLinkSaverColors = staticCompositionLocalOf { LightColors }
val LocalLinkSaverTypography = staticCompositionLocalOf { AppTypography }

/** Compact accessors used by every screen and component. */
object LinkSaverDesign {
    val colors: LinkSaverColors
        @Composable get() = LocalLinkSaverColors.current

    val type: LinkSaverTypography
        @Composable get() = LocalLinkSaverTypography.current
}

@Composable
private fun Transition<Boolean>.animatedToken(
    label: String,
    selector: (LinkSaverColors) -> Color
): Color = animateColor(
    transitionSpec = { tween(durationMillis = 360) },
    label = label
) { dark -> selector(if (dark) DarkColors else LightColors) }.value

@Composable
fun LinkSaverTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Animating the palette gives light/dark switches a smooth cross-fade without
    // rebuilding the whole activity or losing local UI state (tab, dialogs, scroll).
    val transition = updateTransition(targetState = darkTheme, label = "appearance")
    val colors = LinkSaverColors(
        background = transition.animatedToken("background") { it.background },
        card = transition.animatedToken("card") { it.card },
        label = transition.animatedToken("label") { it.label },
        secondaryLabel = transition.animatedToken("secondaryLabel") { it.secondaryLabel },
        tertiaryLabel = transition.animatedToken("tertiaryLabel") { it.tertiaryLabel },
        separator = transition.animatedToken("separator") { it.separator },
        controlStroke = transition.animatedToken("controlStroke") { it.controlStroke },
        blue = transition.animatedToken("blue") { it.blue },
        green = transition.animatedToken("green") { it.green },
        red = transition.animatedToken("red") { it.red },
        orange = transition.animatedToken("orange") { it.orange },
        purple = transition.animatedToken("purple") { it.purple },
        gray = transition.animatedToken("gray") { it.gray },
        fill = transition.animatedToken("fill") { it.fill },
        secondaryFill = transition.animatedToken("secondaryFill") { it.secondaryFill },
        track = transition.animatedToken("track") { it.track },
        tabBar = transition.animatedToken("tabBar") { it.tabBar },
        barBackground = transition.animatedToken("barBackground") { it.barBackground },
        alertBackground = transition.animatedToken("alertBackground") { it.alertBackground }
    )
    CompositionLocalProvider(
        LocalLinkSaverColors provides colors,
        LocalLinkSaverTypography provides AppTypography,
        content = content
    )
}
