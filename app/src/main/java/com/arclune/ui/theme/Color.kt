package com.arclune.ui.theme

import androidx.compose.ui.graphics.Color

// ========================================================================
// ARCLUNE DESIGN TOKENS — Three Visual Directions
// ========================================================================

// ----------------------------------------------------------------------
// CRIMSON — Deep wine/burgundy warmth, pure black base
// ----------------------------------------------------------------------
val CrimsonPrimaryBg = Color(0xFF000000)
val CrimsonSecondaryBg = Color(0xFF0D0D0D)
val CrimsonElevatedSurface = Color(0xFF1A1A1A)
val CrimsonPrimaryText = Color(0xFFFFFFFF)
val CrimsonSecondaryText = Color(0xFFB8B8B8)
val CrimsonMutedText = Color(0xFF6A6A6A)
val CrimsonBorder = Color(0xFF2A2A2A)
val CrimsonBorderStrong = Color(0xFF3A3A3A)

val CrimsonAccent = Color(0xFF8B2D3E)      // Primary wine red
val CrimsonAccentBright = Color(0xFFA8344A) // Brighter for interactive states
val CrimsonDeep = Color(0xFF4A1A20)         // Deep wine for containers
val CrimsonGlow = Color(0xFF8B2D3E)         // For glow effects

val CrimsonLightPrimaryBg = Color(0xFFF5F0F0)
val CrimsonLightSecondaryBg = Color(0xFFE8E0E0)
val CrimsonLightElevatedSurface = Color(0xFFFFFFFF)
val CrimsonLightPrimaryText = Color(0xFF1A1012)
val CrimsonLightSecondaryText = Color(0xFF5A4A4C)
val CrimsonLightMutedText = Color(0xFF8A7A7C)
val CrimsonLightBorder = Color(0xFFD4C4C6)
val CrimsonLightAccent = Color(0xFF8B2D3E)
val CrimsonLightDeep = Color(0xFF6B1F2C)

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

val SketchAccent = Color(0xFF2D5A3D)        // Forest green primary
val SketchAccentWarm = Color(0xFF8B6B2D)    // Warm brown/gold secondary
val SketchAccentBright = Color(0xFF3D7A4D)  // Brighter green
val SketchDeep = Color(0xFF1A3A2A)          // Deep forest
val SketchInk = Color(0xFF1A1815)           // Near-black ink
val SketchRedInk = Color(0xFF8B2D3E)        // Red ink for accents

val SketchDarkPrimaryBg = Color(0xFF1A1815)
val SketchDarkSecondaryBg = Color(0xFF24211E)
val SketchDarkElevatedSurface = Color(0xFF2E2A26)
val SketchDarkPrimaryText = Color(0xFFFDFBF7)
val SketchDarkSecondaryText = Color(0xFFB8B3AC)
val SketchDarkMutedText = Color(0xFF7A7570)
val SketchDarkBorder = Color(0xFF3A3632)
val SketchDarkAccent = Color(0xFF4D8A5D)
val SketchDarkAccentWarm = Color(0xFFA88B4D)

// ----------------------------------------------------------------------
// Shared semantic colors
// ----------------------------------------------------------------------
val ArcluneError = Color(0xFFD94F4F)
val ArcluneSuccess = Color(0xFF34C759)
val ArcluneWarning = Color(0xFFFF9F0A)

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