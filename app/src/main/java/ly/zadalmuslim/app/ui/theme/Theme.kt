package ly.zadalmuslim.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ly.zadalmuslim.app.model.AppThemePreset

private val NusukShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun NusukTheme(
    preset: AppThemePreset = AppThemePreset.EMERALD,
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val primary = Color(preset.primaryHex)
    val secondary = Color(preset.secondaryHex)
    val accent = Color(preset.accentHex)
    val darkPrimary = Color(preset.darkPrimaryHex)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = darkPrimary,
            onPrimary = Color(0xFF062119),
            primaryContainer = primary.copy(alpha = 0.35f),
            onPrimaryContainer = Color(0xFFECFDF5),
            secondary = secondary,
            onSecondary = Color(0xFF1F1300),
            secondaryContainer = secondary.copy(alpha = 0.25f),
            onSecondaryContainer = Color(0xFFFEF3C7),
            tertiary = accent,
            background = DarkObsidianBackground,
            onBackground = DarkOnSurface,
            surface = DarkSurface,
            onSurface = DarkOnSurface,
            surfaceVariant = DarkSurfaceVariant,
            onSurfaceVariant = DarkOnSurfaceVariant,
            outline = DarkOutline
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.12f),
            onPrimaryContainer = primary,
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = secondary.copy(alpha = 0.15f),
            onSecondaryContainer = Color(0xFF5A3400),
            tertiary = accent,
            background = LightCreamBackground,
            onBackground = LightOnSurface,
            surface = LightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightOnSurfaceVariant,
            outline = LightOutline
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NusukTypography,
        shapes = NusukShapes,
        content = content
    )
}
