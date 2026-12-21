package purpl.schlong.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.unit.dp

@Immutable
data class LockSemanticColors(
    val lockedTile: Color,
    val lockedAccent: Color,
    val lockedOn: Color,
    val unlockedTile: Color,
    val unlockedAccent: Color,
    val unlockedOn: Color,
    val successContainer: Color,
    val successAccent: Color,
    val warningContainer: Color,
    val warningAccent: Color,
    val isDark: Boolean,
)

private val LightLockColors = LockSemanticColors(
    lockedTile = LockLockedTileLight,
    lockedAccent = LockLockedAccentLight,
    lockedOn = LockLockedOnLight,
    unlockedTile = LockUnlockedTileLight,
    unlockedAccent = LockUnlockedAccentLight,
    unlockedOn = LockUnlockedOnLight,
    successContainer = LockSuccessContainerLight,
    successAccent = LockSuccessAccentLight,
    warningContainer = LockWarningContainerLight,
    warningAccent = LockWarningAccentLight,
    isDark = false,
)

private val DarkLockColors = LockSemanticColors(
    lockedTile = LockLockedTileDark,
    lockedAccent = LockLockedAccentDark,
    lockedOn = LockLockedOnDark,
    unlockedTile = LockUnlockedTileDark,
    unlockedAccent = LockUnlockedAccentDark,
    unlockedOn = LockUnlockedOnDark,
    successContainer = LockSuccessContainerDark,
    successAccent = LockSuccessAccentDark,
    warningContainer = LockWarningContainerDark,
    warningAccent = LockWarningAccentDark,
    isDark = true,
)

val LocalLockColors = staticCompositionLocalOf { LightLockColors }

private val KeystoneLightColorScheme = lightColorScheme(
    primary = HomeBluePrimary,
    onPrimary = HomeBlueOnPrimary,
    primaryContainer = HomeBluePrimaryContainer,
    onPrimaryContainer = HomeBlueOnPrimaryContainer,
    secondary = HomeSlateSecondary,
    secondaryContainer = HomeSlateSecondaryContainer,
    onSecondaryContainer = HomeSlateOnSecondaryContainer,
    tertiary = HomeTealTertiary,
    tertiaryContainer = HomeTealTertiaryContainer,
    onTertiaryContainer = HomeTealOnTertiaryContainer,
    background = HomeLightBackground,
    onBackground = HomeLightOnSurface,
    surface = HomeLightSurface,
    onSurface = HomeLightOnSurface,
    surfaceVariant = HomeLightSurfaceContainer,
    onSurfaceVariant = HomeLightOnSurfaceVariant,
    surfaceContainerLowest = HomeLightSurfaceLowest,
    surfaceContainerLow = HomeLightSurfaceLow,
    surfaceContainer = HomeLightSurfaceContainer,
    surfaceContainerHigh = HomeLightSurfaceHigh,
    surfaceContainerHighest = HomeLightSurfaceHighest,
    outline = HomeLightOutline,
    outlineVariant = HomeLightOutlineVariant,
    error = HomeErrorLight,
    errorContainer = HomeErrorContainerLight,
    onErrorContainer = HomeOnErrorContainerLight,
)

private val KeystoneDarkColorScheme = darkColorScheme(
    primary = HomeBluePrimaryDark,
    onPrimary = HomeBlueOnPrimaryDark,
    primaryContainer = HomeBluePrimaryContainerDark,
    onPrimaryContainer = HomeBlueOnPrimaryContainerDark,
    secondary = HomeSlateSecondaryDark,
    secondaryContainer = HomeSlateSecondaryContainerDark,
    onSecondaryContainer = HomeSlateOnSecondaryContainerDark,
    tertiary = HomeTealTertiaryDark,
    tertiaryContainer = HomeTealTertiaryContainerDark,
    onTertiaryContainer = HomeTealOnTertiaryContainerDark,
    background = HomeDarkBackground,
    onBackground = HomeDarkOnSurface,
    surface = HomeDarkSurface,
    onSurface = HomeDarkOnSurface,
    surfaceVariant = HomeDarkSurfaceContainer,
    onSurfaceVariant = HomeDarkOnSurfaceVariant,
    surfaceContainerLowest = HomeDarkSurfaceLowest,
    surfaceContainerLow = HomeDarkSurfaceLow,
    surfaceContainer = HomeDarkSurfaceContainer,
    surfaceContainerHigh = HomeDarkSurfaceHigh,
    surfaceContainerHighest = HomeDarkSurfaceHighest,
    outline = HomeDarkOutline,
    outlineVariant = HomeDarkOutlineVariant,
    error = HomeErrorDark,
    errorContainer = HomeErrorContainerDark,
    onErrorContainer = HomeOnErrorContainerDark,
)

// M3 Expressive rounded shape tokens matching Google Home
val KeystoneShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun KeystoneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        useDynamic -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> KeystoneDarkColorScheme
        else -> KeystoneLightColorScheme
    }
    val baseLockColors = if (darkTheme) DarkLockColors else LightLockColors
    val lockColors = if (useDynamic) {
        baseLockColors.copy(
            lockedTile = colorScheme.primaryContainer,
            lockedAccent = colorScheme.primary,
            lockedOn = colorScheme.onPrimaryContainer,
        )
    } else {
        baseLockColors
    }

    CompositionLocalProvider(LocalLockColors provides lockColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = KeystoneTypography,
            shapes = KeystoneShapes,
            content = content,
        )
    }
}

object KeystoneThemeTokens {
    val lockColors: LockSemanticColors
        @Composable
        get() = LocalLockColors.current
}
