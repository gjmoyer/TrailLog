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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.traillog.core.domain.settings.ThemeMode

/**
 * TrailLog design system.
 *
 * Brand fallback palette is deep pine on warm stone with a restrained ochre
 * accent. The accent is reserved for the record actions, the map route, and
 * the elevation chart, so it keeps meaning. Dynamic color is available as a
 * setting and never recolors the route or chart lines.
 */

val TrailPrimary = Color(0xFF2F6B3A)
val TrailPrimaryContainer = Color(0xFFD3E8D2)
val TrailSecondary = Color(0xFF52634F)
val TrailSecondaryContainer = Color(0xFFD6E8CF)
val TrailTertiary = Color(0xFFAF5E14)
val TrailTertiaryContainer = Color(0xFFFFDCBE)
val TrailBackground = Color(0xFFF6F3EC)
val TrailSurfaceContainerLowest = Color(0xFFFFFFFF)
val TrailSurfaceContainerLow = Color(0xFFF0EEE6)
val TrailSurfaceContainer = Color(0xFFEBE8DF)
val TrailSurfaceContainerHigh = Color(0xFFE5E2D7)
val TrailSurfaceContainerHighest = Color(0xFFDFDBCE)
val TrailOnSurface = Color(0xFF1A1C18)
val TrailOnSurfaceVariant = Color(0xFF44483F)
val TrailOutline = Color(0xFF74796E)
val TrailOutlineVariant = Color(0xFFC4C8BB)

val ForestPrimary = Color(0xFF8ED598)
val ForestPrimaryContainer = Color(0xFF1B4D2E)
val ForestSecondaryContainer = Color(0xFF3B4D36)
val ForestTertiary = Color(0xFFFFB77A)
val ForestTertiaryContainer = Color(0xFF6B3A0A)
val ForestBackground = Color(0xFF111410)
val ForestSurfaceContainerLowest = Color(0xFF0A0C0A)
val ForestSurfaceContainerLow = Color(0xFF171A16)
val ForestSurfaceContainer = Color(0xFF1B1F1A)
val ForestSurfaceContainerHigh = Color(0xFF252A24)
val ForestSurfaceContainerHighest = Color(0xFF2F342E)
val ForestOnSurface = Color(0xFFE3E6DB)
val ForestOnSurfaceVariant = Color(0xFFC4C8BB)
val ForestOutlineVariant = Color(0xFF44483F)

/** Fixed route and chart colors in both themes, independent of dynamic color. */
val TrailRoute = Color(0xFFD84315)
val TrailRouteDark = Color(0xFFFFAB91)

private val LightScheme = lightColorScheme(
    primary = TrailPrimary,
    onPrimary = Color.White,
    primaryContainer = TrailPrimaryContainer,
    onPrimaryContainer = Color(0xFF00210A),
    secondary = TrailSecondary,
    onSecondary = Color.White,
    secondaryContainer = TrailSecondaryContainer,
    onSecondaryContainer = Color(0xFF0E1F0D),
    tertiary = TrailTertiary,
    onTertiary = Color.White,
    tertiaryContainer = TrailTertiaryContainer,
    onTertiaryContainer = Color(0xFF2E1600),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = TrailBackground,
    onBackground = TrailOnSurface,
    surface = TrailBackground,
    onSurface = TrailOnSurface,
    surfaceVariant = TrailSurfaceContainer,
    onSurfaceVariant = TrailOnSurfaceVariant,
    surfaceContainerLowest = TrailSurfaceContainerLowest,
    surfaceContainerLow = TrailSurfaceContainerLow,
    surfaceContainer = TrailSurfaceContainer,
    surfaceContainerHigh = TrailSurfaceContainerHigh,
    surfaceContainerHighest = TrailSurfaceContainerHighest,
    outline = TrailOutline,
    outlineVariant = TrailOutlineVariant,
    inverseSurface = Color(0xFF2F312B),
    inverseOnSurface = Color(0xFFF2F1E9),
    inversePrimary = Color(0xFF8ED598)
)

private val DarkScheme = darkColorScheme(
    primary = ForestPrimary,
    onPrimary = Color(0xFF003914),
    primaryContainer = ForestPrimaryContainer,
    onPrimaryContainer = Color(0xFFC8F2D0),
    secondary = Color(0xFFB9CCB2),
    onSecondary = Color(0xFF24351F),
    secondaryContainer = ForestSecondaryContainer,
    onSecondaryContainer = Color(0xFFD3E8D2),
    tertiary = ForestTertiary,
    onTertiary = Color(0xFF4A2600),
    tertiaryContainer = ForestTertiaryContainer,
    onTertiaryContainer = Color(0xFFFFDCBE),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFFDAD6),
    background = ForestBackground,
    onBackground = ForestOnSurface,
    surface = ForestBackground,
    onSurface = ForestOnSurface,
    surfaceVariant = ForestSurfaceContainer,
    onSurfaceVariant = ForestOnSurfaceVariant,
    surfaceContainerLowest = ForestSurfaceContainerLowest,
    surfaceContainerLow = ForestSurfaceContainerLow,
    surfaceContainer = ForestSurfaceContainer,
    surfaceContainerHigh = ForestSurfaceContainerHigh,
    surfaceContainerHighest = ForestSurfaceContainerHighest,
    outline = Color(0xFF8E9388),
    outlineVariant = ForestOutlineVariant,
    inverseSurface = Color(0xFFE3E6DB),
    inverseOnSurface = Color(0xFF1A1C18),
    inversePrimary = TrailPrimary
)

val TrailShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val BaseTypography = Typography()

val TrailTypography = Typography(
    displaySmall = BaseTypography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = BaseTypography.bodyLarge,
    bodyMedium = BaseTypography.bodyMedium,
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.Medium),
    labelMedium = BaseTypography.labelMedium
)

/** Tabular figures so live timers and distances do not jitter horizontally. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

object TrailSpacing {
    val Xxs = 2.dp
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
    val Xxl = 32.dp
    val Xxxl = 48.dp
}

object TrailBreakpoints {
    /** Bottom navigation bar becomes a navigation rail, grids gain a column. */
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
