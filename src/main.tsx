import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App'
// Side-effect import: initialises i18next before the first render, so the very
// first paint is already in the stored language rather than flashing English.
import './i18n'
import './index.css'

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
)
