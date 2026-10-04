import type { ButtonHTMLAttributes } from 'react'
import { Spinner } from './Spinner'

type Variant = 'primary' | 'outline' | 'ghost' | 'danger'
type Size = 'md' | 'sm'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant
  /** md = 48px (default, the one primary action); sm = 40px (row and card actions). */
  size?: Size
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
    'enabled:hover:brightness-95 disabled:bg-ink-300 disabled:text-ink-700 disabled:cursor-not-allowed',
  outline:
    'border-2 border-border-brand text-brand font-semibold bg-surface ' +
    'hover:bg-surface-tint-1 disabled:border-ink-300 disabled:text-ink-500 disabled:cursor-not-allowed',
  ghost:
    'text-ink-500 font-semibold bg-transparent ' +
    'hover:bg-ink-100 disabled:opacity-50 disabled:cursor-not-allowed',
  // Destructive confirm. Same fill in both themes (see --color-danger-fill).
  danger:
    'bg-danger-fill text-white font-semibold active:scale-[0.98] ' +
    'enabled:hover:brightness-95 disabled:opacity-60 disabled:cursor-not-allowed',
}

const SIZES: Record<Size, string> = {
  md: 'h-12 px-6 text-sm',
  sm: 'h-10 px-5 text-sm',
}

/**
 * The button's own classes, exported so a <Link> can be styled as one without
 * nesting a real <button> inside an anchor (EmptyState's action does this).
 */
export function buttonClass({
  variant = 'primary',
  size = 'md',
  fullWidth = false,
  className = '',
}: { variant?: Variant; size?: Size; fullWidth?: boolean; className?: string } = {}) {
  return [
    'rounded-pill transition-all duration-150',
    SIZES[size],
    VARIANTS[variant],
    fullWidth ? 'w-full' : '',
    className,
  ]
    .filter(Boolean)
    .join(' ')
}

export function Button({
  variant = 'primary',
  size = 'md',
  fullWidth = false,
  loading = false,
  disabled,
  className = '',
  children,
  ...props
}: ButtonProps) {
  return (
    <button
      className={buttonClass({ variant, size, fullWidth, className })}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...props}
    >
      {loading ? (
        <span className="inline-flex items-center justify-center gap-2">
          <Spinner inline tone={variant === 'primary' || variant === 'danger' ? 'light' : 'brand'} />
          {children}
        </span>
      ) : (
        children
      )}
    </button>
  )
}
