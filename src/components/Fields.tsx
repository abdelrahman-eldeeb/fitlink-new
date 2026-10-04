import { useId } from 'react'
import type { InputHTMLAttributes, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react'

interface FieldWrapProps {
  label: string
  required?: boolean
  /** Message shown directly under this field. Errors the user can fix here
   *  belong here, next to the cause — not in a banner at the top of a form
   *  they may have already scrolled past. */
  error?: string
  /** Non-error helper text. Hidden while an error is showing. */
  hint?: string
  describedBy?: string
  children: React.ReactNode
}

function FieldWrap({ label, required, error, hint, describedBy, children }: FieldWrapProps) {
  return (
    <label className="block">
      <span className="text-sm font-medium text-ink-700 mb-1.5 block">
        {label}
        {required && (
          /* Marks the field before submit rather than after, so nobody
             discovers what was required by being rejected. */
          <span className="text-red-600 ms-0.5" aria-hidden>*</span>
        )}
        {required && <span className="sr-only"> (required)</span>}
      </span>
      {children}
      {error ? (
        <span id={describedBy} role="alert" className="text-xs text-red-600 mt-1.5 block">
          {error}
        </span>
      ) : hint ? (
        <span id={describedBy} className="text-xs text-ink-500 mt-1.5 block">{hint}</span>
      ) : null}
    </label>
  )
}

/* h-12 (48px) clears both platform minimums for a tap target — iOS 44pt and
   Android 48dp. text-base is 16px, below which iOS Safari zooms the page in on
   focus and does not zoom back out. */
// bg-surface is explicit rather than inherited: with no background set, the
// browser paints its own control colour, which under color-scheme: dark is a
// mid-grey that doesn't match the shell. In light mode it resolves to #FFFFFF,
// exactly what the UA was already painting.
const BASE_FIELD =
  'w-full h-12 px-4 rounded-input border bg-surface text-base text-ink-900 placeholder:text-ink-500 outline-none'

function fieldClass(hasError?: boolean) {
  return `${BASE_FIELD} ${
    hasError
      ? 'border-red-400 focus:border-red-500 focus:ring-1 focus:ring-red-500'
      : 'border-ink-300 focus:border-border-brand focus:ring-1 focus:ring-border-brand'
  }`
}

type FieldExtras = { label: string; error?: string; hint?: string }

export function TextField({
  label, error, hint, ...props
}: FieldExtras & InputHTMLAttributes<HTMLInputElement>) {
  const messageId = useId()
  const described = error || hint ? messageId : undefined
  return (
    <FieldWrap label={label} required={props.required} error={error} hint={hint} describedBy={described}>
      <input
        className={fieldClass(!!error)}
        aria-invalid={error ? true : undefined}
        aria-describedby={described}
        {...props}
      />
    </FieldWrap>
  )
}

export function TextArea({
  label, error, hint, ...props
}: FieldExtras & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  const messageId = useId()
  const described = error || hint ? messageId : undefined
  return (
    <FieldWrap label={label} required={props.required} error={error} hint={hint} describedBy={described}>
      <textarea
        className={`${fieldClass(!!error)} h-24 py-3 resize-none`}
        aria-invalid={error ? true : undefined}
        aria-describedby={described}
        {...props}
      />
    </FieldWrap>
  )
}

export function SelectField({
  label, error, hint, children, ...props
}: FieldExtras & SelectHTMLAttributes<HTMLSelectElement>) {
  const messageId = useId()
  const described = error || hint ? messageId : undefined
  return (
    <FieldWrap label={label} required={props.required} error={error} hint={hint} describedBy={described}>
      <select
        className={fieldClass(!!error)}
        aria-invalid={error ? true : undefined}
        aria-describedby={described}
        {...props}
      >
        {children}
      </select>
    </FieldWrap>
  )
}
