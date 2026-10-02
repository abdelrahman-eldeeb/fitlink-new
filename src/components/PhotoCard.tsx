import { Link } from 'react-router-dom'
import { VenueImage } from './VenueImage'

/**
 * The image-led cards of the trainee's utility screens (memberships,
 * packages): the provider's own picture — a gym's cover, a coach's photo — with
 * the title over it, a status pill in the corner, and a white body below.
 * No picture means VenueImage's branded fallback, never an invented one.
 */

export type PillTone = 'active' | 'expired' | 'open' | 'resolved' | 'declined' | 'neutral'

const PILL: Record<PillTone, string> = {
  active: 'bg-surface-tint-1 text-brand',
  resolved: 'bg-surface-tint-1 text-brand',
  open: 'bg-amber-50 text-amber-700',
  declined: 'bg-red-50 text-red-600',
  expired: 'bg-red-50 text-red-600',
  neutral: 'bg-ink-100 text-ink-700',
}

export function StatusPill({ tone, children, onPhoto = false }: { tone: PillTone; children: React.ReactNode; onPhoto?: boolean }) {
  return (
    <span className={`inline-flex items-center h-7 px-3 rounded-full text-xs font-semibold whitespace-nowrap ${
      onPhoto && (tone === 'expired' || tone === 'declined') ? 'bg-surface text-red-600' : PILL[tone]
    } ${onPhoto ? 'shadow-sm' : ''}`}>
      {children}
    </span>
  )
}

export function PhotoCard({ name, image, title, subtitle, pill, actions, to, fallbackIcon, children }: {
  /** The provider's name — VenueImage derives the fallback gradient from it. */
  name: string
  image: string | null | undefined
  title: string
  subtitle?: React.ReactNode
  pill?: React.ReactNode
  /** Round buttons on the photo's lower end (message, request a plan). */
  actions?: React.ReactNode
  /** Tapping the picture opens the provider's existing profile. */
  to?: string
  fallbackIcon?: React.ReactNode
  children?: React.ReactNode
}) {
  const photo = (
    <VenueImage name={name} image={image} rounded="rounded-none" className="w-full h-[148px]" fallbackIcon={fallbackIcon}>
      <div className="absolute inset-0 bg-gradient-to-t from-black/70 via-black/20 to-transparent" aria-hidden />
      {pill && <div className="absolute top-3 end-3">{pill}</div>}
      <div className="absolute inset-x-4 bottom-3 flex items-end gap-3">
        <div className="flex-1 min-w-0">
          <p dir="auto" className="text-[19px] font-bold text-white leading-tight truncate text-start">{title}</p>
          {subtitle && <p className="text-sm text-white/85 mt-0.5 truncate">{subtitle}</p>}
        </div>
      </div>
    </VenueImage>
  )
  return (
    <article className="rounded-[22px] overflow-hidden bg-surface shadow-card border border-ink-100 fl-fade-in">
      <div className="relative">
        {to ? <Link to={to} className="block active:opacity-90">{photo}</Link> : photo}
        {actions && <div className="absolute bottom-3 end-3 flex gap-2">{actions}</div>}
      </div>
      {children && <div className="px-4 pt-3 pb-3.5">{children}</div>}
    </article>
  )
}

/** A white round icon button that sits on a photo. */
export function PhotoAction({ label, onClick, disabled, children }: {
  label: string
  onClick: () => void
  disabled?: boolean
  children: React.ReactNode
}) {
  return (
    <button type="button" aria-label={label} title={label} onClick={onClick} disabled={disabled}
      className="w-11 h-11 rounded-full bg-surface text-brand shadow-card flex items-center justify-center
                 active:scale-95 transition-transform disabled:opacity-60">
      {children}
    </button>
  )
}

/** One icon + text line in a card body. */
export function InfoLine({ icon: Icon, children }: { icon: React.ComponentType<{ className?: string }>; children: React.ReactNode }) {
  return (
    <p className="flex items-center gap-2 text-sm text-ink-700 py-0.5">
      <Icon className="w-4 h-4 text-ink-500 shrink-0" aria-hidden />
      <span className="min-w-0">{children}</span>
    </p>
  )
}
