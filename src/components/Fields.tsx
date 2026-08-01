import type { InputHTMLAttributes, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react'

interface FieldWrapProps {
  label: string
  children: React.ReactNode
}

function FieldWrap({ label, children }: FieldWrapProps) {
  return (
    <label className="block">
      <span className="text-sm font-medium text-ink-700 mb-1.5 block">{label}</span>
      {children}
    </label>
  )
}

/* h-12 (48px) clears both platform minimums for a tap target — iOS 44pt and
   Android 48dp. text-base is 16px, below which iOS Safari zooms the page in on
   focus and does not zoom back out. */
const fieldClass =
  'w-full h-12 px-4 rounded-xl border border-ink-300 text-base text-ink-900 placeholder:text-ink-500 focus:border-teal-500 focus:ring-1 focus:ring-teal-500 outline-none'

export function TextField({ label, ...props }: { label: string } & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <FieldWrap label={label}>
      <input className={fieldClass} {...props} />
    </FieldWrap>
  )
}

export function TextArea({ label, ...props }: { label: string } & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return (
    <FieldWrap label={label}>
      <textarea className={`${fieldClass} h-24 py-3 resize-none`} {...props} />
    </FieldWrap>
  )
}

export function SelectField({
  label,
  children,
  ...props
}: { label: string } & SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <FieldWrap label={label}>
      <select className={fieldClass} {...props}>
        {children}
      </select>
    </FieldWrap>
  )
}
