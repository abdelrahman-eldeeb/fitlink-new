import type { TourAreaResponse } from '../types'

/** The tour's areas as a scrollable row — jump anywhere, including areas no
 *  arrow leads to yet. Thumbnails when the area has one. */
export function TourAreaStrip({
  areas, currentId, onSelect, label,
}: {
  areas: TourAreaResponse[]
  currentId: number | null
  onSelect: (areaId: number) => void
  label: string
}) {
  if (areas.length < 2) return null
  return (
    <div role="group" aria-label={label} className="flex gap-2 overflow-x-auto pb-1 -mx-1 px-1">
      {areas.map(a => {
        const active = a.id === currentId
        return (
          <button key={a.id} type="button" onClick={() => onSelect(a.id)} aria-pressed={active}
            className={`shrink-0 flex items-center gap-2 h-11 ps-1 pe-3 rounded-pill text-xs font-medium border ${
              active ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
            } ${a.thumbnailUrl ? '' : 'ps-3'}`}>
            {a.thumbnailUrl && (
              <img src={a.thumbnailUrl} alt="" loading="lazy" className="w-12 h-9 rounded-full object-cover" />
            )}
            {a.areaName}
          </button>
        )
      })}
    </div>
  )
}
