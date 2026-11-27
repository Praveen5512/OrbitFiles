package com.orbitfiles.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class OrbitPalette(
    val surface: Color,
    val surfaceDim: Color,
    val surfaceBright: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color,
    val outline: Color,
    val outlineVariant: Color,
    val surfaceTint: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val inversePrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val background: Color,
    val onBackground: Color,
    val surfaceVariant: Color,
    val slateCanvas: Color,
    val slateTonal: Color,
    val slateOutline: Color,
    val slateNavy: Color,
    val slateMuted: Color,
    val electricCobalt: Color,
    val cobaltWash: Color,
    val cobaltIndicator: Color,
    val emeraldSafe: Color,
    val emeraldBg: Color,
    val emeraldText: Color,
    val amberWarning: Color,
    val amberBg: Color,
    val amberText: Color,
    val pdfBg: Color,
    val pdfFg: Color,
    val videoBg: Color,
    val videoFg: Color
)

val LightOrbitPalette = OrbitPalette(
    surface = Color(0xFFF8F9FF),
    surfaceDim = Color(0xFFCBDBF5),
    surfaceBright = Color(0xFFF8F9FF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF4FF),
    surfaceContainer = Color(0xFFE5EEFF),
    surfaceContainerHigh = Color(0xFFDCE9FF),
    surfaceContainerHighest = Color(0xFFD3E4FE),
    onSurface = Color(0xFF0B1C30),
    onSurfaceVariant = Color(0xFF434655),
    inverseSurface = Color(0xFF213145),
    inverseOnSurface = Color(0xFFEAF1FF),
    outline = Color(0xFF737686),
    outlineVariant = Color(0xFFC3C6D7),
    surfaceTint = Color(0xFF0053DB),
    primary = Color(0xFF004AC6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF2563EB),
    onPrimaryContainer = Color(0xFFEEEFFF),
    inversePrimary = Color(0xFFB4C5FF),
    secondary = Color(0xFF565E74),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDAE2FD),
    onSecondaryContainer = Color(0xFF5C647A),
    tertiary = Color(0xFF006242),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF007D55),
    onTertiaryContainer = Color(0xFFBDFFDB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFF8F9FF),
    onBackground = Color(0xFF0B1C30),
    surfaceVariant = Color(0xFFD3E4FE),
    slateCanvas = Color(0xFFF8FAFC),
    slateTonal = Color(0xFFF1F5F9),
    slateOutline = Color(0xFFE2E8F0),
    slateNavy = Color(0xFF0F172A),
    slateMuted = Color(0xFF64748B),
    electricCobalt = Color(0xFF2563EB),
    cobaltWash = Color(0xFFEFF6FF),
    cobaltIndicator = Color(0xFFDBEAFE),
    emeraldSafe = Color(0xFF10B981),
    emeraldBg = Color(0xFFECFDF5),
    emeraldText = Color(0xFF047857),
    amberWarning = Color(0xFFF59E0B),
    amberBg = Color(0xFFFEF3C7),
    amberText = Color(0xFFB45309),
    pdfBg = Color(0xFFFEE2E2),
    pdfFg = Color(0xFFDC2626),
    videoBg = Color(0xFFEDE9FE),
    videoFg = Color(0xFF6D28D9)
)

val DarkOrbitPalette = OrbitPalette(
    surface = Color(0xFF0B1220),
    surfaceDim = Color(0xFF070C16),
    surfaceBright = Color(0xFF162238),
    surfaceContainerLowest = Color(0xFF111B2E),
    surfaceContainerLow = Color(0xFF162238),
    surfaceContainer = Color(0xFF1B2942),
    surfaceContainerHigh = Color(0xFF213250),
    surfaceContainerHighest = Color(0xFF283C5F),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFFCBD5E1),
    inverseSurface = Color(0xFFF1F5F9),
    inverseOnSurface = Color(0xFF0F172A),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF26344B),
    surfaceTint = Color(0xFF60A5FA),
    primary = Color(0xFF3B82F6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1D4ED8),
    onPrimaryContainer = Color(0xFFDBEAFE),
    inversePrimary = Color(0xFF004AC6),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0B1220),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFCBD5E1),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = Color(0xFF065F46),
    onTertiaryContainer = Color(0xFFA7F3D0),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF450A0A),
    onErrorContainer = Color(0xFFFCA5A5),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    slateCanvas = Color(0xFF0B1220),
    slateTonal = Color(0xFF162238),
    slateOutline = Color(0xFF26344B),
    slateNavy = Color(0xFFE2E8F0),
    slateMuted = Color(0xFF94A3B8),
    electricCobalt = Color(0xFF60A5FA),
    cobaltWash = Color(0xFF172554),
    cobaltIndicator = Color(0xFF1E3A8A),
    emeraldSafe = Color(0xFF34D399),
    emeraldBg = Color(0xFF064E3B),
    emeraldText = Color(0xFF6EE7B7),
    amberWarning = Color(0xFFFBBF24),
    amberBg = Color(0xFF451A03),
    amberText = Color(0xFFFCD34D),
    pdfBg = Color(0xFF450A0A),
    pdfFg = Color(0xFFFCA5A5),
    videoBg = Color(0xFF2E1065),
    videoFg = Color(0xFFC4B5FD)
)

val LocalOrbitPalette = staticCompositionLocalOf { LightOrbitPalette }

object OrbitColors {
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surface
    val SurfaceDim: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceDim
    val SurfaceBright: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceBright
    val SurfaceContainerLowest: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceContainerLowest
    val SurfaceContainerLow: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceContainerLow
    val SurfaceContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceContainer
    val SurfaceContainerHigh: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceContainerHigh
    val SurfaceContainerHighest: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceContainerHighest
    val OnSurface: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onSurface
    val OnSurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onSurfaceVariant
    val InverseSurface: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.inverseSurface
    val InverseOnSurface: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.inverseOnSurface
    val Outline: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.outline
    val OutlineVariant: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.outlineVariant
    val SurfaceTint: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceTint

    val Primary: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.primary
    val OnPrimary: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onPrimary
    val PrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.primaryContainer
    val OnPrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onPrimaryContainer
    val InversePrimary: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.inversePrimary

    val Secondary: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.secondary
    val OnSecondary: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onSecondary
    val SecondaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.secondaryContainer
    val OnSecondaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onSecondaryContainer

    val Tertiary: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.tertiary
    val OnTertiary: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onTertiary
    val TertiaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.tertiaryContainer
    val OnTertiaryContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onTertiaryContainer

    val Error: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.error
    val OnError: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onError
    val ErrorContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.errorContainer
    val OnErrorContainer: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onErrorContainer

    val Background: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.background
    val OnBackground: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.onBackground
    val SurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.surfaceVariant

    val SlateCanvas: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.slateCanvas
    val SlateTonal: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.slateTonal
    val SlateOutline: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.slateOutline
    val SlateNavy: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.slateNavy
    val SlateMuted: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.slateMuted
    val ElectricCobalt: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.electricCobalt
    val CobaltWash: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.cobaltWash
    val CobaltIndicator: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.cobaltIndicator

    val EmeraldSafe: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.emeraldSafe
    val EmeraldBg: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.emeraldBg
    val EmeraldText: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.emeraldText

    val AmberWarning: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.amberWarning
    val AmberBg: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.amberBg
    val AmberText: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.amberText

    val PdfBg: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.pdfBg
    val PdfFg: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.pdfFg
    val VideoBg: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.videoBg
    val VideoFg: Color @Composable @ReadOnlyComposable get() = LocalOrbitPalette.current.videoFg
}
