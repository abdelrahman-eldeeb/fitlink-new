import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { EyeIcon, EyeOffIcon } from './Icons'

interface PasswordFieldProps {
  label: string
  value: string
  onChange: (v: string) => void
  placeholder?: string
  required?: boolean
  /** Strength meter + policy hints. On by default because most uses are
   *  choosing a new password; pass false where an existing one is being
   *  typed (login), since rating a password you can't change is just noise. */
  showStrength?: boolean
}

/* Returns a translation key rather than a label, so the rating follows the
   active language. The scoring itself is untouched. */
function getStrength(pwd: string) {
  if (!pwd) return { score: 0, labelKey: '', color: '' }
  let score = 0
  if (pwd.length > 8) score++
  if (/[A-Z]/.test(pwd)) score++
  if (/[a-z]/.test(pwd)) score++
  if (/\d/.test(pwd)) score++
  if (/[^A-Za-z\d]/.test(pwd)) score++
  if (score <= 2) return { score, labelKey: 'password.strength.weak', color: 'bg-red-400' }
  if (score === 3) return { score, labelKey: 'password.strength.fair', color: 'bg-amber-400' }
  if (score === 4) return { score, labelKey: 'password.strength.good', color: 'bg-teal-400' }
  return { score, labelKey: 'password.strength.strong', color: 'bg-teal-600' }
}

export function PasswordField({
  label, value, onChange, placeholder, required, showStrength = true,
}: PasswordFieldProps) {
  const { t } = useTranslation()
  const [visible, setVisible] = useState(false)
  const strength = getStrength(value)

  /* Built as a list of translated fragments joined by the locale's own list
     separator, rather than concatenating an English sentence — Arabic uses ‘،’
     where English uses ‘,’, and the "needs:" lead-in has to sit on the other
     side of the list. */
  const missing = [
    value.length <= 8 && t('password.requirement.length'),
    !/[A-Z]/.test(value) && t('password.requirement.uppercase'),
    !/[a-z]/.test(value) && t('password.requirement.lowercase'),
    !/\d/.test(value) && t('password.requirement.number'),
    !/[^A-Za-z\d]/.test(value) && t('password.requirement.special'),
  ].filter(Boolean) as string[]

  return (
    <label className="block">
      <span className="text-sm font-medium text-ink-700 mb-1.5 block">
        {label}
        {/* Same required marker as Fields.tsx — this field is hand-rolled
            rather than built on FieldWrap, so it needs its own copy. */}
        {required && <span className="text-red-500 ms-0.5" aria-hidden>*</span>}
        {required && <span className="sr-only"> {t('common.required')}</span>}
      </span>
      <div className="relative">
        <input
          type={visible ? 'text' : 'password'}
          required={required}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder={placeholder ?? t('password.placeholder')}
          /* text-base (16px) — anything smaller makes iOS Safari zoom the page
             in on focus, and it never zooms back out. */
          className="w-full h-12 px-4 pe-12 rounded-xl border border-ink-300 bg-surface text-base text-ink-900 placeholder:text-ink-500 outline-none focus:border-border-brand focus:ring-1 focus:ring-border-brand transition-colors"
        />
        <button
          type="button"
          tabIndex={-1}
          onClick={() => setVisible((v) => !v)}
          /* 44px tap area rather than the icon's ~24px, sized to sit inside the
             input's pe-12 gutter so the visual position is unchanged. */
          className="absolute end-0.5 top-1/2 -translate-y-1/2 w-11 h-11 flex items-center justify-center"
          aria-label={visible ? t('password.hide') : t('password.show')}
        >
          {visible ? <EyeOffIcon /> : <EyeIcon />}
        </button>
      </div>
      {showStrength && value && (
        <div className="mt-2">
          <div className="flex gap-1 h-1">
            {[1, 2, 3, 4].map((i) => (
              <div
                key={i}
                className={`flex-1 rounded-full transition-colors ${
                  strength.score >= i ? strength.color : 'bg-ink-100'
                }`}
              />
            ))}
          </div>
          <p className={`text-xs mt-1 font-medium ${
            strength.score <= 2 ? 'text-red-500'
            : strength.score === 3 ? 'text-amber-500'
            : 'text-teal-600'
          }`}>
            {strength.labelKey && t(strength.labelKey)}
            {strength.score < 5 && (
              <span className="text-ink-500 font-normal ms-1">
                {t('password.needs', { list: missing.join(t('common.listSeparator')) })}
              </span>
            )}
          </p>
        </div>
      )}
    </label>
  )
}
