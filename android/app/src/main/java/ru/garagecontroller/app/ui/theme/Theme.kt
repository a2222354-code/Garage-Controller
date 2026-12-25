package ru.garagecontroller.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object GsmColors {
    val Canvas = Color(0xFFF4F6F8)
    val Surface = Color(0xFFFFFFFF)
    val Ink = Color(0xFF0F172A)
    val SecondaryInk = Color(0xFF475569)
    val Border = Color(0xFFE2E8F0)
    val PrimaryBlue = Color(0xFF1D4ED8)
    val ActiveGreen = Color(0xFF15803D)
    val WarningAmber = Color(0xFFB45309)
    val DangerRed = Color(0xFFB91C1C)
    val DangerSurface = Color(0xFFFEF2F2)
    val ActiveSurface = Color(0xFFF0FDF4)
    val AmberSurface = Color(0xFFFFFBEB)
}

private val LightColors = lightColorScheme(
    primary = GsmColors.PrimaryBlue,
    onPrimary = Color.White,
    background = GsmColors.Canvas,
    onBackground = GsmColors.Ink,
    surface = GsmColors.Surface,
    onSurface = GsmColors.Ink,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = GsmColors.SecondaryInk,
    error = GsmColors.DangerRed,
    onError = Color.White,
    outline = GsmColors.Border
)

private val GsmTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = GsmColors.Ink),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GsmColors.Ink),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, color = GsmColors.SecondaryInk),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
)

@Composable
fun GarageControllerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = GsmTypography,
        content = content
    )
}
