import { Link } from 'react-router-dom'
import { ArrowRight } from 'lucide-react'
import { VenueImage } from './VenueImage'

/**
 * The visual pieces My Bookings' session and class cards share — one card
 * shell, one header, one detail row, one action row — so the two kinds of
 * booking read as one product while each shows only its own data.
 */
export function BookingCard({ children }: { children: React.ReactNode }) {
  return (
    <div className="rounded-[22px] bg-surface border border-ink-100 shadow-card p-4">
      {children}
    </div>
  )
}

/** The anchor of the card: who (a session's coach) or what (a class), with its
 *  picture, and the status kept to one side. */
export function BookingCardHeader({ name, image, title, subtitle, status, fallbackIcon }: {
  /** Seeds the fallback gradient. */
  name: string
  image?: string | null
  title: React.ReactNode
  subtitle?: React.ReactNode
  status: React.ReactNode
  fallbackIcon: React.ReactNode
}) {
  return (
    <div className="flex items-start gap-3.5">
      <div className="w-16 h-16 shrink-0">
        <VenueImage name={name} image={image} aspect="1/1" rounded="rounded-2xl" fallbackIcon={fallbackIcon} />
      </div>
      {/* The status floats, so a long name flows beside it and then under it
          at full width instead of being squeezed into a sliver. */}
      <div className="flex-1 min-w-0 pt-1">
        <div className="float-end ms-2 mb-1">{status}</div>
        <p className="font-bold text-[17px] text-ink-900 leading-tight break-words">{title}</p>
        {subtitle && <p className="text-sm text-ink-500 mt-1 break-words">{subtitle}</p>}
      </div>
    </div>
  )
}

export function DetailRow({ icon, children }: { icon: React.ReactNode; children: React.ReactNode }) {
  return (
    <div className="flex items-start gap-3">
      <span className="w-5 h-5 mt-0.5 shrink-0 text-ink-500 flex items-center justify-center" aria-hidden>{icon}</span>
      <div className="flex-1 min-w-0">{children}</div>
    </div>
  )
}

/** Text actions under a hairline, side by side. */
export function CardActions({ children }: { children: React.ReactNode }) {
  return (
    <div className="mt-4 pt-1 border-t border-ink-100 flex flex-wrap items-stretch
                    [&>*+*]:border-s [&>*+*]:border-ink-100 [&>*+*]:ps-3">
      {children}
    </div>
  )
}

export function CardAction({ icon, label, to, onClick, expanded }: {
  icon: React.ReactNode
  label: string
  to?: string
  onClick?: () => void
  /** For an action that opens something in place (the workout plan). */
  expanded?: boolean
}) {
  const body = (
    <>
      <span className="shrink-0" aria-hidden>{icon}</span>
      {/* Some shared labels carry a text arrow of their own; the icon is the arrow here. */}
      <span className="leading-tight">{label.replace(/\s*[→←]\s*$/, '')}</span>
      {expanded !== true && <ArrowRight className="w-4 h-4 shrink-0 rtl-mirror" aria-hidden />}
    </>
  )
  const cls = 'flex-1 min-w-0 min-h-[48px] py-1.5 flex items-center gap-1.5 text-[13px] font-medium text-brand pe-1.5'
  return to ? (
    <Link to={to} className={cls}>{body}</Link>
  ) : (
    <button onClick={onClick} aria-expanded={expanded} className={`${cls} text-start`}>{body}</button>
  )
}
