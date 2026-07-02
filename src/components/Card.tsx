import type { HTMLAttributes } from 'react'

export function Card({ className = '', ...props }: HTMLAttributes<HTMLDivElement>) {
  return (
    <div
      className={`bg-white rounded-card border border-ink-100 shadow-sm p-4 ${className}`}
      {...props}
    />
  )
}
