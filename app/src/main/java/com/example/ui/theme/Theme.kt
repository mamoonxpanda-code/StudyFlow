package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class StudyFlowExtendedColors(
    val glowPrimary: Color = ElectricBlueGlow,
    val cyanAccent: Color = CyanPulse,
    val success: Color = EmeraldSuccess,
    val warning: Color = AmberWarning,
    val danger: Color = CoralDanger,
    val cardSurface: Color = DeepNavyCard,
    val cardElevated: Color = DeepNavyElevated,
    val cardBorder: Color = DeepNavyBorder,
    val textMuted: Color = TextMuted
)

val LocalStudyFlowColors = staticCompositionLocalOf { StudyFlowExtendedColors() }

enum class StudyFlowThemeVariant(val label: String) {
    MIDNIGHT("Midnight Electric"),
    DEEP_SPACE("Deep Space Navy"),
    OLED_BLUE("Pure OLED Blue");

    companion object {
        fun fromRaw(raw: String?): StudyFlowThemeVariant =
            entries.firstOrNull { it.name == raw } ?: MIDNIGHT
    }
}

private fun colorSchemeFor(variant: StudyFlowThemeVariant) = when (variant) {
    StudyFlowThemeVariant.MIDNIGHT -> darkColorScheme(
        primary = ElectricBlue,
        onPrimary = Color(0xFF001426),
        primaryContainer = ElectricBlueSoft,
        onPrimaryContainer = TextPrimary,
        secondary = CyanPulse,
        onSecondary = Color(0xFF001F1C),
        secondaryContainer = Color(0xFF10344A),
        onSecondaryContainer = TextPrimary,
        tertiary = IndigoAccent,
        onTertiary = TextPrimary,
        background = MidnightBlack,
        onBackground = TextPrimary,
        surface = DeepNavy,
        onSurface = TextPrimary,
        surfaceVariant = DeepNavyCard,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = MidnightOled,
        surfaceContainerLow = Color(0xFF0A1121),
        surfaceContainer = DeepNavy,
        surfaceContainerHigh = DeepNavyCard,
        surfaceContainerHighest = DeepNavyElevated,
        outline = DeepNavyBorder,
        outlineVariant = Color(0xFF172646),
        error = CoralDanger,
        onError = Color(0xFF28000A)
    )
    StudyFlowThemeVariant.DEEP_SPACE -> darkColorScheme(
        primary = ElectricBlueBright,
        onPrimary = Color(0xFF001829),
        primaryContainer = Color(0xFF163D6E),
        onPrimaryContainer = TextPrimary,
        secondary = IndigoAccent,
        onSecondary = TextPrimary,
        secondaryContainer = Color(0xFF1E2D5E),
        onSecondaryContainer = TextPrimary,
        tertiary = CyanPulse,
        onTertiary = Color(0xFF001F1C),
        background = DeepSpaceBg,
        onBackground = TextPrimary,
        surface = Color(0xFF121C38),
        onSurface = TextPrimary,
        surfaceVariant = Color(0xFF18254A),
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = MidnightBlack,
        surfaceContainerLow = Color(0xFF0F1730),
        surfaceContainer = Color(0xFF14203F),
        surfaceContainerHigh = Color(0xFF1A2950),
        surfaceContainerHighest = Color(0xFF213463),
        outline = Color(0xFF2A4278),
        outlineVariant = Color(0xFF1E315C),
        error = CoralDanger,
        onError = Color(0xFF28000A)
    )
    StudyFlowThemeVariant.OLED_BLUE -> darkColorScheme(
        primary = ElectricBlue,
        onPrimary = Color(0xFF001426),
        primaryContainer = Color(0xFF0C2E52),
        onPrimaryContainer = TextPrimary,
        secondary = CyanPulse,
        onSecondary = Color(0xFF001F1C),
        secondaryContainer = Color(0xFF092536),
        onSecondaryContainer = TextPrimary,
        tertiary = ElectricBlueBright,
        onTertiary = Color(0xFF001829),
        background = MidnightOled,
        onBackground = TextPrimary,
        surface = Color(0xFF070C17),
        onSurface = TextPrimary,
        surfaceVariant = Color(0xFF0C1426),
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF050912),
        surfaceContainer = Color(0xFF0A1120),
        surfaceContainerHigh = Color(0xFF101A30),
        surfaceContainerHighest = Color(0xFF162442),
        outline = Color(0xFF1C3057),
        outlineVariant = Color(0xFF111E38),
        error = CoralDanger,
        onError = Color(0xFF28000A)
    )
}

val StudyFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun StudyFlowTheme(
    variant: StudyFlowThemeVariant = StudyFlowThemeVariant.MIDNIGHT,
    content: @Composable () -> Unit
) {
    val extendedColors = when (variant) {
        StudyFlowThemeVariant.MIDNIGHT -> StudyFlowExtendedColors()
        StudyFlowThemeVariant.DEEP_SPACE -> StudyFlowExtendedColors(
            cardSurface = Color(0xFF152242),
            cardElevated = Color(0xFF1D2E57),
            cardBorder = Color(0xFF2A4278)
        )
        StudyFlowThemeVariant.OLED_BLUE -> StudyFlowExtendedColors(
            cardSurface = Color(0xFF0A1120),
            cardElevated = Color(0xFF111C33),
            cardBorder = Color(0xFF1B3057)
        )
    }

    CompositionLocalProvider(LocalStudyFlowColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorSchemeFor(variant),
            typography = StudyFlowTypography,
            shapes = StudyFlowShapes,
            content = content
        )
    }
}
