import { Link } from 'react-router-dom'
import { StarIcon } from './Icons'
import { VenueImage } from './VenueImage'

/**
 * The photo-led card used for coaches and gyms alike — in a scrolling rail on
 * the home screen and in the full-width lists on Explore.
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
  variant?: 'rail' | 'full'
}) {
  const width = variant === 'rail' ? 'w-[248px] shrink-0 snap-start' : 'w-full'

  return (
    <Link to={to} className={`${width} block group`}>
      <VenueImage
        name={name}
        image={image}
        aspect={variant === 'rail' ? '4/3' : '16/9'}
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

/** 18400 → "18k", matching how the rest of the app abbreviates large counts. */
function formatCount(n: number): string {
  if (n < 1000) return String(n)
  return `${(n / 1000).toFixed(n < 10_000 ? 1 : 0).replace(/\.0$/, '')}k`
}
