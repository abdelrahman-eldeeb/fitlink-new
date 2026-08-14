import type { HTMLAttributes } from 'react'

interface CardProps extends HTMLAttributes<HTMLDivElement> {
  padded?: boolean   // false = no inner padding (for image-flush cards)
  shadow?: 'sm' | 'md'
}

export function Card({
  className = '',
  padded = true,
  shadow = 'sm',
  ...props
}: CardProps) {
  return (
    <div
      className={[
        'bg-surface rounded-card',
        shadow === 'sm' ? 'shadow-card' : 'shadow-card-md',
        padded ? 'p-4' : '',
        className,
      ]
        .filter(Boolean)
        .join(' ')}
      {...props}
    />
  )
}
