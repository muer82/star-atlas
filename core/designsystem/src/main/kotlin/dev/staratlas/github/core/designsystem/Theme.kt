package dev.staratlas.github.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Blue = Color(0xFF2563EB)
private val DeepBlue = Color(0xFF0B3B9A)
private val Sky = Color(0xFF60A5FA)

private val LightColors = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF0B2A66),
    secondary = Color(0xFF4F6485),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3ECFA),
    onSecondaryContainer = Color(0xFF1B2F4F),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF134E4A),
    background = Color(0xFFF4F7FC),
    onBackground = Color(0xFF101828),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101828),
    surfaceVariant = Color(0xFFEEF3FA),
    onSurfaceVariant = Color(0xFF516078),
    outline = Color(0xFFBECBE0),
    outlineVariant = Color(0xFFE1E9F3),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFF1F5FB),
    surfaceContainerHigh = Color(0xFFEAF0F8),
    surfaceContainerHighest = Color(0xFFE4ECF6),
    inverseSurface = Color(0xFF1E293B),
    inverseOnSurface = Color(0xFFF1F5F9),
    inversePrimary = Color(0xFF93C5FD),
    scrim = Color(0xFF0A1220),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8DB5FF),
    onPrimary = Color(0xFF082A63),
    primaryContainer = Color(0xFF1B3D78),
    onPrimaryContainer = Color(0xFFD8E6FF),
    secondary = Color(0xFFB2C4DF),
    onSecondary = Color(0xFF1D314C),
    secondaryContainer = Color(0xFF253B5A),
    onSecondaryContainer = Color(0xFFD6E4FF),
    tertiary = Color(0xFF7CDDD0),
    onTertiary = Color(0xFF003732),
    tertiaryContainer = Color(0xFF114F49),
    onTertiaryContainer = Color(0xFFA7F3EA),
    background = Color(0xFF090F1B),
    onBackground = Color(0xFFE7EDF8),
    surface = Color(0xFF101827),
    onSurface = Color(0xFFE7EDF8),
    surfaceVariant = Color(0xFF182337),
    onSurfaceVariant = Color(0xFFA7B5CB),
    outline = Color(0xFF52627C),
    outlineVariant = Color(0xFF26344A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF5B1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerLowest = Color(0xFF060B14),
    surfaceContainerLow = Color(0xFF0D1524),
    surfaceContainer = Color(0xFF131D2E),
    surfaceContainerHigh = Color(0xFF182437),
    surfaceContainerHighest = Color(0xFF1D2A3E),
    inverseSurface = Color(0xFFE7EDF8),
    inverseOnSurface = Color(0xFF1A2233),
    inversePrimary = Blue,
    scrim = Color.Black,
)

@Immutable
data class AtlasExtraColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val cardBorder: Color,
    val heroGradient: List<Color>,
    val softBlue: Color,
)

private val LightExtras = AtlasExtraColors(
    success = Color(0xFF15803D),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF14532D),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF78350F),
    cardBorder = Color(0xFFE1E9F3),
    heroGradient = listOf(DeepBlue, Blue, Color(0xFF3B82F6), Sky),
    softBlue = Color(0xFFEAF2FF),
)

private val DarkExtras = AtlasExtraColors(
    success = Color(0xFF86EFAC),
    successContainer = Color(0xFF113D27),
    onSuccessContainer = Color(0xFFBBF7D0),
    warning = Color(0xFFFCD34D),
    warningContainer = Color(0xFF4A3310),
    onWarningContainer = Color(0xFFFDE68A),
    cardBorder = Color(0xFF223149),
    heroGradient = listOf(Color(0xFF071B46), Color(0xFF123A80), Color(0xFF1D4FA8), Color(0xFF2563C9)),
    softBlue = Color(0xFF152740),
)

val LocalAtlasExtraColors = staticCompositionLocalOf { LightExtras }

val AtlasTypography: Typography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp),
        bodySmall = base.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp),
    )
}

val AtlasShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Brand-blue Material 3 theme. `darkTheme` is resolved by the caller from the persisted app
 * preference (never implicitly from the system unless the user chose "follow system"). When dynamic
 * color is enabled on Android 12+, Material You replaces the brand palette.
 */
@Composable
fun StarAtlasTheme(
    darkTheme: Boolean,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val extras = if (darkTheme) DarkExtras else LightExtras
    CompositionLocalProvider(LocalAtlasExtraColors provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AtlasTypography,
            shapes = AtlasShapes,
            content = content,
        )
    }
}

@Composable
fun resolveDarkTheme(themeModeIsDark: Boolean, themeModeIsSystem: Boolean): Boolean =
    if (themeModeIsSystem) isSystemInDarkTheme() else themeModeIsDark

fun textStyleMono(style: TextStyle): TextStyle = style.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
