import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MapPin } from 'lucide-react'
import { PinMap, type Pin } from './PinMap'
import { Button } from '../Button'
import { useToast } from '../Toast'
import { ApiError } from '../../api/client'
import type { LocationRequest } from '../../types'

/**
 * A gym or coach setting its FIXED registered location from the profile: tap
 * the map (or drag the pin) to where it trains, then Save. Never from this
 * device's GPS. Clients see this pin on Explore's map and their distance to it.
 */
export function LocationPicker({
  latitude,
  longitude,
  hint,
  onSave,
}: {
  latitude: number | null | undefined
  longitude: number | null | undefined
  /** Role-specific line under the title (e.g. a gym coach's fallback). */
  hint?: string
  onSave: (req: LocationRequest) => Promise<unknown>
}) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  const saved: Pin | null = latitude != null && longitude != null ? [latitude, longitude] : null
  const [pin, setPin] = useState<Pin | null>(saved)
  const [saving, setSaving] = useState(false)

  const dirty = (pin?.[0] ?? null) !== (saved?.[0] ?? null) || (pin?.[1] ?? null) !== (saved?.[1] ?? null)

  // A fresh profile load (after Save) resets the pin to what is stored.
  useEffect(() => { setPin(saved) }, [latitude, longitude]) // eslint-disable-line react-hooks/exhaustive-deps

  async function save(req: LocationRequest) {
    setSaving(true)
    try {
      await onSave(req)
      showToast(t(req.latitude == null ? 'location.removed' : 'location.saved'))
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('location.saveFailed'), 'error')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="space-y-3">
      <PinHeading hint={hint ?? t('location.hint')} />
      <PinMap value={pin} onChange={setPin} />
      <p className="text-xs text-ink-500">{pin ? t('location.tapToMove') : t('location.tapToSet')}</p>
      <div className="flex gap-2">
        <Button
          className="flex-1"
          disabled={!pin || !dirty || saving}
          loading={saving}
          onClick={() => pin && save({ latitude: pin[0], longitude: pin[1] })}
        >
          {t('location.save')}
        </Button>
        {saved && (
          <Button variant="outline" disabled={saving} onClick={() => save({ latitude: null, longitude: null })}>
            {t('location.remove')}
          </Button>
        )}
      </div>
    </div>
  )
}

/**
 * The same pin on the sign-up forms, sent with the form rather than saved on
 * its own. Optional unless `required` (a coach whose gym is not on FitLink);
 * skipped, it can be dropped from the profile later.
 */
export function SignupPinField({ value, onChange, hint, title, required = false }: {
  value: Pin | null
  onChange: (pin: Pin | null) => void
  hint: string
  title?: string
  required?: boolean
}) {
  const { t } = useTranslation()
  return (
    <div className="space-y-2">
      <PinHeading title={title ?? t('location.signupTitle')} hint={hint} />
      <PinMap value={value} onChange={onChange} />
      <div className="flex items-center justify-between gap-3">
        <p className="text-xs text-ink-500">
          {value ? t('location.tapToMove') : t(required ? 'location.tapToSet' : 'location.tapToSetOptional')}
        </p>
        {value && (
          <button type="button" onClick={() => onChange(null)}
            className="text-xs font-semibold text-brand py-2 -my-2 shrink-0">
            {t('location.remove')}
          </button>
        )}
      </div>
    </div>
  )
}

export function PinHeading({ title, hint }: { title?: string; hint: string }) {
  const { t } = useTranslation()
  return (
    <div>
      <p className="font-semibold text-ink-900 text-sm inline-flex items-center gap-1.5">
        <MapPin className="w-4 h-4 text-brand" /> {title ?? t('location.title')}
      </p>
      <p className="text-xs text-ink-500 mt-0.5">{hint}</p>
    </div>
  )
}
