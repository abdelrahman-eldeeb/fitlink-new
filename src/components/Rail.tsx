import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'

/**
 * A horizontally scrolling row of cards under a titled header — the shape the
 * home screen uses to show several kinds of content without burying any of them
 * behind a tab.
 *
 * Scroll snapping and the peeking last card are deliberate: a card cut off at
 * the right edge is what tells a user the row scrolls at all.
 */
export function Rail({
  title,
  subtitle,
  seeAllTo,
  children,
}: {
  title: string
  subtitle?: string
  seeAllTo?: string
  children: React.ReactNode
}) {
  const { t } = useTranslation()
  return (
    <section className="mt-7 first:mt-5">
      <div className="px-5 flex items-baseline justify-between gap-3">
        <div className="min-w-0">
          <h2 className="font-bold text-ink-900 text-[17px] leading-tight">{title}</h2>
          {subtitle && <p className="text-xs text-ink-500 mt-0.5">{subtitle}</p>}
        </div>
        {seeAllTo && (
          <Link
            to={seeAllTo}
            className="text-xs font-semibold text-brand whitespace-nowrap py-2 -my-2"
          >
            {t('common.seeAll')}
          </Link>
        )}
      </div>

      {/* -mx/px pair lets cards bleed to the screen edge while keeping the first
          card aligned with the page gutter. */}
      <div
        className="mt-3 flex gap-3 overflow-x-auto px-5 scroll-px-5 pb-1 snap-x snap-mandatory
                   [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      >
        {children}
      </div>
    </section>
  )
}
