package com.freeworkbench.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.freeworkbench.app.data.model.ThemeMode

data class WorkbenchExtraColors(
    val sidebarBg: Color,
    val cardBg: Color,
    val userBubbleBg: Color,
    val codeBlockBg: Color,
    val hairlineBorder: Color,
    val textMuted: Color,
    val isDark: Boolean,
)

val LocalWorkbenchColors = staticCompositionLocalOf {
    WorkbenchExtraColors(
        sidebarBg = CharcoalSidebar,
        cardBg = CharcoalSurface,
        userBubbleBg = CharcoalBubble,
        codeBlockBg = Color(0xFF141416),
        hairlineBorder = CharcoalBorder,
        textMuted = CharcoalTextSecondary,
        isDark = true,
    )
}

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0D0D0D),
    onPrimary = Color(0xFFFFFFFF),
    secondary = EmeraldAccent,
    onSecondary = Color(0xFFFFFFFF),
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightBg,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurface,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = LightBorder,
)

private val CharcoalDarkScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF111111),
    secondary = EmeraldAccent,
    onSecondary = Color(0xFFFFFFFF),
    background = CharcoalBg,
    onBackground = CharcoalTextPrimary,
    surface = CharcoalBg,
    onSurface = CharcoalTextPrimary,
    surfaceVariant = CharcoalSurface,
    onSurfaceVariant = CharcoalTextSecondary,
    outline = CharcoalBorder,
    outlineVariant = CharcoalBorder,
)

private val OledDarkScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    secondary = EmeraldAccent,
    onSecondary = Color(0xFFFFFFFF),
    background = OledBg,
    onBackground = CharcoalTextPrimary,
    surface = OledBg,
    onSurface = CharcoalTextPrimary,
    surfaceVariant = OledSurface,
    onSurfaceVariant = CharcoalTextSecondary,
    outline = OledBorder,
    outlineVariant = OledBorder,
)

@Composable
fun FreeWorkbenchTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK_CHARCOAL, ThemeMode.DARK_OLED -> true
    }
    val useOled = themeMode == ThemeMode.DARK_OLED

    val scheme = when {
        !useDark -> LightScheme
        useOled -> OledDarkScheme
        else -> CharcoalDarkScheme
    }

    val extras = when {
        !useDark -> WorkbenchExtraColors(
            sidebarBg = LightSidebar,
            cardBg = LightSurface,
            userBubbleBg = LightBubble,
            codeBlockBg = Color(0xFFF6F8FA),
            hairlineBorder = LightBorder,
            textMuted = LightTextSecondary,
            isDark = false,
        )
        useOled -> WorkbenchExtraColors(
            sidebarBg = OledSidebar,
            cardBg = OledSurface,
            userBubbleBg = OledBubble,
            codeBlockBg = Color(0xFF0D0D0F),
            hairlineBorder = OledBorder,
            textMuted = CharcoalTextSecondary,
            isDark = true,
        )
        else -> WorkbenchExtraColors(
            sidebarBg = CharcoalSidebar,
            cardBg = CharcoalSurface,
            userBubbleBg = CharcoalBubble,
            codeBlockBg = Color(0xFF141416),
            hairlineBorder = CharcoalBorder,
            textMuted = CharcoalTextSecondary,
            isDark = true,
        )
    }

    CompositionLocalProvider(LocalWorkbenchColors provides extras) {
        MaterialTheme(
            colorScheme = scheme,
            typography = WorkbenchTypography,
            content = content,
        )
    }
}
