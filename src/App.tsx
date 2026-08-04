import { AuthProvider } from './context/AuthContext'
import { NotificationsProvider } from './context/NotificationsContext'
import { ToastProvider } from './components/Toast'
import { AppRouter } from './router'

export default function App() {
  return (
    <AuthProvider>
      {/* Outside the router so a toast fired by an action that then navigates
          away still gets its three seconds on screen. */}
      <ToastProvider>
        {/* Inside ToastProvider because it toasts, outside the router because
            notifications arrive wherever the user happens to be. */}
        <NotificationsProvider>
          <AppRouter />
        </NotificationsProvider>
      </ToastProvider>
    </AuthProvider>
  )
}
