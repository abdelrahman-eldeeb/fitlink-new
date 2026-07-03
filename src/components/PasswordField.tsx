import { useState } from 'react'
import { EyeIcon, EyeOffIcon } from './Icons'

interface PasswordFieldProps {
  label: string
  value: string
  onChange: (v: string) => void
  placeholder?: string
  required?: boolean
}

function getStrength(pwd: string) {
  if (!pwd) return { score: 0, label: '', color: '' }
  let score = 0
  if (pwd.length > 8) score++
  if (/[A-Z]/.test(pwd)) score++
  if (/[a-z]/.test(pwd)) score++
  if (/\d/.test(pwd)) score++
  if (/[^A-Za-z\d]/.test(pwd)) score++
  if (score <= 2) return { score, label: 'Weak', color: 'bg-red-400' }
  if (score === 3) return { score, label: 'Fair', color: 'bg-amber-400' }
  if (score === 4) return { score, label: 'Good', color: 'bg-teal-400' }
  return { score, label: 'Strong', color: 'bg-teal-600' }
}

export function PasswordField({ label, value, onChange, placeholder, required }: PasswordFieldProps) {
  const [visible, setVisible] = useState(false)
  const strength = getStrength(value)

  return (
    <label className="block">
      <span className="text-sm font-medium text-ink-700 mb-1.5 block">{label}</span>
      <div className="relative">
        <input
          type={visible ? 'text' : 'password'}
          required={required}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder={placeholder ?? 'Min 9 chars • A-z • 0-9 • !@#…'}
          className="w-full h-12 px-4 pr-12 rounded-xl border border-ink-300 text-sm outline-none focus:border-teal-500 focus:ring-1 focus:ring-teal-500 transition-colors"
        />
        <button
          type="button"
          tabIndex={-1}
          onClick={() => setVisible((v) => !v)}
          className="absolute right-3 top-1/2 -translate-y-1/2 p-1"
          aria-label={visible ? 'Hide password' : 'Show password'}
        >
          {visible ? <EyeOffIcon /> : <EyeIcon />}
        </button>
      </div>
      {value && (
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
            {strength.label}
            {strength.score < 5 && (
              <span className="text-ink-500 font-normal ml-1">
                — needs:{' '}
                {[
                  value.length <= 8 && '9+ chars',
                  !/[A-Z]/.test(value) && 'uppercase',
                  !/[a-z]/.test(value) && 'lowercase',
                  !/\d/.test(value) && 'number',
                  !/[^A-Za-z\d]/.test(value) && 'special char',
                ]
                  .filter(Boolean)
                  .join(', ')}
              </span>
            )}
          </p>
        </div>
      )}
    </label>
  )
}
