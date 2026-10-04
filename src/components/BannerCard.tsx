import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { bannerHref } from '../lib/bannerDestinations'
import type { BannerResponse } from '../api/banners'

type BannerContent = Pick<BannerResponse,
  'title' | 'description' | 'image' | 'ctaText' | 'destinationType' | 'destinationId' | 'gymId'>

/**
 * One home-page banner: a wide 2.6 : 1 card, photo behind, title, line of copy
 * and a white pill button on the start side.
 *
 * The same component renders on the three home pages and in Admin → Banners'
 * preview, so what admin approves is what people see. Every word and the photo
 * come from the server.
 *
 * It looks the same in light and dark mode on purpose: it is a photo with a
 * dark scrim and white type, not a themed surface. The aspect ratio is set on
 * the box, so nothing below it moves while the image loads.
 */
export function BannerCard({
  banner, eager = false, interactive = true,
}: {
  banner: BannerContent
  /** The first slide loads at once; later ones wait until scrolled near. */
  eager?: boolean
  /** false in the admin preview: renders the button, goes nowhere. */
  interactive?: boolean
}) {
  const href = bannerHref(banner)
  const showButton = !!banner.ctaText && banner.destinationType !== 'NONE'

  const body = (
    <div
      className="relative w-full overflow-hidden rounded-panel bg-[#1B2330] shadow-card
                 [container-type:inline-size]"
      style={{ aspectRatio: '2.6 / 1' }}
    >
      {banner.image && (
        <img
          src={banner.image}
          alt=""
          loading={eager ? 'eager' : 'lazy'}
          decoding="async"
          draggable={false}
          className="absolute inset-0 w-full h-full object-cover"
        />
      )}
      {/* The scrim sits under the text side only, so the photo's subject on
          the far side stays clear. Mirrored in Arabic with the text. */}
      <div aria-hidden className="absolute inset-0 bg-gradient-to-r rtl:bg-gradient-to-l
                                  from-black/75 via-black/45 via-45% to-transparent to-80%" />

      {/* Type is sized to the card (cqw), not the screen, so it keeps the
          reference's proportions at any width — phone, admin preview, tablet. */}
      <div className="absolute inset-0 flex flex-col justify-center gap-[2cqw] px-[5.5cqw] py-[3cqw] max-w-[66%]">
        {/* One line of title, two of copy, never shrunk: a long one ends in an
            ellipsis rather than being sliced through the middle of a line. */}
        <p className="shrink-0 font-bold text-white leading-[1.15] truncate text-[5.8cqw]">
          {banner.title}
        </p>
        {banner.description && (
          <p className="shrink-0 text-white/85 leading-snug line-clamp-2 text-[3.8cqw]">
            {banner.description}
          </p>
        )}
        {showButton && (
          <span className="shrink-0 mt-[1.5cqw] self-start inline-flex items-center h-[8.4cqw] px-[4.4cqw]
                           rounded-pill bg-white text-on-light font-bold uppercase tracking-wide rtl:tracking-normal
                           whitespace-nowrap text-[3.4cqw] max-w-full overflow-hidden text-ellipsis">
            {banner.ctaText}
          </span>
        )}
      </div>
    </div>
  )

  if (interactive && href) {
    return (
      <Link to={href} className="block rounded-panel active:scale-[0.99] transition-transform"
            aria-label={[banner.title, banner.ctaText].filter(Boolean).join(' · ')}>
        {body}
      </Link>
    )
  }
  return body
}

/**
 * The banners of one home page, swiped sideways, with a dot per banner.
 * One banner shows alone (no dots); none renders nothing at all, so the page
 * closes up around where it would have been.
 */
export function BannerCarousel({ banners, className = '' }: {
  banners: (BannerContent & { id?: number })[]
  /** Spacing around it, which differs per home page. */
  className?: string
}) {
  const { t } = useTranslation()
  const scroller = useRef<HTMLDivElement>(null)
  const [active, setActive] = useState(0)

  if (banners.length === 0) return null

  /** One slide's width plus the gap — scrollLeft is negative in RTL. */
  function step(el: HTMLDivElement) {
    const first = el.firstElementChild as HTMLElement | null
    return first ? first.offsetWidth + 12 : el.clientWidth
  }

  function onScroll() {
    const el = scroller.current
    if (!el) return
    setActive(Math.min(banners.length - 1, Math.round(Math.abs(el.scrollLeft) / step(el))))
  }

  function goTo(i: number) {
    const el = scroller.current
    if (!el) return
    const rtl = getComputedStyle(el).direction === 'rtl'
    el.scrollTo({ left: (rtl ? -1 : 1) * i * step(el), behavior: 'smooth' })
  }

  return (
    <section aria-roledescription="carousel" aria-label={t('banners.label')} className={className}>
      <div
        ref={scroller}
        onScroll={onScroll}
        className="flex gap-3 overflow-x-auto px-5 scroll-px-5 snap-x snap-mandatory
                   [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      >
        {banners.map((b, i) => (
          <div key={b.id ?? i}
               role="group" aria-roledescription="slide"
               aria-label={t('banners.slide', { n: i + 1, total: banners.length })}
               className="w-full shrink-0 snap-start">
            <BannerCard banner={b} eager={i === 0} />
          </div>
        ))}
      </div>

      {banners.length > 1 && (
        <div className="flex justify-center gap-2 mt-3">
          {banners.map((_, i) => (
            <button
              key={i}
              type="button"
              onClick={() => goTo(i)}
              aria-label={t('banners.goTo', { n: i + 1 })}
              aria-current={i === active ? 'true' : undefined}
              /* A 24px target around an 8px dot. */
              className="w-6 h-6 -mx-2 flex items-center justify-center"
            >
              <span className={`block h-2 rounded-full transition-all duration-200 ${
                i === active ? 'w-5 bg-brand' : 'w-2 bg-ink-300'}`} />
            </button>
          ))}
        </div>
      )}
    </section>
  )
}
