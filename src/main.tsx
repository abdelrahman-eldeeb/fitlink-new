import React from 'react'
import ReactDOM from 'react-dom/client'
import { LucideProvider } from 'lucide-react'
import App from './App'
// Side-effect import: initialises i18next before the first render, so the very
// first paint is already in the stored language rather than flashing English.
import './i18n'
import './index.css'

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    {/* One stroke for every lucide icon, matching the hand-drawn set in
        Icons.tsx (1.75). Presentation only; an explicit strokeWidth prop on
        an icon still wins. */}
    <LucideProvider strokeWidth={1.75}>
      <App />
    </LucideProvider>
  </React.StrictMode>
)
