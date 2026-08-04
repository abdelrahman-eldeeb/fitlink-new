import type { ButtonHTMLAttributes } from 'react'
import { Spinner } from './Spinner'

type Variant = 'primary' | 'outline' | 'ghost'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant
  fullWidth?: boolean
  /** Action in flight: disables the button and shows a spinner inside it, so
   *  the feedback stays on the control the user pressed rather than blanking
   *  the page. Pair it with a present-tense label ("Booking…"). */
  loading?: boolean
}

const VARIANTS: Record<Variant, string> = {
  primary:
    'bg-teal-600 text-white font-semibold shadow-sm active:scale-[0.98] ' +
    'hover:bg-teal-500 disabled:bg-ink-300 disabled:text-white disabled:cursor-not-allowed',
  outline:
    'border-2 border-teal-600 text-teal-600 font-semibold bg-white ' +
    'hover:bg-teal-50 disabled:border-ink-300 disabled:text-ink-300 disabled:cursor-not-allowed',
  ghost:
    'text-ink-500 font-semibold bg-transparent ' +
    'hover:bg-ink-100 disabled:opacity-50 disabled:cursor-not-allowed',
}

/**
 * The button's own classes, exported so a <Link> can be styled as one without
 * nesting a real <button> inside an anchor (EmptyState's action does this).
 */
export function buttonClass({
  variant = 'primary',
  fullWidth = false,
  className = '',
}: { variant?: Variant; fullWidth?: boolean; className?: string } = {}) {
  return [
    'h-12 px-6 rounded-pill text-sm transition-all duration-150',
    VARIANTS[variant],
    fullWidth ? 'w-full' : '',
    className,
  ]
    .filter(Boolean)
    .join(' ')
}

export function Button({
  variant = 'primary',
  fullWidth = false,
  loading = false,
  disabled,
  className = '',
  children,
  ...props
}: ButtonProps) {
  return (
    <button
      className={buttonClass({ variant, fullWidth, className })}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...props}
    >
      {loading ? (
        <span className="inline-flex items-center justify-center gap-2">
          <Spinner inline tone={variant === 'primary' ? 'light' : 'brand'} />
          {children}
        </span>
      ) : (
        children
      )}
    </button>
  )
}
