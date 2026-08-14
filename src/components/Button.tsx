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
    // Hover is a brightness shift rather than a second fill colour: brand-fill
    // already resolves four ways (light/dark x high/soft), and a hard-coded
    // hover teal collides with the dark value.
    'bg-brand-fill text-on-fill font-semibold shadow-sm active:scale-[0.98] ' +
    'enabled:hover:brightness-95 disabled:bg-ink-300 disabled:text-white disabled:cursor-not-allowed',
  outline:
    'border-2 border-border-brand text-brand font-semibold bg-surface ' +
    'hover:bg-surface-tint-1 disabled:border-ink-300 disabled:text-ink-300 disabled:cursor-not-allowed',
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
