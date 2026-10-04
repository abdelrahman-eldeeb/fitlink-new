/**
 * Who / what / when / where / cost of a booking, as hairline rows: the one
 * summary every booking step shows, so the client never has to remember what
 * they picked a screen ago. Presentation only; rows with no value are skipped.
 */
export function BookingSummary({ title, rows, total }: {
  title?: string
  rows: { label: string; value: React.ReactNode }[]
  /** The amount due, set apart under the rows. */
  total?: { label: string; value: React.ReactNode; note?: React.ReactNode }
}) {
  const shown = rows.filter(r => r.value != null && r.value !== '')
  return (
    <section className="rounded-panel bg-surface shadow-card px-4 pt-3 pb-4">
      {title && <h2 className="text-overline uppercase rtl:tracking-normal text-ink-500 pt-1 pb-1">{title}</h2>}
      <dl className="divide-y divide-ink-100">
        {shown.map(r => (
          <div key={r.label} className="flex items-baseline justify-between gap-4 py-2.5">
            <dt className="text-caption text-ink-500 shrink-0">{r.label}</dt>
            <dd className="text-sm font-semibold text-ink-900 text-end min-w-0 break-words">{r.value}</dd>
          </div>
        ))}
      </dl>
      {total && (
        <div className="mt-2 pt-3 border-t border-line">
          <p className="text-caption text-ink-500">{total.label}</p>
          <div className="text-num-l text-ink-900 tabular-nums mt-1">{total.value}</div>
          {total.note && <div className="text-caption text-ink-500 mt-1">{total.note}</div>}
        </div>
      )}
    </section>
  )
}
