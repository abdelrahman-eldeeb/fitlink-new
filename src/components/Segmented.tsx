/** A segmented control with a sliding thumb (RTL-safe via inset-inline-start). */
export function Segmented({ value, onChange, options }: {
  value: string
  onChange: (v: string) => void
  options: { value: string; label: string }[]
}) {
  const i = Math.max(0, options.findIndex(o => o.value === value))
  const n = options.length
  return (
    <div className="relative grid bg-ink-100 p-1 rounded-full" style={{ gridTemplateColumns: `repeat(${n}, 1fr)` }}>
      <span aria-hidden className="absolute top-1 bottom-1 rounded-full bg-brand-fill shadow-sm transition-[inset-inline-start] duration-200 ease-out"
        style={{ width: `calc((100% - 8px) / ${n})`, insetInlineStart: `calc(4px + (100% - 8px) / ${n} * ${i})` }} />
      {options.map(o => (
        <button key={o.value} type="button" aria-pressed={o.value === value} onClick={() => onChange(o.value)}
          className={`relative h-9 text-[13px] font-semibold rounded-full transition-colors duration-200 ${
            o.value === value ? 'text-on-fill' : 'text-ink-700'
          }`}>
          {o.label}
        </button>
      ))}
    </div>
  )
}
