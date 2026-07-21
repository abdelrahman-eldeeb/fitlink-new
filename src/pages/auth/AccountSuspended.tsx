import { Ban, Mail } from 'lucide-react'

const SUPPORT_EMAIL = 'abdelrahmaneldeeb19@gmail.com'

export function AccountSuspended() {
  return (
    <div className="app-shell flex flex-col items-center justify-center text-center px-8">
      <div className="w-20 h-20 rounded-full bg-red-50 flex items-center justify-center mb-6">
        <Ban className="w-10 h-10 text-red-600" />
      </div>
      <h1 className="text-2xl font-extrabold text-ink-900 mb-3">
        Your account has been disabled
      </h1>
      <p className="text-sm text-ink-500 leading-relaxed mb-6 max-w-sm">
        An administrator has disabled this account, so it can't be used to access FitLink
        right now. If you believe this is a mistake, please get in touch and we'll look into it.
      </p>
      <a
        href={`mailto:${SUPPORT_EMAIL}`}
        className="w-full max-w-sm h-12 rounded-pill bg-teal-600 text-white text-sm font-semibold
                   flex items-center justify-center gap-2"
      >
        <Mail className="w-4 h-4" /> {SUPPORT_EMAIL}
      </a>
    </div>
  )
}
