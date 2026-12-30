package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CipherVaultDarkColorScheme = darkColorScheme(
    primary = VaultCyberTeal,
    onPrimary = VaultOnCyberTeal,
    primaryContainer = VaultTealContainer,
    onPrimaryContainer = VaultOnTealContainer,
    secondary = VaultCipherCyan,
    onSecondary = VaultOnCipherCyan,
    secondaryContainer = VaultCyanContainer,
    onSecondaryContainer = VaultOnCyanContainer,
    tertiary = VaultEmerald,
    onTertiary = VaultOnCyberTeal,
    background = VaultObsidianNavy,
    onBackground = VaultTextPrimaryDark,
    surface = VaultMidnightSurface,
    onSurface = VaultTextPrimaryDark,
    surfaceVariant = VaultElevatedSlate,
    onSurfaceVariant = VaultTextSecondaryDark,
    surfaceContainerLowest = VaultObsidianNavy,
    surfaceContainerLow = VaultMidnightSurface,
    surfaceContainer = VaultElevatedSlate,
    surfaceContainerHigh = VaultSurfaceHighest,
    surfaceContainerHighest = VaultSurfaceHighest,
    outline = VaultOutlineDark,
    outlineVariant = VaultOutlineVariantDark,
    error = VaultCrimson,
    onError = VaultPureSurface,
    errorContainer = VaultErrorContainerDark,
    onErrorContainer = VaultOnErrorContainerDark
)

private val CipherVaultLightColorScheme = lightColorScheme(
    primary = VaultDeepTeal,
    onPrimary = VaultPureSurface,
    primaryContainer = VaultTealContainerLight,
    onPrimaryContainer = VaultOnTealContainerLight,
    secondary = VaultSteelNavy,
    onSecondary = VaultPureSurface,
    secondaryContainer = VaultSteelContainerLight,
    onSecondaryContainer = VaultOnSteelContainerLight,
    tertiary = VaultEmerald,
    onTertiary = VaultPureSurface,
    background = VaultFrostBackground,
    onBackground = VaultTextPrimaryLight,
    surface = VaultPureSurface,
    onSurface = VaultTextPrimaryLight,
    surfaceVariant = VaultCoolMist,
    onSurfaceVariant = VaultTextSecondaryLight,
    surfaceContainerLowest = VaultPureSurface,
    surfaceContainerLow = VaultFrostBackground,
    surfaceContainer = VaultCoolMist,
    surfaceContainerHigh = VaultCoolMistHigh,
    surfaceContainerHighest = VaultCoolMistHigh,
    outline = VaultOutlineLight,
    outlineVariant = VaultOutlineVariantLight,
    error = VaultCrimsonLight,
    onError = VaultPureSurface,
    errorContainer = VaultErrorContainerLight,
    onErrorContainer = VaultOnErrorContainerLight
)

val CipherVaultShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CipherVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) CipherVaultDarkColorScheme else CipherVaultLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = CipherVaultTypography,
        shapes = CipherVaultShapes,
        content = content
    )
}
