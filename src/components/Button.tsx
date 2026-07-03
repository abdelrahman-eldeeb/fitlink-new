import type { ButtonHTMLAttributes } from 'react'

type Variant = 'primary' | 'outline' | 'ghost'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant
  fullWidth?: boolean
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

export function Button({
  variant = 'primary',
  fullWidth = false,
  className = '',
  children,
  ...props
}: ButtonProps) {
  return (
    <button
      className={[
        'h-12 px-6 rounded-pill text-sm transition-all duration-150',
        VARIANTS[variant],
        fullWidth ? 'w-full' : '',
        className,
      ]
        .filter(Boolean)
        .join(' ')}
      {...props}
    >
      {children}
    </button>
  )
}
