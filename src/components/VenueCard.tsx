import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { MapPin } from 'lucide-react'
import { StarIcon } from './Icons'
import { VenueImage } from './VenueImage'

/**
 * The photo-led card used for coaches and gyms alike — in a scrolling rail on
 * the home screen and in the full-width lists on Explore.
 *
 * - `rail` (home, coaches): a compact marketplace card — status on the photo's
 *   top corner, rating on its bottom corner, name and details underneath.
 * - `overlay` (home, gyms): a wider card with everything on the photo.
 * - `full` (Explore): the full-width list card.
 *
 * The rating sits on the image rather than under the title because it is the
 * single fact people scan for when choosing between two venues.
 */
export function VenueCard({
  to,
  name,
  image,
  meta,
  location,
  distance,
  rating,
  ratingCount,
  badge,
  badgeLive = false,
  fallbackIcon,
  variant = 'rail',
}: {
  to: string
  name: string
  image?: string | null
  /** Category line — specialties for a coach, offerings for a gym. */
  meta?: string
  location?: string | null
  /** Already formatted ("2.4 km") — from the server's distance, never computed here. */
  distance?: string | null
  rating?: number | null
  ratingCount?: number
  /** Optional corner flag ("Online", "Sponsored"). */
  badge?: string
  /** Draws the badge with a green dot — for a status, not a label. */
  badgeLive?: boolean
  /** Shown on the gradient when there is no photo (home rails only). */
  fallbackIcon?: React.ReactNode
  variant?: 'rail' | 'overlay' | 'full'
}) {
  if (variant === 'rail') {
    return (
      <Link to={to} className="w-[168px] shrink-0 snap-start block group">
        <VenueImage
          name={name}
          image={image}
          aspect="4/3"
          rounded="rounded-[20px]"
          fallbackIcon={fallbackIcon}
          className="transition-transform duration-200 group-active:scale-[0.98]"
        >
          {badge && <StatusPill label={badge} live={badgeLive} className="absolute top-2 start-2" />}
          {rating != null && (
            <RatingChip rating={rating} count={ratingCount} className="absolute bottom-2 start-2" />
          )}
        </VenueImage>
        <div className="pt-2 px-0.5">
          <p className="font-semibold text-[15px] text-ink-900 leading-tight truncate">{name}</p>
          {(meta || location) && (
            <p className="text-xs text-ink-500 mt-0.5 truncate">
              {[meta, location].filter(Boolean).join(' · ')}
            </p>
          )}
          {distance && <DistanceLine distance={distance} className="mt-1" />}
        </div>
      </Link>
    )
  }

  if (variant === 'overlay') {
    return (
      <Link to={to} className="w-[272px] shrink-0 snap-start block group">
        <VenueImage
          name={name}
          image={image}
          aspect="16/9"
          rounded="rounded-[20px]"
          fallbackIcon={fallbackIcon}
          className="transition-transform duration-200 group-active:scale-[0.99]"
        >
          <div className="absolute inset-x-0 bottom-0 h-3/4 bg-gradient-to-t from-black/70 to-transparent" />
          {badge && <StatusPill label={badge} live={badgeLive} className="absolute top-2.5 start-2.5" />}
          <div className="absolute inset-x-0 bottom-0 p-3.5">
            <div className="flex items-center gap-2 min-w-0">
              <p className="font-bold text-white text-[17px] leading-tight truncate">{name}</p>
              {rating != null && (
                <span className="inline-flex items-center gap-1 shrink-0">
                  <StarIcon size={12} />
                  <span className="text-xs font-semibold text-white">{rating.toFixed(1)}</span>
                  {ratingCount ? <span className="text-xs text-white/80">({formatCount(ratingCount)})</span> : null}
                </span>
              )}
            </div>
            {(location || distance) && (
              <p className="mt-1 text-xs text-white/85 truncate inline-flex items-center gap-1 max-w-full">
                <MapPin className="w-3 h-3 shrink-0" aria-hidden />
                <span className="truncate">{[location, distance].filter(Boolean).join(' · ')}</span>
              </p>
            )}
          </div>
        </VenueImage>
      </Link>
    )
  }

  return (
    <Link to={to} className="w-full block group">
      <VenueImage
        name={name}
        image={image}
        aspect="16/9"
        className="transition-transform duration-200 group-active:scale-[0.99]"
      >
        {rating != null && (
          <span
            className="absolute top-2.5 start-2.5 inline-flex items-center gap-1
                       rounded-lg bg-black/60 backdrop-blur-sm px-2 py-1"
          >
            <StarIcon size={11} />
            <span className="text-[11px] font-semibold text-white">
              {rating.toFixed(1)}
            </span>
            {ratingCount ? (
              <span className="text-[11px] text-white/90">({formatCount(ratingCount)})</span>
            ) : null}
          </span>
        )}
        {badge && (
          <span
            className="absolute top-2.5 end-2.5 rounded-lg bg-surface px-2 py-1
                       text-[10px] font-bold uppercase tracking-wide text-ink-900"
          >
            {badge}
          </span>
        )}
      </VenueImage>

      <div className="pt-2.5">
        <p className="font-semibold text-ink-900 leading-tight truncate">{name}</p>
        {meta && <p className="text-xs text-ink-600 mt-1 truncate">{meta}</p>}
        {(distance || location) && (
          <p className="text-xs text-ink-400 mt-0.5 truncate">
            {distance && <span className="font-semibold text-brand">{distance}</span>}
            {distance && location && ' · '}
            {location}
          </p>
        )}
      </div>
    </Link>
  )
}

/** Sits on photography, so it is white on a dark glass in both themes. */
function StatusPill({ label, live, className = '' }: { label: string; live: boolean; className?: string }) {
  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full bg-black/55 backdrop-blur-sm
                  px-2 py-0.5 text-[11px] font-medium text-white ${className}`}
    >
      {live && <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" aria-hidden />}
      {label}
    </span>
  )
}

function RatingChip({ rating, count, className = '' }: { rating: number; count?: number; className?: string }) {
  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full bg-black/55 backdrop-blur-sm
                  px-2 py-0.5 ${className}`}
    >
      <StarIcon size={11} />
      <span className="text-[11px] font-semibold text-white">{rating.toFixed(1)}</span>
      {count ? <span className="text-[11px] text-white/85">({formatCount(count)})</span> : null}
    </span>
  )
}

function DistanceLine({ distance, className = '' }: { distance: string; className?: string }) {
  const { t } = useTranslation()
  return (
    <p className={`text-xs text-ink-500 truncate inline-flex items-center gap-1 max-w-full ${className}`}>
      <MapPin className="w-3 h-3 shrink-0" aria-hidden />
      <span className="truncate">{t('client.home.away', { distance })}</span>
    </p>
  )
}

/** 18400 → "18k", matching how the rest of the app abbreviates large counts. */
function formatCount(n: number): string {
  if (n < 1000) return String(n)
  return `${(n / 1000).toFixed(n < 10_000 ? 1 : 0).replace(/\.0$/, '')}k`
}
