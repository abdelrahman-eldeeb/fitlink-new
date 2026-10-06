import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate, useLocation, Link } from 'react-router-dom'
import { Trans, useTranslation } from 'react-i18next'
import { ArrowLeft, ArrowRight, Languages } from 'lucide-react'
import { useAuth } from '../../context/AuthContext'
import { useLanguage } from '../../context/LanguageContext'
import { directionOf } from '../../i18n'
import { heroSlidesApi } from '../../api/heroSlides'
import type { HeroSlot } from '../../api/heroSlides'
import { Spinner } from '../../components/Spinner'
import { FLLogo } from '../../components/Logo'
import { useLightStatusBarText } from '../../lib/statusBar'
import { JoinArt, JOIN_ART, JOIN_ARROW_PX, JOIN_BLUR_PX, JOIN_PANELS, FULL_FRAME, joinArtSrc, type Box, type JoinRole } from '../../components/JoinArt'
import type { UserRole } from '../../types'

const ROLE_HOME: Record<UserRole, string> = {
  CLIENT: '/client/home',
  COACH: '/coach/home',
  GYM_MANAGER: '/gym/home',
  ADMIN: '/admin/dashboard',
}

/**
 * The rotating headline is the brief: in four screens a visitor sees that
 * FitLink is for finding a coach, for finding a gym, for coaching, and for
 * running a gym — before being asked which one they are.
 *
 * Clients get two of the four because they arrive wanting one of two different
 * things, and a single slide can only sell one of them.
 *
 * The copy lives in the translation files under `welcome.slide.*`; the artwork
 * is uploaded by an admin (Admin → Sign-up Slideshow) and fetched below. A slot
 * with no photo yet falls back to a flat dark panel, so this screen is never broken
 * by missing artwork.
 *
 * Each headline is one `<Trans>` string with the highlighted noun wrapped in
 * <1>…</1> rather than a lead + word pair, because Arabic does not put the
 * emphasised noun in the same position English does — the translator moves the
 * tags, not the code.
 */
const SLIDES = [
  {
    slot: 'CLIENT_COACH' as HeroSlot,
    gradient: 'var(--color-hero-panel)',
    id: 'coach',
  },
  {
    slot: 'CLIENT_GYM' as HeroSlot,
    gradient: 'var(--color-hero-panel)',
    id: 'gym',
  },
  {
    slot: 'COACH' as HeroSlot,
    gradient: 'var(--color-hero-panel)',
    id: 'clientBase',
  },
  {
    slot: 'GYM' as HeroSlot,
    gradient: 'var(--color-hero-panel)',
    id: 'growGym',
  },
]

const SLIDE_MS = 5000

/** Slide i's place relative to the shown one, the shortest way round the loop,
 *  so wrapping from the last slide to the first moves forwards. */
function loopOffset(i: number, at: number) {
  let offset = i - at
  if (offset > SLIDES.length / 2) offset -= SLIDES.length
  if (offset < -SLIDES.length / 2) offset += SLIDES.length
  return offset
}

/** Past this much horizontal travel the gesture is a swipe, not a tap. */
const SWIPE_CLAIM_PX = 10
/** Past this much, letting go advances instead of snapping back. */
const SWIPE_COMMIT_PX = 56

export function Welcome() {
  const { t, i18n } = useTranslation()
  const { user, loading } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [index, setIndex] = useState(0)
  // The role picker is its own history entry, so the phone's Back, the
  // screen's Back and a refresh all agree on which screen is showing.
  const rolesOpen = (location.state as { roles?: boolean } | null)?.roles === true
  // Set by "Get started" only, so the role picture slices in when it's asked
  // for — not when Back returns to it from a sign-up page, or on a refresh.
  const wipeIn = useRef(false)
  const [images, setImages] = useState<Partial<Record<HeroSlot, string>>>({})
  // Live finger offset, in px, while a swipe is in progress.
  const [dragDx, setDragDx] = useState(0)
  const [dragging, setDragging] = useState(false)
  const drag = useRef<{ id: number; x: number; y: number; claimed: boolean } | null>(null)

  const rtl = directionOf(i18n.language) === 'rtl'

  // The index the strip was last drawn at, so a render can tell which slides
  // are merely gliding to a neighbouring spot and which are wrapping round.
  const shownIndex = useRef(index)
  useEffect(() => { shownIndex.current = index }, [index])

  const step = useCallback(
    (delta: number) => setIndex(i => (i + delta + SLIDES.length) % SLIDES.length),
    [],
  )

  function onPointerDown(e: React.PointerEvent) {
    if (e.pointerType === 'mouse' && e.button !== 0) return
    drag.current = { id: e.pointerId, x: e.clientX, y: e.clientY, claimed: false }
  }

  function onPointerMove(e: React.PointerEvent) {
    const d = drag.current
    if (!d || d.id !== e.pointerId) return
    const dx = e.clientX - d.x
    if (!d.claimed) {
      // Mostly-vertical or still-tiny movement stays a tap, so the buttons
      // underneath keep working.
      if (Math.abs(dx) < SWIPE_CLAIM_PX || Math.abs(dx) <= Math.abs(e.clientY - d.y)) return
      d.claimed = true
      // Capturing only once the swipe is claimed retargets the rest of the
      // gesture to the shell — a swipe that started on the CTA doesn't end as
      // a click on it.
      e.currentTarget.setPointerCapture(e.pointerId)
      setDragging(true)
    }
    setDragDx(dx)
  }

  function onPointerEnd(e: React.PointerEvent) {
    const d = drag.current
    if (!d || d.id !== e.pointerId) return
    drag.current = null
    if (!d.claimed) return
    const dx = e.clientX - d.x
    if (Math.abs(dx) > SWIPE_COMMIT_PX) {
      // Dragging the strip left reveals what sits to its right — which is the
      // next slide in English and the previous one in Arabic.
      step((rtl ? dx > 0 : dx < 0) ? 1 : -1)
    }
    setDragging(false)
    setDragDx(0)
  }

  useEffect(() => {
    // Quietly optional: no artwork just means the dark panel shows, which is a
    // complete design rather than a broken one.
    heroSlidesApi.list()
      .then(slides => setImages(Object.fromEntries(
        slides.filter(s => s.image).map(s => [s.slot, s.image as string]))))
      .catch(() => {})
  }, [])

  useEffect(() => {
    if (!loading && user) {
      navigate(ROLE_HOME[user.role], { replace: true })
    }
  }, [loading, user, navigate])

  useEffect(() => {
    // Auto-advance is decoration, so it's the first thing to go when the user
    // has asked for less motion — the dots and swiping still allow browsing by
    // hand. Keying the timer on `index` restarts the full 10s after a manual
    // move, so a slide the visitor just chose isn't yanked away mid-read.
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    if (reduced || rolesOpen || dragging) return
    const timer = setTimeout(() => step(1), SLIDE_MS)
    return () => clearTimeout(timer)
  }, [rolesOpen, dragging, index, step])

  // The hero is dark photography in both themes, and it runs under the iOS
  // status bar — dark clock text there is unreadable.
  useLightStatusBarText()

  // Session restore hits the backend, so it can outrun a bare ring; the
  // 300ms delay keeps a fast restore from flashing one at all.
  if (loading) return <Spinner delayMs={300} label={t('common.checkingSession')} />

  const slide = SLIDES[index]

  const slideshow = (
    <div
      className="app-shell relative overflow-hidden"
      // pan-y keeps vertical browser gestures alive while we take the
      // horizontal axis for the slideshow.
      style={{ touchAction: 'pan-y' }}
      onPointerDown={onPointerDown}
      onPointerMove={onPointerMove}
      onPointerUp={onPointerEnd}
      onPointerCancel={onPointerEnd}
    >
      {/* A strip laid out by transform rather than a stack of cross-fades: the
          slides have to be able to follow a finger, which needs the neighbours
          to already be sitting off-screen where the drag can pull them in.
          Releasing a swipe just changes `index`, and the transform transition
          carries each slide the rest of the way from wherever it was let go. */}
      {SLIDES.map((s, i) => {
        let offset = loopOffset(i, index)
        const before = loopOffset(i, shownIndex.current)
        const adjacent = Math.abs(offset) <= 1
        // Only a slide that is a neighbour both before and after the change
        // glides. One that wraps round the loop (slide 1 moving from far left
        // to the right edge as slide 4 comes in) would otherwise sweep across
        // the screen; it jumps instead, while it's off-screen anyway.
        const glide = !dragging && adjacent && Math.abs(before) <= 1 && Math.abs(offset - before) <= 1
        // translateX is physical, so Arabic has to be flipped by hand: later
        // slides queue up on the left the way the dots do.
        if (rtl) offset = -offset
        return (
          <div
            key={s.id}
            aria-hidden={i !== index}
            className={glide ? 'absolute inset-0 transition-transform duration-700 ease-out' : 'absolute inset-0'}
            style={{
              background: s.gradient,
              transform: `translateX(calc(${offset * 100}% + ${dragDx}px))`,
              // Only the current slide and its two neighbours can be on screen;
              // hiding the rest keeps the wrap-around repositioning invisible.
              opacity: adjacent ? 1 : 0,
            }}
          >
            {images[s.slot] && (
              <img
                src={images[s.slot]}
                alt=""
                draggable={false}
                className="w-full h-full object-cover select-none"
              />
            )}
          </div>
        )
      })}

      {/* Scrim: the logo sits top and the headline + CTA bottom, so both ends
          are darkened rather than the middle where the subject usually is. */}
      <div className="absolute inset-0 bg-gradient-to-b from-black/70 via-black/25 to-black/85" />

      <div className="relative flex flex-col h-full px-6 pt-8 pb-8">
        <div className="flex items-center justify-between">
          {/* White: this one sits on photography, not on the app's white shell. */}
          <FLLogo size={44} tone="light" />
          <WelcomeLanguageSwitch />
        </div>

        <div className="flex-1" />

        <div className="flex gap-1.5" role="tablist" aria-label={t('welcome.chooseHighlight')}>
          {SLIDES.map((s, i) => (
            <button
              key={s.id}
              role="tab"
              aria-selected={i === index}
              aria-label={t(`welcome.slide.${s.id}.tab`)}
              onClick={() => setIndex(i)}
              /* 44px tap target via padding, while the visible dot stays small. */
              className="py-3 -my-3 px-1"
            >
              <span
                className={`block h-1 rounded-full transition-all duration-300 ${
                  // Sits on the hero photo, not on a themed surface — stays
                  // white in both themes.
                  i === index ? 'w-7 bg-white' : 'w-3 bg-white/40'
                }`}
              />
            </button>
          ))}
        </div>

        <h1 className="mt-4 mb-6 text-[34px] leading-[1.12] font-bold text-white tracking-tight rtl:tracking-normal">
          <Trans
            i18nKey={`welcome.slide.${slide.id}.headline`}
            components={{ 1: <span className="text-teal-300" /> }}
          />
        </h1>

        <button
          onClick={() => {
            wipeIn.current = !window.matchMedia('(prefers-reduced-motion: reduce)').matches
            navigate(location.pathname, { state: { roles: true } })
          }}
          className="w-full h-14 rounded-pill bg-brand-fill text-on-fill font-semibold
                     shadow-card-md active:scale-[0.98] transition-transform
                     hover:bg-brand-fill"
        >
          {t('welcome.getStarted')}
        </button>
        {/* One Trans string rather than a sentence plus a link glued on:
            Arabic puts the link at the other end of the clause. */}
        <p className="text-center text-sm text-white/75 mt-4">
          <Trans
            i18nKey="welcome.haveAccount"
            components={{
              1: <Link to="/login" className="font-semibold text-white underline underline-offset-2" />,
            }}
          />
        </p>
      </div>
    </div>
  )

  if (rolesOpen) {
    const intro = wipeIn.current
    return (
      <RolePicker
        intro={intro}
        // The slices land on top of the slideshow, so it stays beneath them
        // until they have covered it.
        underlay={intro ? slideshow : null}
        onIntroDone={() => { wipeIn.current = false }}
        onBack={() => {
          // Pushed from the slideshow, so stepping back lands on it; a restored
          // tab with no entry behind it is sent there directly instead of
          // leaving FitLink.
          if (location.key !== 'default') navigate(-1)
          else navigate(location.pathname, { replace: true, state: null })
        }}
      />
    )
  }

  return slideshow
}

/**
 * The first thing on the first screen: switch to the other language before
 * anything else. The same switch as Profile's LanguageToggle (useLanguage →
 * i18next, cached under `fitlink-lang`), so the choice carries through sign-up
 * and the whole app, and Profile can change it back later. Shows the other
 * language in its own script, small and secondary to the logo.
 */
function WelcomeLanguageSwitch() {
  const { t } = useTranslation()
  const { language, setLanguage } = useLanguage()
  const other = language === 'ar' ? 'en' : 'ar'
  return (
    <button
      type="button"
      onClick={() => setLanguage(other)}
      aria-label={t('settings.language.title')}
      /* 44px tap target via padding; the visible label stays small. */
      className="flex items-center gap-1.5 min-h-[44px] px-2 -me-2 text-sm font-semibold text-white/85 active:text-white"
    >
      <Languages className="w-4 h-4" aria-hidden />
      <span lang={other}>{t(`settings.language.option.${other}`)}</span>
    </button>
  )
}

/**
 * What the role picture says and where it points, drawn in the picture's own
 * pixels so it zooms with the tapped panel. English keeps the headlines that
 * are part of the photo; Arabic draws its own over the softened copy
 * (joinArtSrc). Every panel gets a small arrow in its bottom corner — the only
 * cue that it can be tapped — pointing the way the language reads.
 */
function RoleArtOverlay({ hidden }: { hidden: boolean }) {
  const { t } = useTranslation()
  const { direction } = useLanguage()
  const rtl = direction === 'rtl'
  const Arrow = rtl ? ArrowLeft : ArrowRight
  return (
    <g aria-hidden pointerEvents="none" style={{ opacity: hidden ? 0 : 1, transition: 'opacity 200ms' }}>
      {JOIN_PANELS.map(p => {
        const [ax, ay] = rtl ? p.arrow.rtl : p.arrow.ltr
        return (
          <g key={p.role}>
            {rtl && (
              <text
                x={p.text.right}
                fontSize={46}
                fontWeight={700}
                style={{ direction: 'rtl' }}
                textAnchor="start"
              >
                <tspan x={p.text.right} y={p.text.baselines[0]} className="fill-white">
                  {t(`welcome.roleArt.${p.role}.lead`)}
                </tspan>
                <tspan x={p.text.right} y={p.text.baselines[1]} className="fill-teal-300">
                  {t(`welcome.roleArt.${p.role}.accent`)}
                </tspan>
              </text>
            )}
            <Arrow
              x={ax}
              y={ay}
              width={JOIN_ARROW_PX}
              height={JOIN_ARROW_PX}
              color="white"
              strokeWidth={2.25}
              style={{ filter: 'drop-shadow(0 1px 2px rgb(0 0 0 / 0.6))' }}
            />
          </g>
        )
      })}
    </g>
  )
}

/** Long enough to read as the panel opening up, short enough not to stall a tap. */
const ZOOM_MS = 650

/**
 * The way in from "Get started": the three panels arrive one after another,
 * from alternating sides, each led by a brand-cyan slice of the same shape —
 * so the picture is assembled along its own diagonals over the slideshow.
 */
const WIPE = { stagger: 110, accentMs: 480, photoLag: 90, photoMs: 520 }
const WIPE_TOTAL_MS = WIPE.stagger * (JOIN_PANELS.length - 1) + WIPE.photoLag + WIPE.photoMs
const BRAND_CYAN = '#00C4CC'

const lerpBox = (a: Box, b: Box, k: number): Box => ({
  x: a.x + (b.x - a.x) * k,
  y: a.y + (b.y - a.y) * k,
  w: a.w + (b.w - a.w) * k,
  h: a.h + (b.h - a.h) * k,
})

/**
 * "Get started" opens one full-screen picture of three diagonal panels — client,
 * coach, gym — each a link to that role's sign-up. The picture carries its own
 * headlines, so the tap areas are polygons in its pixel space drawn in the same
 * SVG, which keeps them aligned however `slice` crops it to the phone.
 *
 * A tap zooms into that panel and softens it, then opens the sign-up page,
 * which starts on exactly that frame (see SignupScene) — the photo becomes the
 * page's background without a cut.
 */
function RolePicker({
  intro,
  underlay,
  onIntroDone,
  onBack,
}: {
  intro: boolean
  underlay: React.ReactNode
  onIntroDone: () => void
  onBack: () => void
}) {
  const { t, i18n } = useTranslation()
  const navigate = useNavigate()
  const [frame, setFrame] = useState<Box>(FULL_FRAME)
  const [chosen, setChosen] = useState<JoinRole | null>(null)
  const raf = useRef(0)
  // 'off' (no intro) → 'ready' (slices parked off-screen) → 'in' (moving) → 'off'.
  const [wipe, setWipe] = useState<'off' | 'ready' | 'in'>(intro ? 'ready' : 'off')
  const introDone = useRef(onIntroDone)
  introDone.current = onIntroDone

  useEffect(() => {
    if (wipe !== 'ready') return
    // Two frames: the parked slices must paint once before they can move.
    let inner = 0
    const outer = requestAnimationFrame(() => {
      inner = requestAnimationFrame(() => setWipe('in'))
    })
    return () => {
      cancelAnimationFrame(outer)
      cancelAnimationFrame(inner)
    }
  }, [wipe])

  useEffect(() => {
    if (wipe !== 'in') return
    const timer = setTimeout(() => {
      setWipe('off')
      introDone.current()
    }, WIPE_TOTAL_MS + 40)
    return () => clearTimeout(timer)
  }, [wipe])

  useEffect(() => {
    // Fetch the three sign-up screens now, so the zoom isn't followed by a
    // wait for the page it opens onto.
    import('./RegisterClient')
    import('./RegisterCoach')
    import('./RegisterGym')
    return () => cancelAnimationFrame(raf.current)
  }, [])

  function choose(panel: (typeof JOIN_PANELS)[number]) {
    if (chosen || wipe !== 'off') return
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      navigate(panel.to)
      return
    }
    setChosen(panel.role)
    const start = performance.now()
    const tick = (now: number) => {
      const k = Math.min(1, (now - start) / ZOOM_MS)
      setFrame(lerpBox(FULL_FRAME, panel.frame, 1 - Math.pow(1 - k, 3)))
      if (k < 1) raf.current = requestAnimationFrame(tick)
      else navigate(panel.to, { state: { fromRoles: true } })
    }
    raf.current = requestAnimationFrame(tick)
  }

  return (
    <div className="app-shell relative overflow-hidden bg-black">
      {wipe !== 'off' && <div className="absolute inset-0">{underlay}</div>}
      <div
        className="absolute inset-0"
        style={{
          // Ends exactly where SignupScene's background begins.
          filter: chosen ? `blur(${JOIN_BLUR_PX}px)` : 'none',
          transform: chosen ? 'scale(1.06)' : 'none',
          transition: `filter 400ms ease-in 250ms, transform ${ZOOM_MS}ms ease-out`,
        }}
      >
        <JoinArt frame={frame} showImage={wipe === 'off'} className="absolute inset-0 w-full h-full">
          {wipe !== 'off' && JOIN_PANELS.map((p, i) => {
            // Top and bottom come in from the right, the middle from the left.
            const from = i % 2 === 0 ? '100%' : '-100%'
            const slide = (delay: number, ms: number): React.CSSProperties => ({
              transformBox: 'fill-box',
              transform: wipe === 'in' ? 'none' : `translateX(${from})`,
              transition: `transform ${ms}ms cubic-bezier(0.22, 1, 0.36, 1) ${delay}ms`,
            })
            const delay = i * WIPE.stagger
            return (
              <g key={p.role} aria-hidden>
                <clipPath id={`join-slice-${p.role}`}>
                  <polygon points={p.points} />
                </clipPath>
                <polygon points={p.points} fill={BRAND_CYAN} style={slide(delay, WIPE.accentMs)} />
                <g style={slide(delay + WIPE.photoLag, WIPE.photoMs)}>
                  <image
                    href={joinArtSrc(i18n.resolvedLanguage)}
                    width={JOIN_ART.w}
                    height={JOIN_ART.h}
                    clipPath={`url(#join-slice-${p.role})`}
                  />
                </g>
              </g>
            )
          })}
          {/* Faded while the picture assembles and once a panel is chosen —
              the sign-up page it zooms into draws the bare photo. */}
          <RoleArtOverlay hidden={wipe !== 'off' || !!chosen} />
          <g role="group" aria-label={t('welcome.chooseRole')}>
            {JOIN_PANELS.map(p => (
              <polygon
                key={p.role}
                points={p.points}
                role="link"
                tabIndex={chosen ? -1 : 0}
                aria-label={t(`welcome.role.${p.role}`)}
                onClick={() => choose(p)}
                onKeyDown={e => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault()
                    choose(p)
                  }
                }}
                className="cursor-pointer fill-transparent outline-none active:fill-white/10
                           focus-visible:stroke-white focus-visible:[stroke-width:6]"
              />
            ))}
          </g>
        </JoinArt>
      </div>
      <div
        aria-hidden
        className="absolute inset-0 bg-black/25 pointer-events-none transition-opacity duration-500 delay-150"
        style={{ opacity: chosen ? 1 : 0 }}
      />
      <div
        className="absolute inset-x-0 bottom-0 flex justify-center transition-opacity duration-200"
        style={{ paddingBottom: 'calc(env(safe-area-inset-bottom) + 20px)', opacity: chosen || wipe !== 'off' ? 0 : 1 }}
      >
        <button
          onClick={onBack}
          disabled={!!chosen}
          className="h-11 px-7 rounded-pill bg-black/65 text-sm font-semibold
                     text-white active:scale-[0.98] transition-transform"
        >
          {t('common.back')}
        </button>
      </div>
    </div>
  )
}
