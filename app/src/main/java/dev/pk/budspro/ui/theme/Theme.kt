@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.pk.budspro.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val ExpressiveLightColorScheme = lightColorScheme(
    primary = Color(0xFF3E4FD6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDEE2FF),
    onPrimaryContainer = Color(0xFF0A166A),
    secondary = Color(0xFF006B6E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF9DF0F4),
    onSecondaryContainer = Color(0xFF002021),
    tertiary = Color(0xFF9A3E63),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9E3),
    onTertiaryContainer = Color(0xFF3E001E),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6F7FF),
    onBackground = Color(0xFF181B26),
    surface = Color(0xFFF6F7FF),
    onSurface = Color(0xFF181B26),
    surfaceVariant = Color(0xFFE2E4F4),
    onSurfaceVariant = Color(0xFF45485B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F1FC),
    surfaceContainer = Color(0xFFEAEBF7),
    surfaceContainerHigh = Color(0xFFE3E5F2),
    surfaceContainerHighest = Color(0xFFDCDEEC),
    outline = Color(0xFF75788D),
    outlineVariant = Color(0xFFC5C7D9),
)

private val ExpressiveDarkColorScheme = darkColorScheme(
    primary = Color(0xFFBAC3FF),
    onPrimary = Color(0xFF0C1D8E),
    primaryContainer = Color(0xFF2537BA),
    onPrimaryContainer = Color(0xFFDEE2FF),
    secondary = Color(0xFF7AD4D8),
    onSecondary = Color(0xFF003739),
    secondaryContainer = Color(0xFF004F52),
    onSecondaryContainer = Color(0xFF9DF0F4),
    tertiary = Color(0xFFFFB0C9),
    onTertiary = Color(0xFF5F1135),
    tertiaryContainer = Color(0xFF7C274B),
    onTertiaryContainer = Color(0xFFFFD9E3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF10121B),
    onBackground = Color(0xFFE3E4F1),
    surface = Color(0xFF10121B),
    onSurface = Color(0xFFE3E4F1),
    surfaceVariant = Color(0xFF444759),
    onSurfaceVariant = Color(0xFFC5C7D9),
    surfaceContainerLowest = Color(0xFF0B0D15),
    surfaceContainerLow = Color(0xFF171A25),
    surfaceContainer = Color(0xFF1C1F2B),
    surfaceContainerHigh = Color(0xFF262A38),
    surfaceContainerHighest = Color(0xFF313545),
    outline = Color(0xFF8F91A3),
    outlineVariant = Color(0xFF444759),
)

val BudsShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun BudsProTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor -> if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> ExpressiveDarkColorScheme
        else -> ExpressiveLightColorScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = BudsShapes,
        typography = BudsTypography,
        content = content,
    )
}
