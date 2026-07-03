/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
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
        // Near-black text palette used throughout
        ink: {
          900: '#0F172A',
          700: '#334155',
          500: '#64748B',
          300: '#CBD5E1',
          100: '#F1F5F9',
        },
      },
      fontFamily: {
        sans: ['Inter', 'system-ui', 'sans-serif'],
      },
      borderRadius: {
        card: '16px',
        pill: '999px',
      },
      boxShadow: {
        card: '0 2px 12px rgba(0,0,0,0.07)',
        'card-md': '0 4px 20px rgba(0,0,0,0.10)',
      },
    },
  },
  plugins: [],
}