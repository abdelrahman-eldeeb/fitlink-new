import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { setStatusBarTheme } from '../lib/statusBar'

export type Theme = 'light' | 'dark'
export type Contrast = 'high' | 'soft'

// Two independent keys. Theme and contrast are orthogonal axes, so writing one
// must never touch the other — that's why neither setter reads or rewrites the
// other's key, and why they live in separate effects below.
const THEME_KEY = 'fitlink-theme'
const CONTRAST_KEY = 'fitlink-contrast'

interface ThemeContextValue {
  theme: Theme
  contrast: Contrast
  toggleTheme: () => void
  setTheme: (theme: Theme) => void
  setContrast: (contrast: Contrast) => void
}

const ThemeContext = createContext<ThemeContextValue | null>(null)

function readStoredTheme(): Theme | null {
  const stored = localStorage.getItem(THEME_KEY)
  return stored === 'light' || stored === 'dark' ? stored : null
}

function initialTheme(): Theme {
  // Dark is the default for everyone (owner, 2026-10-06). The OS preference is
  // deliberately not consulted — a user on a light-mode phone still opens
  // FitLink dark and turns light mode on themselves from the profile screen.
  // Anyone who already picked a theme keeps it.
  return readStoredTheme() ?? 'dark'
}

function initialContrast(): Contrast {
  // Default is the brand pairing: white label on turquoise. 'high' is the
  // opt-in WCAG-passing dark-on-teal variant defined in index.css.
  return localStorage.getItem(CONTRAST_KEY) === 'high' ? 'high' : 'soft'
}

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [theme, setThemeState] = useState<Theme>(initialTheme)
  const [contrast, setContrastState] = useState<Contrast>(initialContrast)

  useEffect(() => {
    document.documentElement.classList.toggle('dark', theme === 'dark')
    // The iOS status bar follows this theme, not the phone's — see statusBar.ts.
    setStatusBarTheme(theme === 'dark')
  }, [theme])

  useEffect(() => {
    document.documentElement.setAttribute('data-contrast', contrast)
  }, [contrast])

  // Persisting happens in the setters, not in the effects above, so the default
  // is never written to storage as though the user had chosen it.
  const setTheme = (next: Theme) => {
    localStorage.setItem(THEME_KEY, next)
    setThemeState(next)
  }

  const setContrast = (next: Contrast) => {
    localStorage.setItem(CONTRAST_KEY, next)
    setContrastState(next)
  }

  const toggleTheme = () => setTheme(theme === 'dark' ? 'light' : 'dark')

  return (
    <ThemeContext.Provider value={{ theme, contrast, toggleTheme, setTheme, setContrast }}>
      {children}
    </ThemeContext.Provider>
  )
}

export function useTheme() {
  const context = useContext(ThemeContext)
  if (!context) throw new Error('useTheme must be used inside a ThemeProvider')
  return context
}
