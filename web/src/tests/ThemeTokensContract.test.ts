import { describe, it, expect, vi, afterEach } from 'vitest';
// @ts-expect-error - node built-in in Vitest test environment
import fs from 'node:fs';
// @ts-expect-error - node built-in in Vitest test environment
import path from 'node:path';
// @ts-expect-error - node built-in in Vitest test environment
import { fileURLToPath } from 'node:url';
import postcss from 'postcss';
import tailwindcss from 'tailwindcss';
import { ARCLUNE_THEME, getCssThemeVariable } from '../theme/theme';
// @ts-expect-error - JS config import in browser tsconfig
import tailwindConfig from '../../tailwind.config.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const tokensCssPath = path.resolve(__dirname, '../theme/tokens.css');
const tokensCssContent = fs.readFileSync(tokensCssPath, 'utf-8');

describe('Web Theme & Semantic Token Contract', () => {
  // Helper to extract CSS variable definitions from tokens.css
  function extractCssVariables(css: string): Map<string, string> {
    const vars = new Map<string, string>();
    const varRegex = /(--[\w-]+)\s*:\s*([^;]+);/g;
    let match: RegExpExecArray | null;
    while ((match = varRegex.exec(css)) !== null) {
      vars.set(match[1].trim(), match[2].trim());
    }
    return vars;
  }

  const cssVars = extractCssVariables(tokensCssContent);

  describe('1. Semantic CSS Custom Properties Parity', () => {
    it('defines all required semantic color, surface, and glow aliases', () => {
      expect(cssVars.get('--color-brand-primary')).toBe('var(--color-crimson)');
      expect(cssVars.get('--color-brand-accent')).toBe('var(--color-crimson-bright)');
      expect(cssVars.get('--color-brand-container')).toBe('var(--color-crimson-deep)');
      expect(cssVars.get('--color-brand-peak')).toBe('var(--color-crimson-peak)');
      expect(cssVars.get('--color-brand-glow')).toBe('var(--color-crimson-glow)');

      expect(cssVars.get('--color-surface-base')).toBe('var(--color-bg)');
      expect(cssVars.get('--color-surface-secondary')).toBe('var(--color-bg-secondary)');
      expect(cssVars.get('--color-surface-elevated')).toBe('var(--color-surface)');
      expect(cssVars.get('--color-surface-card')).toBe('var(--color-card)');
      expect(cssVars.get('--color-surface-glass')).toBe('var(--color-frosted-glass)');
    });

    it('defines semantic border aliases with backwards-compatible structural alias', () => {
      expect(cssVars.get('--color-border-hairline')).toBe('var(--color-border)');
      expect(cssVars.get('--color-border-structural')).toBe('var(--color-border-strong)');
      // Preserve backwards-compatible alias from initial UI.1A
      expect(cssVars.get('--color-border-strong-structural')).toBe('var(--color-border-strong)');
      expect(cssVars.get('--color-border-glass')).toBe('var(--color-frosted-border)');
    });

    it('defines semantic content and text aliases matching Android typography contract', () => {
      expect(cssVars.get('--color-content-primary')).toBe('var(--color-text-primary)');
      expect(cssVars.get('--color-content-secondary')).toBe('var(--color-text-secondary)');
      expect(cssVars.get('--color-content-muted')).toBe('var(--color-text-muted)');
    });

    it('defines all 14 base RGB channel variables consumed by Tailwind opacity utilities', () => {
      const expectedRgbVars = [
        '--color-bg-rgb',
        '--color-bg-secondary-rgb',
        '--color-surface-rgb',
        '--color-card-rgb',
        '--color-card-hover-rgb',
        '--color-crimson-rgb',
        '--color-crimson-bright-rgb',
        '--color-crimson-deep-rgb',
        '--color-crimson-peak-rgb',
        '--color-text-primary-rgb',
        '--color-text-secondary-rgb',
        '--color-text-muted-rgb',
        '--color-border-rgb',
        '--color-border-strong-rgb'
      ];

      expect(expectedRgbVars.length).toBe(14);
      for (const varName of expectedRgbVars) {
        const val = cssVars.get(varName);
        expect(val, `Missing RGB channel variable: ${varName}`).toBeDefined();
        // Each must be formatted as 3 space-separated integer channels
        expect(val).toMatch(/^\d{1,3}\s+\d{1,3}\s+\d{1,3}$/);
      }
    });
  });

  describe('2. TypeScript Semantic Token Contract', () => {
    it('references CSS variable expressions for cross-theme reactivity', () => {
      expect(ARCLUNE_THEME.semantic.brandPrimary).toBe('var(--color-brand-primary)');
      expect(ARCLUNE_THEME.semantic.brandAccent).toBe('var(--color-brand-accent)');
      expect(ARCLUNE_THEME.semantic.brandContainer).toBe('var(--color-brand-container)');
      expect(ARCLUNE_THEME.semantic.brandPeak).toBe('var(--color-brand-peak)');
      expect(ARCLUNE_THEME.semantic.brandGlow).toBe('var(--color-brand-glow)');

      expect(ARCLUNE_THEME.semantic.surfaceBase).toBe('var(--color-surface-base)');
      expect(ARCLUNE_THEME.semantic.surfaceSecondary).toBe('var(--color-surface-secondary)');
      expect(ARCLUNE_THEME.semantic.surfaceElevated).toBe('var(--color-surface-elevated)');
      expect(ARCLUNE_THEME.semantic.surfaceCard).toBe('var(--color-surface-card)');
      expect(ARCLUNE_THEME.semantic.surfaceGlass).toBe('var(--color-surface-glass)');

      expect(ARCLUNE_THEME.semantic.borderHairline).toBe('var(--color-border-hairline)');
      expect(ARCLUNE_THEME.semantic.borderStructural).toBe('var(--color-border-structural)');
      expect(ARCLUNE_THEME.semantic.borderGlass).toBe('var(--color-border-glass)');

      expect(ARCLUNE_THEME.semantic.contentPrimary).toBe('var(--color-content-primary)');
      expect(ARCLUNE_THEME.semantic.contentSecondary).toBe('var(--color-content-secondary)');
      expect(ARCLUNE_THEME.semantic.contentMuted).toBe('var(--color-content-muted)');
    });

    it('preserves raw authoritative Classic Crimson colors for canvas and fallback usage', () => {
      expect(ARCLUNE_THEME.colors.crimson).toBe('#C2183A');
      expect(ARCLUNE_THEME.colors.crimsonBright).toBe('#D82246');
      expect(ARCLUNE_THEME.colors.crimsonDeep).toBe('#4A0B17');
      expect(ARCLUNE_THEME.colors.crimsonPeak).toBe('#FF758F');
      expect(ARCLUNE_THEME.colors.bg).toBe('#121113');
      expect(ARCLUNE_THEME.colors.bgSecondary).toBe('#18171A');
      expect(ARCLUNE_THEME.colors.surface).toBe('#201E22');
      expect(ARCLUNE_THEME.colors.card).toBe('#28262B');
      expect(ARCLUNE_THEME.colors.textPrimary).toBe('#F7F2F3');
      expect(ARCLUNE_THEME.colors.textSecondary).toBe('#BDB2B4');
      expect(ARCLUNE_THEME.colors.textMuted).toBe('#8E8285');
    });
  });

  describe('3. Web CSS Resolution (getCssThemeVariable)', () => {
    afterEach(() => {
      vi.restoreAllMocks();
    });

    it('returns fallback safely when window or document is undefined in Node', () => {
      expect(typeof getCssThemeVariable).toBe('function');
      const resolved = getCssThemeVariable('--non-existent-var', '#FALLBACK');
      expect(resolved).toBe('#FALLBACK');
    });

    it('reads defined CSS custom property when DOM environment is present', () => {
      const mockElement = {};
      const mockDocument = { documentElement: mockElement };
      const mockWindow = {};

      const mockGetComputedStyle = vi.fn().mockImplementation((el: unknown) => {
        if (el === mockElement) {
          return {
            getPropertyValue: (prop: string) => {
              if (prop === '--color-brand-primary') return ' #C2183A ';
              if (prop === '--color-surface-base') return ' #121113 ';
              return '';
            }
          };
        }
        return { getPropertyValue: () => '' };
      });

      vi.stubGlobal('window', mockWindow);
      vi.stubGlobal('document', mockDocument);
      vi.stubGlobal('getComputedStyle', mockGetComputedStyle);

      expect(getCssThemeVariable('--color-brand-primary', '#FALLBACK')).toBe('#C2183A');
      expect(getCssThemeVariable('--color-surface-base', '#FALLBACK')).toBe('#121113');
      expect(getCssThemeVariable('--color-absent', '#FALLBACK')).toBe('#FALLBACK');
    });

    it('returns fallback when property value resolves to empty or whitespace in DOM', () => {
      const mockElement = {};
      const mockDocument = { documentElement: mockElement };
      const mockWindow = {};

      const mockGetComputedStyle = vi.fn().mockReturnValue({
        getPropertyValue: () => '   '
      });

      vi.stubGlobal('window', mockWindow);
      vi.stubGlobal('document', mockDocument);
      vi.stubGlobal('getComputedStyle', mockGetComputedStyle);

      expect(getCssThemeVariable('--color-empty', '#FALLBACK_EMPTY')).toBe('#FALLBACK_EMPTY');
    });
  });

  describe('4. Tailwind CSS Generation & Color Module Level 4 Syntax', () => {
    it('generates valid CSS Color 4 slash alpha syntax for crimson shadows', async () => {
      const inputCss = '@tailwind utilities;';
      const customConfig = {
        ...tailwindConfig,
        content: [{ raw: 'shadow-crimson-glow shadow-crimson-sm' }]
      };

      const result = await postcss([tailwindcss(customConfig)]).process(inputCss, { from: undefined });
      const css = result.css;

      // Must generate modern CSS Color Module Level 4 slash syntax: rgb(... / 0.35)
      expect(css).toContain('0 0 24px -4px rgb(var(--color-crimson-rgb) / 0.35)');
      expect(css).toContain('0 0 12px -2px rgb(var(--color-crimson-rgb) / 0.25)');

      // Must NOT contain invalid mixed comma syntax: rgba(var(...), 0.35)
      expect(css).not.toContain('rgba(var(--color-crimson-rgb),');
    });

    it('generates valid CSS Color 4 opacity utilities for colors, surfaces, and text', async () => {
      const inputCss = '@tailwind utilities;';
      const customConfig = {
        ...tailwindConfig,
        content: [{ raw: 'bg-arclune-crimson/20 bg-arclune-surface/50 text-arclune-text-primary/80 border-arclune-border/40' }]
      };

      const result = await postcss([tailwindcss(customConfig)]).process(inputCss, { from: undefined });
      const css = result.css;

      expect(css).toContain('rgb(var(--color-crimson-rgb) / 0.2)');
      expect(css).toContain('rgb(var(--color-surface-rgb) / 0.5)');
      expect(css).toContain('rgb(var(--color-text-primary-rgb) / 0.8)');
      expect(css).toContain('rgb(var(--color-border-rgb) / 0.4)');
    });
  });
});
