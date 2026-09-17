import { Star } from 'lucide-react'
import { useTranslation } from 'react-i18next'

/** Click-to-select star input (1-5), or a read-only display. Pass onChange
 *  to make it interactive (whole-star selection); omit it for a read-only
 *  display variant, which renders the exact fractional fill instead of
 *  rounding — e.g. 4.2 shows 4 full stars plus a 20%-filled 5th star.
 *
 *  The read-only variant is one labelled image, not five disabled buttons: a
 *  screen reader used to hear five unnamed buttons it could not press. The
 *  interactive variant names each star, and pads it to a 24px target. */
export function StarRating({
  value, onChange, size = 22,
}: {
  value: number
  onChange?: (stars: number) => void
  size?: number
}) {
  const { t } = useTranslation()
  const stars = [1, 2, 3, 4, 5]

  const glyph = (s: number) => {
    const fillPercent = onChange
      ? (s <= Math.round(value) ? 100 : 0)
      : Math.max(0, Math.min(1, value - (s - 1))) * 100
    return (
      <span className="relative inline-block" style={{ width: size, height: size }} aria-hidden>
        <Star width={size} height={size} className="absolute inset-0 text-ink-300" />
        {fillPercent > 0 && (
          <span className="absolute inset-0 overflow-hidden" style={{ width: `${fillPercent}%` }}>
            <Star width={size} height={size} className="text-amber-500 fill-amber-500" />
          </span>
        )}
      </span>
    )
  }

  if (!onChange) {
    return (
      <div className="flex items-center gap-1" role="img"
        aria-label={t('rating.starsOutOf', { value: Number.isInteger(value) ? value : value.toFixed(1) })}>
        {stars.map(s => <span key={s}>{glyph(s)}</span>)}
      </div>
    )
  }

  return (
    <div className="flex items-center gap-1">
      {stars.map(s => (
        <button
          key={s}
          type="button"
          onClick={() => onChange(s)}
          aria-label={t('rating.rateStars', { count: s })}
          aria-pressed={s <= Math.round(value)}
          className="cursor-pointer inline-flex items-center justify-center min-w-6 min-h-6"
        >
          {glyph(s)}
        </button>
      ))}
    </div>
  )
}
