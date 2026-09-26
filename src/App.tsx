import { ThemeProvider } from './context/ThemeContext'
import { LanguageProvider } from './context/LanguageContext'
import { AuthProvider } from './context/AuthContext'
import { NotificationsProvider } from './context/NotificationsContext'
import { LiveEventsProvider } from './context/LiveEventsProvider'
import { ToastProvider } from './components/Toast'
import { AppRouter } from './router'

export default function App() {
  return (
    // Outermost: the theme applies to every screen including the auth flows,
    // and it must not remount when the session changes.
    <ThemeProvider>
    {/* Beside ThemeProvider for the same reason: language and direction apply
        to every screen including the auth flows, and switching either one must
        not remount the session below it. */}
    <LanguageProvider>
    <AuthProvider>
      {/* Outside the router so a toast fired by an action that then navigates
          away still gets its three seconds on screen. */}
      <ToastProvider>
        {/* Inside ToastProvider because it toasts, outside the router because
            notifications arrive wherever the user happens to be. */}
        {/* The live stream (messages, notification nudges) for the session. */}
        <LiveEventsProvider>
        <NotificationsProvider>
          <AppRouter />
        </NotificationsProvider>
        </LiveEventsProvider>
      </ToastProvider>
    </AuthProvider>
    </LanguageProvider>
    </ThemeProvider>
  )
}
