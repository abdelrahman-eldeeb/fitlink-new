import { Star } from 'lucide-react'

/** Click-to-select star input (1-5), or a read-only display. Pass onChange
 *  to make it interactive (whole-star selection); omit it for a read-only
 *  display variant, which renders the exact fractional fill instead of
 *  rounding — e.g. 4.2 shows 4 full stars plus a 20%-filled 5th star. */
export function StarRating({
  value, onChange, size = 22,
}: {
  value: number
  onChange?: (stars: number) => void
  size?: number
}) {
  const stars = [1, 2, 3, 4, 5]
  return (
    <div className="flex items-center gap-1">
      {stars.map(s => {
        const fillPercent = onChange
          ? (s <= Math.round(value) ? 100 : 0)
          : Math.max(0, Math.min(1, value - (s - 1))) * 100
        return (
          <button
            key={s}
            type="button"
            disabled={!onChange}
            onClick={() => onChange?.(s)}
            className={onChange ? 'cursor-pointer' : 'cursor-default'}
          >
            <span className="relative inline-block" style={{ width: size, height: size }}>
              <Star width={size} height={size} className="absolute inset-0 text-ink-300" />
              {fillPercent > 0 && (
                <span className="absolute inset-0 overflow-hidden" style={{ width: `${fillPercent}%` }}>
                  <Star width={size} height={size} className="text-amber-500 fill-amber-500" />
                </span>
              )}
            </span>
          </button>
        )
      })}
    </div>
  )
}
