package com.arclune.ui.theme

import androidx.compose.ui.graphics.Color

// ========================================================================
// ARCLUNE DESIGN TOKENS — Frutiger Aero × Arclune System
// Design Sheet: Section 1. Color Palette & Section 9. Dark Mode
// ========================================================================

// ----------------------------------------------------------------------
// FRUTIGER AERO — Sky, nature, freshness + Arclune identity
// ----------------------------------------------------------------------
val AeroSky = Color(0xFF62CFF5)
val AeroDeepSky = Color(0xFF168DCC)
val AeroAqua = Color(0xFF39D6D0)
val AeroWater = Color(0xFF1AA6C8)
val AeroFreshGreen = Color(0xFF67D56B)
val AeroLeafGreen = Color(0xFF35AB53)
val AeroCloud = Color(0xFFE9FAFF)
val AeroFoam = Color(0xFFF7FFFF)
val AeroGlassWhite = Color(0x33FFFFFF)
val AeroGlassWhiteStrong = Color(0x66FFFFFF)
val AeroGlassBorder = Color(0x80FFFFFF)
val AeroArcluneCrimson = Color(0xFFB52A38) // Arclune Crimson
val AeroTextPrimary = Color(0xFF0E5A5A)
val AeroTextSecondary = Color(0xFF4F6B8A)
val AeroTextMuted = Color(0xFF7E9BB8)

// Aero Dark Mode (Section 9. Dark Mode)
val AeroDarkBase = Color(0xFF0A0E16)
val AeroDarkSurface = Color(0xFF111822)
val AeroDarkSurfaceElevated = Color(0xFF181C2A)
val AeroDarkBorder = Color(0x3339D6D0)
val AeroDarkBorderStrong = Color(0x6639D6D0)
val AeroDarkTextPrimary = Color(0xFFE9FAFF)
val AeroDarkTextSecondary = Color(0xFF88AEC8)
val AeroDarkTextMuted = Color(0xFF5A7E9A)
val AeroDarkGlass = Color(0xD9111822)

// ----------------------------------------------------------------------
// CRIMSON — Authoritative Premium Crimson & Graphite System
// Workshop Specification: Classic Crimson (#C2183A) on Graphite
// ----------------------------------------------------------------------
val CrimsonPrimaryBg = Color(0xFF121113)       // Authoritative Graphite base
val CrimsonSecondaryBg = Color(0xFF18171A)     // Authoritative Graphite secondary
val CrimsonElevatedSurface = Color(0xFF201E22) // Authoritative Graphite elevated
val CrimsonCardSurface = Color(0xFF28262B)     // Authoritative Graphite card / dialog
val CrimsonPrimaryText = Color(0xFFF7F2F3)     // High-contrast crisp text (> 12:1)
val CrimsonSecondaryText = Color(0xFFBDB2B4)   // Secondary text (~7.5:1)
val CrimsonMutedText = Color(0xFF8E8285)       // WCAG AA compliant (> 4.5:1 on base)
val CrimsonBorder = Color(0xFF3A2228)          // Subtle crimson hairline
val CrimsonBorderStrong = Color(0xFF2D2B30)    // Graphite structural border

val CrimsonAccent = Color(0xFFC2183A)            // Authoritative Classic Crimson
val CrimsonAccentBright = Color(0xFFD82246)      // Interactive / hover / active state
val CrimsonDeep = Color(0xFF4A0B17)              // Rich deep crimson container
val CrimsonGlow = Color(0xFFC2183A)              // Ambient crimson glow
val CrimsonFrostedGlass = Color(0xE618171A)      // Translucent frosted glass panel
val CrimsonFrostedBorder = Color(0x33C2183A)     // Subtle frosted glass hairline

// Semantic visualizer ramp: DARK WINE → DEEP CRIMSON → CLASSIC CRIMSON → ROSE PEAK.
val CrimsonVisualizerLow = Color(0xFF22060B)   // Visibly dark wine (never pure black)
val CrimsonVisualizerMid = Color(0xFF6B0E1E)   // Deep crimson/wine
val CrimsonVisualizerHigh = Color(0xFFC2183A)  // Classic Crimson accent
val CrimsonVisualizerPeak = Color(0xFFFF758F)  // Light warm rose peak highlight
val CrimsonAtmosphere = Color(0xFF4A0B17)      // Deep crimson atmospheric bloom source

val CrimsonLightPrimaryBg = Color(0xFFF7F4F4)
val CrimsonLightSecondaryBg = Color(0xFFEEE8E9)
val CrimsonLightElevatedSurface = Color(0xFFFFFFFF)
val CrimsonLightPrimaryText = Color(0xFF1A1012)
val CrimsonLightSecondaryText = Color(0xFF5A4A4C)
val CrimsonLightMutedText = Color(0xFF7A6A6C)
val CrimsonLightBorder = Color(0xFFDCCECE)
val CrimsonLightAccent = Color(0xFFC2183A)
val CrimsonLightDeep = Color(0xFF8B1229)

// ----------------------------------------------------------------------
// MIDNIGHT — Deep indigo/charcoal, atmospheric cool tones
// ----------------------------------------------------------------------
val MidnightPrimaryBg = Color(0xFF03040F)
val MidnightSecondaryBg = Color(0xFF0A0C1A)
val MidnightElevatedSurface = Color(0xFF121526)
val MidnightPrimaryText = Color(0xFFE8EAF6)
val MidnightSecondaryText = Color(0xFF9AA3C8)
val MidnightMutedText = Color(0xFF5A648A)
val MidnightBorder = Color(0xFF1E2340)
val MidnightBorderStrong = Color(0xFF2A3050)

val MidnightAccent = Color(0xFF5C6BC0)      // Primary indigo
val MidnightAccentBright = Color(0xFF7986CB) // Brighter for interactive states
val MidnightDeep = Color(0xFF283593)        // Deep indigo for containers
val MidnightGlow = Color(0xFF5C6BC0)        // For glow effects
val MidnightTealAccent = Color(0xFF00ACC1)  // Teal highlight

val MidnightLightPrimaryBg = Color(0xFFEFF2FA)
val MidnightLightSecondaryBg = Color(0xFFE0E4F0)
val MidnightLightElevatedSurface = Color(0xFFFFFFFF)
val MidnightLightPrimaryText = Color(0xFF0D1020)
val MidnightLightSecondaryText = Color(0xFF3A4260)
val MidnightLightMutedText = Color(0xFF6A7290)
val MidnightLightBorder = Color(0xFFC8CCE0)
val MidnightLightAccent = Color(0xFF3F51B5)
val MidnightLightDeep = Color(0xFF283593)

// ----------------------------------------------------------------------
// SKETCH — Paper/hand-drawn aesthetic, warm off-white base
// ----------------------------------------------------------------------
val SketchPrimaryBg = Color(0xFFFDFBF7)
val SketchSecondaryBg = Color(0xFFF5F2EC)
val SketchElevatedSurface = Color(0xFFFFFFFF)
val SketchPrimaryText = Color(0xFF1A1815)
val SketchSecondaryText = Color(0xFF4A4540)
val SketchMutedText = Color(0xFF8A8580)
val SketchBorder = Color(0xFFD4CFC8)
val SketchBorderStrong = Color(0xFFB8B3AC)
val SketchPaperLine = Color(0xFFE8E3DC)    // Subtle paper texture lines

val SketchAccent = Color(0xFF333338)        // Graphite primary (pencil/ink)
val SketchAccentWarm = Color(0xFF8B6B2D)    // Warm brown/gold secondary
val SketchAccentBright = Color(0xFF5B5B63)  // Mid graphite (lighter graphite)
val SketchDeep = Color(0xFF1E1E22)          // Near-black graphite
val SketchInk = Color(0xFF1A1815)           // Near-black ink
val SketchRedInk = Color(0xFF8B2D3E)        // Red ink for accents

val SketchDarkPrimaryBg = Color(0xFF1A1815)
val SketchDarkSecondaryBg = Color(0xFF24211E)
val SketchDarkElevatedSurface = Color(0xFF2E2A26)
val SketchDarkPrimaryText = Color(0xFFFDFBF7)
val SketchDarkSecondaryText = Color(0xFFB8B3AC)
val SketchDarkMutedText = Color(0xFF7A7570)
val SketchDarkBorder = Color(0xFF3A3632)
val SketchDarkAccent = Color(0xFFB9B9C2)    // Light graphite (readable on ink)
val SketchDarkAccentWarm = Color(0xFFA88B4D)

// ----------------------------------------------------------------------
// Shared semantic colors
// ----------------------------------------------------------------------
val ArcluneError = Color(0xFFD94F4F)
val ArcluneSuccess = Color(0xFF34C759)
val ArcluneWarning = Color(0xFFE5A93C)

// Default fallback (Crimson dark)
val ArclunePrimaryBgDark = CrimsonPrimaryBg
val ArcluneSecondaryBgDark = CrimsonSecondaryBg
val ArcluneElevatedSurfaceDark = CrimsonElevatedSurface
val ArclunePrimaryTextDark = CrimsonPrimaryText
val ArcluneSecondaryTextDark = CrimsonSecondaryText
val ArcluneMutedTextDark = CrimsonMutedText
val ArcluneBorderDark = CrimsonBorder
val ArcluneAccent = CrimsonAccent
val ArcluneDeepTwilight = CrimsonDeep

val ArclunePrimaryBgLight = CrimsonLightPrimaryBg
val ArcluneSecondaryBgLight = CrimsonLightSecondaryBg
val ArcluneElevatedSurfaceLight = CrimsonLightElevatedSurface
val ArclunePrimaryTextLight = CrimsonLightPrimaryText
val ArcluneSecondaryTextLight = CrimsonLightSecondaryText
val ArcluneMutedTextLight = CrimsonLightMutedText
val ArcluneBorderLight = CrimsonLightBorder
val ArcluneAccentLight = CrimsonLightAccent
val ArcluneDeepTwilightLight = CrimsonLightDeep