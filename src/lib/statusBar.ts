import { useEffect } from 'react'
import { StatusBar, Style } from '@capacitor/status-bar'
import { isNativeApp } from './platform'

/**
 * The colour of the iOS status bar's text (clock, battery), inside the app.
 *
 * The page draws under the status bar (viewport-fit=cover), and iOS picks the
 * bar's text colour from the phone's appearance — which FitLink's theme
 * deliberately ignores (ThemeContext). Left alone, a dark-mode phone puts white
 * text on FitLink's white header, and every phone puts dark text on the
 * Welcome screen's dark photography. So the app sets it: from the theme by
 * default, and light while a screen with a dark top edge is mounted.
 *
 * Module state rather than a context because the two writers run in the wrong
 * order for a context: React runs a child's effects before its parent's, so on
 * first mount ThemeProvider's effect would overwrite the screen's.
 *
 * A no-op in a browser, where the bar belongs to the browser.
 */
let themeIsDark = false
let darkScreens = 0

function apply() {
  if (!isNativeApp()) return
  const lightText = darkScreens > 0 || themeIsDark
  // Style.Dark means "light text, for a dark background".
  StatusBar.setStyle({ style: lightText ? Style.Dark : Style.Light }).catch(() => {})
}

/** Called by ThemeContext whenever the theme changes. */
export function setStatusBarTheme(dark: boolean) {
  themeIsDark = dark
  apply()
}

/** For a screen whose top edge is dark in every theme (Welcome's hero). */
export function useLightStatusBarText() {
  useEffect(() => {
    darkScreens++
    apply()
    return () => {
      darkScreens--
      apply()
    }
  }, [])
}
