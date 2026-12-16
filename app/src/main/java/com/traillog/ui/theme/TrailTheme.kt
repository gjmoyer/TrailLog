package com.traillog.ui.theme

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traillog.R
import com.traillog.core.domain.settings.ThemeMode

val TrailPrimary = Color(0xFF116550)
// Fixed route accents stay independent of wallpaper colors.
val TrailRoute = Color(0xFFE75522)
val TrailRouteDark = Color(0xFFFFAC7B)

private val LightScheme = lightColorScheme(
    primary = TrailPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEFE5),
    onPrimaryContainer = Color(0xFF094834),
    secondary = Color(0xFF44665B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4F1E9),
    onSecondaryContainer = Color(0xFF155140),
    tertiary = Color(0xFFA54814),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE9D4),
    onTertiaryContainer = Color(0xFF783408),
    background = Color(0xFFF5F7F5),
    onBackground = Color(0xFF142C26),
    surface = Color(0xFFF5F7F5),
    onSurface = Color(0xFF142C26),
    surfaceVariant = Color(0xFFE8EEE9),
    onSurfaceVariant = Color(0xFF5A6B65),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEEF2EF),
    surfaceContainerHigh = Color(0xFFE7EDE9),
    surfaceContainerHighest = Color(0xFFE0E8E3),
    outline = Color(0xFF74857E),
    outlineVariant = Color(0xFFDCE5DF),
    inverseSurface = Color(0xFF193D33),
    inverseOnSurface = Color(0xFFF4F8F5),
    inversePrimary = Color(0xFF91E4BE)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF87DDBA),
    onPrimary = Color(0xFF052F23),
    primaryContainer = Color(0xFF184F40),
    onPrimaryContainer = Color(0xFFCBF8E6),
    secondary = Color(0xFFAACFBF),
    onSecondary = Color(0xFF173C2F),
    secondaryContainer = Color(0xFF244338),
    onSecondaryContainer = Color(0xFFB4EBD3),
    tertiary = TrailRouteDark,
    onTertiary = Color(0xFF4D220A),
    tertiaryContainer = Color(0xFF513019),
    onTertiaryContainer = Color(0xFFFFDBB7),
    background = Color(0xFF0E1714),
    onBackground = Color(0xFFECF4F0),
    surface = Color(0xFF0E1714),
    onSurface = Color(0xFFECF4F0),
    surfaceVariant = Color(0xFF23362F),
    onSurfaceVariant = Color(0xFFB0C2BA),
    surfaceContainerLowest = Color(0xFF0B1210),
    surfaceContainerLow = Color(0xFF192620),
    surfaceContainer = Color(0xFF21322B),
    surfaceContainerHigh = Color(0xFF2A3D35),
    surfaceContainerHighest = Color(0xFF324940),
    outline = Color(0xFF869D92),
    outlineVariant = Color(0xFF30433A),
    inverseSurface = Color(0xFFDBEEE3),
    inverseOnSurface = Color(0xFF132D24),
    inversePrimary = TrailPrimary
)

private val TrailShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

private val Jakarta = FontFamily(
    listOf(400, 500, 600, 700, 800).map { weight ->
        Font(
            resId = R.font.plus_jakarta_sans,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight))
        )
    }
)

private fun type(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
    fontFamily = Jakarta,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = spacing.sp
)

private val TrailTypography = Typography(
    displaySmall = type(42, 52, FontWeight.ExtraBold, -1.6),
    headlineLarge = type(32, 40, FontWeight.ExtraBold, -1.0),
    headlineMedium = type(28, 36, FontWeight.ExtraBold, -0.8),
    headlineSmall = type(24, 32, FontWeight.Bold, -0.7),
    titleLarge = type(21, 28, FontWeight.Bold, -0.5),
    titleMedium = type(16, 22, FontWeight.Bold, -0.3),
    titleSmall = type(14, 20, FontWeight.Bold, -0.15),
    bodyLarge = type(16, 24, FontWeight.Medium),
    bodyMedium = type(14, 21, FontWeight.Medium),
    bodySmall = type(12, 18, FontWeight.Medium),
    labelLarge = type(14, 20, FontWeight.Bold),
    labelMedium = type(13, 18, FontWeight.SemiBold),
    labelSmall = type(11, 16, FontWeight.Bold, 0.2)
)

/** Tabular figures so live timers and distances do not jitter horizontally. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

object TrailBreakpoints {
    /** Bottom navigation bar becomes a navigation rail. */
    val MediumWidth = 600.dp

    /** Content stops stretching and centers at this width. */
    val ExpandedWidth = 840.dp

    /** Detail content cap on very large and unfolded screens. */
    val DetailMaxWidth = 720.dp

    /** Record bottom panel cap. */
    val RecordPanelMaxWidth = 640.dp
}

@Composable
fun resolveDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun TrailLogTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    content: @Composable () -> Unit
) {
    val dark = resolveDarkTheme(themeMode)
    val context = LocalContext.current
    val scheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) DarkScheme else LightScheme
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = TrailTypography,
        shapes = TrailShapes,
        content = content
    )
}
