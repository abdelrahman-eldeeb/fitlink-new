import { XCircle } from 'lucide-react'
import { Button } from './Button'

interface RejectionModalProps {
  role: 'coach' | 'gym'
  reason: string
  onAcknowledge: () => void
}

export function RejectionModal({ role, reason, onAcknowledge }: RejectionModalProps) {
  return (
    <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
      <div className="bg-surface rounded-card w-full max-w-sm p-6 shadow-xl">
        <div className="text-center mb-4">
          <div className="mb-2 flex justify-center"><XCircle className="w-9 h-9 text-red-600" /></div>
          <h2 className="text-lg font-bold text-ink-900">Application Rejected</h2>
          <p className="text-sm text-ink-500 mt-1">
            Your {role === 'coach' ? 'coach application' : 'gym registration'} was not approved.
          </p>
        </div>

        <div className="bg-red-50 border border-red-100 rounded-xl p-4 mb-5">
          <p className="text-sm font-medium text-red-700 mb-1">Reason:</p>
          <p className="text-sm text-red-800">{reason}</p>
        </div>

        <p className="text-xs text-ink-500 text-center mb-4">
          Contact our support team if you believe this is an error or if you've addressed the issue.
        </p>

        <Button fullWidth onClick={onAcknowledge}>
          Understood
        </Button>
      </div>
    </div>
  )
}
