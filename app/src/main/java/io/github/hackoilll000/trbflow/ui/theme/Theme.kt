package io.github.hackoilll000.trbflow.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColors = darkColorScheme(
    primary = CyanSignature,
    onPrimary = DeepObsidian,
    primaryContainer = Color(0xFF0B3538),
    onPrimaryContainer = Color(0xFFB2FBF2),
    secondary = IceBlue,
    onSecondary = DeepObsidian,
    secondaryContainer = Color(0xFF132A45),
    onSecondaryContainer = Color(0xFFCFE9FF),
    tertiary = EmeraldAccent,
    onTertiary = DeepObsidian,
    background = DeepObsidian,
    onBackground = Color(0xFFF1F5F9),
    surface = DeepSlate,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFB8C7DB),
    outline = Color(0xFF28374E),
    error = RoseAlert,
    onError = DeepObsidian,
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF008B80),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2FBF5),
    onPrimaryContainer = Color(0xFF003731),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = EmeraldAccent,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = InkPrimary,
    surface = LightSurface,
    onSurface = InkPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    error = Color(0xFFDC2626),
)

@Composable
fun TrbFlowTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = TrbFlowTypography,
        shapes = TrbFlowShapes,
        content = content,
    )
}
