package de.leseratte.game.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LibraryColorScheme = darkColorScheme(
    primary = SelectionAmber,
    onPrimary = InkDarkBrown,
    primaryContainer = LibraryOakHighlight,
    onPrimaryContainer = ParchmentCream,
    secondary = CheeseGold,
    onSecondary = InkDarkBrown,
    secondaryContainer = LeatherRich,
    onSecondaryContainer = ParchmentCream,
    tertiary = BerryRuby,
    onTertiary = ParchmentCream,
    background = LibraryOakDark,
    onBackground = ParchmentCream,
    surface = LibraryOakMedium,
    onSurface = ParchmentLight,
    surfaceVariant = LeatherDark,
    onSurfaceVariant = ParchmentEdge,
    error = DangerRedBright,
    onError = ParchmentCream,
    outline = LibraryWoodTrim
)

private val LibraryShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun LeseRatteTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LibraryColorScheme,
        typography = LibraryTypography,
        shapes = LibraryShapes,
        content = content
    )
}
