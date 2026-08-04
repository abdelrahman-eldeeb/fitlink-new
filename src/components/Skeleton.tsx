/**
 * Skeletons for route-level loads, replacing the centred spinner that blanks
 * the whole screen — including the header the user was already looking at.
 * A skeleton keeps the page's shape on screen, so the layout doesn't jump when
 * the data lands and the wait doesn't read as a blank error.
 *
 * Use a skeleton for the *first* load of a page. Use <Spinner /> for a refresh
 * or a small action, where the shape is already on screen.
 *
 * prefers-reduced-motion (index.css) freezes the pulse; the grey shapes still
 * carry the message on their own.
 */

export function Skeleton({
  className = '',
  style,
}: {
  className?: string
  /** For placeholders that must reserve a ratio, e.g. a card image. */
  style?: React.CSSProperties
}) {
  return <div aria-hidden className={`bg-ink-100 animate-pulse ${className}`} style={style} />
}

/** A paragraph's worth of grey lines. The last one is short, like real text. */
export function SkeletonText({ lines = 3, className = '' }: { lines?: number; className?: string }) {
  return (
    <div className={`space-y-2 ${className}`}>
      {Array.from({ length: lines }).map((_, i) => (
        <Skeleton
          key={i}
          className={`h-3 rounded-full ${i === lines - 1 ? 'w-2/3' : 'w-full'}`}
        />
      ))}
    </div>
  )
}

/** Matches <Card padded> — avatar/thumb, title line, two body lines. */
export function SkeletonCard({ lines = 2 }: { lines?: number }) {
  return (
    <div className="bg-white rounded-card shadow-card p-4 flex gap-3">
      <Skeleton className="w-12 h-12 rounded-2xl shrink-0" />
      <div className="flex-1 space-y-2 pt-1">
        <Skeleton className="h-3.5 w-1/2 rounded-full" />
        <SkeletonText lines={lines} />
      </div>
    </div>
  )
}

/** The common case: a screen that is a list of cards. */
export function SkeletonList({ rows = 4, className = '' }: { rows?: number; className?: string }) {
  return (
    <div role="status" aria-busy="true" aria-label="Loading" className={`space-y-3 ${className}`}>
      {Array.from({ length: rows }).map((_, i) => (
        <SkeletonCard key={i} />
      ))}
    </div>
  )
}

/** Stat tiles — the shape the dashboards (revenue, earnings, attendance) load into. */
export function SkeletonStats({ tiles = 4, className = '' }: { tiles?: number; className?: string }) {
  return (
    <div role="status" aria-busy="true" aria-label="Loading" className={`grid grid-cols-2 gap-3 ${className}`}>
      {Array.from({ length: tiles }).map((_, i) => (
        <div key={i} className="bg-white rounded-card shadow-card p-4 space-y-2">
          <Skeleton className="h-3 w-20 rounded-full" />
          <Skeleton className="h-6 w-24 rounded-lg" />
        </div>
      ))}
    </div>
  )
}

/**
 * Whole-page placeholder for routes that open straight into a list. Pass
 * `title={false}` on pages that keep a real <TopHeader> mounted while loading —
 * which they should, so the back button never disappears mid-wait.
 */
export function SkeletonPage({ rows = 4, title = true }: { rows?: number; title?: boolean }) {
  return (
    <div className="px-5 pt-4 pb-6">
      {title && (
        <div className="space-y-2 mb-5">
          <Skeleton className="h-5 w-40 rounded-full" />
          <Skeleton className="h-3 w-56 rounded-full" />
        </div>
      )}
      <SkeletonList rows={rows} />
    </div>
  )
}
