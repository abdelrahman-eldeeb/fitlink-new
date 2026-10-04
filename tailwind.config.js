/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  darkMode: 'class', // not 'media' — the toggle is manual, OS pref is only the initial value
  theme: {
    extend: {
      colors: {
        // FitLink brand — matches the teal-cyan in the FL logo and mockup UI
        teal: {
          50:  '#E0FAFA',
          100: '#B3F2F4',
          200: '#80E9ED',
          300: '#4DDFEA',
          400: '#26D5E4',
          500: '#00C4CC',  // primary brand colour (logo background)
          600: '#00ACB3',  // button fill / active states
          700: '#009099',
          800: '#007378',
          900: '#005558',
        },
        // Near-black text palette used throughout. Var-backed so the whole
        // scale inverts in dark mode without touching the ~1,270 call sites.
        // Only these five shades exist — ink-50/200/400/600 appear in the
        // codebase but have never generated CSS, so they stay undefined here
        // rather than silently introducing new colours in light mode.
        ink: {
          900: 'var(--ink-900)',
          700: 'var(--ink-700)',
          500: 'var(--ink-500)',
          300: 'var(--ink-300)',
          100: 'var(--ink-100)',
        },
        // Semantic tokens — resolve per theme/contrast via CSS vars in index.css.
        // The class name stays constant across light/dark; only the var changes.
        surface: 'var(--color-surface)',
        'surface-tint-1': 'var(--color-surface-tint-1)',
        'surface-tint-2': 'var(--color-surface-tint-2)',
        brand: 'var(--color-brand)',
        'brand-strong': 'var(--color-brand-strong)',
        'border-brand': 'var(--color-border-brand)',
        'border-brand-subtle': 'var(--color-border-brand-subtle)',
        'brand-fill': 'var(--color-brand-fill)',
        'danger-fill': 'var(--color-danger-fill)',
        // Partial overrides — Tailwind deep-merges these into its own red/amber
        // scales, so the shades not listed here keep their default values.
        red: {
          50: 'var(--red-50)',
          100: 'var(--red-100)',
          200: 'var(--red-200)',
          500: 'var(--red-500)',
          600: 'var(--red-600)',
          700: 'var(--red-700)',
          800: 'var(--red-800)',
        },
        amber: {
          50: 'var(--amber-50)',
          100: 'var(--amber-100)',
          200: 'var(--amber-200)',
          500: 'var(--amber-500)',
          600: 'var(--amber-600)',
          700: 'var(--amber-700)',
          800: 'var(--amber-800)',
        },
        // keyed 'on-fill' so the utility reads text-on-fill (not text-text-on-fill)
        'on-fill': 'var(--color-text-on-fill)',
        // Hairline colour (same var as borderColor.DEFAULT) for explicit use:
        // border-line, bg-line (a 1px rule drawn as a box).
        line: 'var(--color-border)',
        'hero-panel': 'var(--color-hero-panel)',
        success: 'var(--color-success)',
        'success-tint': 'var(--color-success-tint)',
        'success-fill': 'var(--color-success-fill)',
        rating: 'var(--color-rating)',
        'on-light': 'var(--color-on-light)',
      },
      fontFamily: {
        sans: ['IBM Plex Sans', 'system-ui', 'sans-serif'],
      },
      // Type scale (design-system/fitlink/MASTER.md). Arabic adjustments for
      // the same classes live in index.css under html[lang='ar'].
      fontSize: {
        display: ['34px', { lineHeight: '1.05', letterSpacing: '-0.01em', fontWeight: '700' }],
        h1: ['28px', { lineHeight: '1.15', letterSpacing: '-0.005em', fontWeight: '700' }],
        h2: ['20px', { lineHeight: '1.25', fontWeight: '700' }],
        h3: ['16px', { lineHeight: '1.3', fontWeight: '600' }],
        body: ['15px', { lineHeight: '1.5' }],
        caption: ['12px', { lineHeight: '1.4', fontWeight: '500' }],
        overline: ['11px', { lineHeight: '1.3', letterSpacing: '0.08em', fontWeight: '700' }],
        'num-xl': ['48px', { lineHeight: '1', letterSpacing: '-0.02em', fontWeight: '700' }],
        'num-l': ['26px', { lineHeight: '1.1', letterSpacing: '-0.01em', fontWeight: '700' }],
        'num-m': ['18px', { lineHeight: '1.2', fontWeight: '600' }],
      },
      // Theme-aware default for any `border` without a colour (see index.css).
      borderColor: {
        DEFAULT: 'var(--color-border)',
      },
      // Radius scale: input 12 (fields, chips, small boxes), card 16, panel 20
      // (feature panels on Home), sheet 24 (bottom sheets, hero), pill.
      borderRadius: {
        input: '12px',
        card: '16px',
        panel: '20px',
        sheet: '24px',
        pill: '999px',
      },
      boxShadow: {
        card: 'var(--shadow-card)',
        'card-md': 'var(--shadow-card-md)',
      },
    },
  },
  plugins: [],
}