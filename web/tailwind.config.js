/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        arclune: {
          bg: 'rgb(var(--color-bg-rgb) / <alpha-value>)',
          'bg-secondary': 'rgb(var(--color-bg-secondary-rgb) / <alpha-value>)',
          surface: 'rgb(var(--color-surface-rgb) / <alpha-value>)',
          card: 'rgb(var(--color-card-rgb) / <alpha-value>)',
          'card-hover': 'rgb(var(--color-card-hover-rgb) / <alpha-value>)',
          border: 'rgb(var(--color-border-rgb) / <alpha-value>)',
          'border-strong': 'rgb(var(--color-border-strong-rgb) / <alpha-value>)',
          crimson: 'rgb(var(--color-crimson-rgb) / <alpha-value>)',
          'crimson-bright': 'rgb(var(--color-crimson-bright-rgb) / <alpha-value>)',
          'crimson-deep': 'rgb(var(--color-crimson-deep-rgb) / <alpha-value>)',
          'crimson-glow': 'rgb(var(--color-crimson-rgb) / <alpha-value>)',
          'crimson-peak': 'rgb(var(--color-crimson-peak-rgb) / <alpha-value>)',
          'text-primary': 'rgb(var(--color-text-primary-rgb) / <alpha-value>)',
          'text-secondary': 'rgb(var(--color-text-secondary-rgb) / <alpha-value>)',
          'text-muted': 'rgb(var(--color-text-muted-rgb) / <alpha-value>)',
          glass: 'var(--color-frosted-glass)',
          'glass-border': 'var(--color-frosted-border)',
          'glass-hover': 'var(--color-glass-hover)',
        }
      },
      fontFamily: {
        sans: [
          'SF Pro Display',
          '-apple-system',
          'BlinkMacSystemFont',
          'Inter',
          'Segoe UI',
          'Roboto',
          'Helvetica Neue',
          'Arial',
          'sans-serif'
        ],
        mono: ['SF Mono', 'Fira Code', 'monospace']
      },
      boxShadow: {
        'crimson-glow': '0 0 24px -4px rgb(var(--color-crimson-rgb) / 0.35)',
        'crimson-sm': '0 0 12px -2px rgb(var(--color-crimson-rgb) / 0.25)',
        'glass': '0 8px 32px 0 rgba(0, 0, 0, 0.37)',
        'card': '0 4px 20px rgba(0, 0, 0, 0.45)',
      },
      animation: {
        'shimmer': 'shimmer 1.8s infinite linear',
        'fade-in': 'fadeIn 0.2s cubic-bezier(0.16, 1, 0.3, 1)',
        'slide-up': 'slideUp 0.25s cubic-bezier(0.16, 1, 0.3, 1)',
        'slide-in-right': 'slideInRight 0.25s cubic-bezier(0.16, 1, 0.3, 1)',
        'pulse-subtle': 'pulseSubtle 2.5s infinite ease-in-out',
      },
      keyframes: {
        shimmer: {
          '0%': { transform: 'translateX(-100%)' },
          '100%': { transform: 'translateX(100%)' },
        },
        fadeIn: {
          '0%': { opacity: '0' },
          '100%': { opacity: '1' },
        },
        slideUp: {
          '0%': { transform: 'translateY(8px)', opacity: '0' },
          '100%': { transform: 'translateY(0)', opacity: '1' },
        },
        slideInRight: {
          '0%': { transform: 'translateX(24px)', opacity: '0' },
          '100%': { transform: 'translateX(0)', opacity: '1' },
        },
        pulseSubtle: {
          '0%, 100%': { opacity: '0.8' },
          '50%': { opacity: '1' },
        }
      }
    },
  },
  plugins: [],
}
