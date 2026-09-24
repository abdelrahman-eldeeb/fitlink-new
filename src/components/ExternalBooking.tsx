import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { UserRoundPlus } from 'lucide-react'
import { Dialog } from './Dialog'
import { TextField } from './Fields'
import { ApiError } from '../api/client'
import type { ExternalClientRequest } from '../types'

/** The rule every FitLink sign-up holds a phone to (RegistrationValidator). */
const EGYPTIAN_MOBILE = /^01[0125][0-9]{8}$/

/**
 * Marks a booking or class place the coach or gym added for someone who booked
 * with them directly (phase_bq). A word, not only a colour, so it reads the
 * same to everyone.
 */
export function ExternalBadge() {
  const { t } = useTranslation()
  return (
    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-pill text-[11px] font-semibold
                     bg-ink-100 text-ink-700 border border-ink-200">
      <UserRoundPlus className="w-3 h-3" aria-hidden />
      {t('external.badge')}
    </span>
  )
}

interface ExternalClientDialogProps {
  /** "Add external booking" or "Edit external booking". */
  title: string
  submitLabel: string
  initial?: ExternalClientRequest
  onSubmit: (req: ExternalClientRequest) => Promise<void>
  onClose: () => void
}

/**
 * Name and phone — all an external booking asks for. No email, no account, no
 * payment: the person booked with the coach or gym directly, and FitLink only
 * holds their place.
 */
export function ExternalClientDialog({ title, submitLabel, initial, onSubmit, onClose }: ExternalClientDialogProps) {
  const { t } = useTranslation()
  const [name, setName] = useState(initial?.clientName ?? '')
  const [phone, setPhone] = useState(initial?.clientPhone ?? '')
  const [saving, setSaving] = useState(false)
  const [tried, setTried] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const nameError = tried && !name.trim() ? t('external.nameRequired') : undefined
  const phoneError = tried && !EGYPTIAN_MOBILE.test(phone.trim()) ? t('external.phoneInvalid') : undefined

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setTried(true)
    if (!name.trim() || !EGYPTIAN_MOBILE.test(phone.trim())) return
    setSaving(true)
    setError(null)
    try {
      await onSubmit({ clientName: name.trim(), clientPhone: phone.trim() })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('external.saveFailed'))
      setSaving(false)
    }
  }

  return (
    /* Centred and above the tab bar (z-[60]): a bottom sheet at z-50 sat under
       the fixed nav, which covered its buttons. Phone-shell wide at most. */
    <Dialog label={title} onClose={saving ? undefined : onClose}
      className="fixed inset-0 bg-black/50 flex items-center justify-center z-[60] px-4">
      <form onSubmit={submit} noValidate className="bg-surface rounded-card w-full max-w-sm p-6 shadow-xl space-y-3">
        <div>
          <p className="font-bold text-ink-900">{title}</p>
          <p className="text-xs text-ink-500 mt-1">{t('external.explainer')}</p>
        </div>
        <TextField label={t('external.clientName')} required value={name} maxLength={100}
          autoComplete="off" data-autofocus error={nameError}
          onChange={e => setName(e.target.value)} />
        <TextField label={t('external.clientPhone')} required value={phone} type="tel" inputMode="tel"
          dir="ltr" autoComplete="off" placeholder="01012345678" error={phoneError}
          onChange={e => setPhone(e.target.value)} />
        {error && (
          <p role="alert" className="text-sm text-red-700 bg-red-50 border border-red-100 rounded-xl px-3 py-2">
            {error}
          </p>
        )}
        <div className="flex gap-3 pt-1">
          <button type="button" disabled={saving} onClick={onClose}
            className="flex-1 h-11 rounded-pill border border-ink-200 text-ink-700 text-sm font-semibold">
            {t('common.cancel')}
          </button>
          <button type="submit" disabled={saving}
            className="flex-1 h-11 rounded-pill bg-brand-fill text-on-fill text-sm font-semibold disabled:opacity-60">
            {saving ? t('common.saving') : submitLabel}
          </button>
        </div>
      </form>
    </Dialog>
  )
}
