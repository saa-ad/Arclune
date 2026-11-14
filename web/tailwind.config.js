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
          bg: '#121113',
          'bg-secondary': '#18171A',
          'surface': '#201E22',
          'card': '#28262B',
          'card-hover': '#323036',
          'border': '#3A2228',
          'border-strong': '#2D2B30',
          'crimson': '#C2183A',
          'crimson-bright': '#D82246',
          'crimson-deep': '#4A0B17',
          'crimson-glow': '#C2183A',
          'crimson-peak': '#FF758F',
          'text-primary': '#F7F2F3',
          'text-secondary': '#BDB2B4',
          'text-muted': '#8E8285',
          'glass': 'rgba(24, 23, 26, 0.85)',
          'glass-border': 'rgba(194, 24, 58, 0.22)',
          'glass-hover': 'rgba(40, 38, 43, 0.95)',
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
        'crimson-glow': '0 0 24px -4px rgba(194, 24, 58, 0.35)',
        'crimson-sm': '0 0 12px -2px rgba(194, 24, 58, 0.25)',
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
