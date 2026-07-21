import { Star } from 'lucide-react'

/** Click-to-select star input (1-5). Pass onChange to make it interactive;
 *  omit it for a read-only display variant (e.g. showing an average). */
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
      {stars.map(s => (
        <button
          key={s}
          type="button"
          disabled={!onChange}
          onClick={() => onChange?.(s)}
          className={onChange ? 'cursor-pointer' : 'cursor-default'}
        >
          <Star
            width={size} height={size}
            className={s <= Math.round(value) ? 'text-amber-500 fill-amber-500' : 'text-ink-300'}
          />
        </button>
      ))}
    </div>
  )
}
