import { ErrorBanner } from './Spinner'
import { SkeletonList } from './Skeleton'
import type { Section } from '../lib/useSection'

/**
 * Renders one useSection region: its own skeleton while it loads, its own
 * retryable error if it fails, its content when it lands. Sibling sections are
 * unaffected either way — which is the whole point of splitting them up.
 */
export function SectionBody<T>({
  section,
  rows = 3,
  skeleton,
  children,
}: {
  section: Section<T>
  /** Skeleton rows, when using the default list placeholder. */
  rows?: number
  /** Replaces the default placeholder where the region isn't list-shaped. */
  skeleton?: React.ReactNode
  children: React.ReactNode
}) {
  if (section.loading) return <>{skeleton ?? <SkeletonList rows={rows} />}</>
  if (section.error) {
    return <ErrorBanner inline message={section.error} onRetry={section.reload} />
  }
  return <>{children}</>
}
