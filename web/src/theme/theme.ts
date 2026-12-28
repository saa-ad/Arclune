/**
 * Arclune Web — TypeScript Theme Constants
 * Matches the authoritative tokens from the Android design system.
 */
export const ARCLUNE_THEME = {
  colors: {
    bg: '#121113',
    bgSecondary: '#18171A',
    surface: '#201E22',
    card: '#28262B',
    cardHover: '#323036',
    crimson: '#C2183A',
    crimsonBright: '#D82246',
    crimsonDeep: '#4A0B17',
    crimsonPeak: '#FF758F',
    textPrimary: '#F7F2F3',
    textSecondary: '#BDB2B4',
    textMuted: '#8E8285',
    border: '#3A2228',
    borderStrong: '#2D2B30',
    frostedGlass: 'rgba(24, 23, 26, 0.85)',
    frostedBorder: 'rgba(194, 24, 58, 0.22)',
    visualizer: {
      low: '#22060B',
      mid: '#6B0E1E',
      high: '#C2183A',
      peak: '#FF758F'
    }
  },
  // Semantic cross-theme tokens resolving authoritative CSS custom properties
  semantic: {
    brandPrimary: 'var(--color-brand-primary)',
    brandAccent: 'var(--color-brand-accent)',
    brandContainer: 'var(--color-brand-container)',
    brandPeak: 'var(--color-brand-peak)',
    brandGlow: 'var(--color-brand-glow)',
    surfaceBase: 'var(--color-surface-base)',
    surfaceSecondary: 'var(--color-surface-secondary)',
    surfaceElevated: 'var(--color-surface-elevated)',
    surfaceCard: 'var(--color-surface-card)',
    surfaceGlass: 'var(--color-surface-glass)',
    borderHairline: 'var(--color-border-hairline)',
    borderStructural: 'var(--color-border-structural)',
    borderGlass: 'var(--color-border-glass)',
    contentPrimary: 'var(--color-content-primary)',
    contentSecondary: 'var(--color-content-secondary)',
    contentMuted: 'var(--color-content-muted)'
  },
  motion: {
    fast: 120,
    medium: 200,
    slow: 350,
    ease: 'cubic-bezier(0.16, 1, 0.3, 1)'
  },
  layout: {
    sidebarWidth: 240,
    sidebarCollapsedWidth: 72,
    rightPanelWidth: 320,
    playerBarHeight: 84
  }
} as const;

/**
 * Safely resolves a CSS custom property from the DOM, falling back to a default value.
 */
export function getCssThemeVariable(varName: string, fallback: string): string {
  if (typeof window !== 'undefined' && typeof document !== 'undefined') {
    const val = getComputedStyle(document.documentElement).getPropertyValue(varName).trim();
    if (val) return val;
  }
  return fallback;
}
