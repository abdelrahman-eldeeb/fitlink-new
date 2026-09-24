import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { Trans, useTranslation } from 'react-i18next'
import { useAuth } from '../../context/AuthContext'
import { directionOf } from '../../i18n'
import { heroSlidesApi } from '../../api/heroSlides'
import type { HeroSlot } from '../../api/heroSlides'
import { Spinner } from '../../components/Spinner'
import { FLLogo } from '../../components/Logo'
import { useLightStatusBarText } from '../../lib/statusBar'
import { ProfileIcon, BuildingIcon, BriefcaseIcon } from '../../components/Icons'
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
 * with no photo yet falls back to its gradient, so this screen is never broken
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
    gradient: 'linear-gradient(160deg, #0F172A 0%, #00575A 55%, #00ACB3 100%)',
    id: 'coach',
  },
  {
    slot: 'CLIENT_GYM' as HeroSlot,
    gradient: 'linear-gradient(160deg, #0F172A 0%, #00696E 55%, #4DDFEA 100%)',
    id: 'gym',
  },
  {
    slot: 'COACH' as HeroSlot,
    gradient: 'linear-gradient(160deg, #0F172A 0%, #007378 60%, #26D5E4 100%)',
    id: 'clientBase',
  },
  {
    slot: 'GYM' as HeroSlot,
    gradient: 'linear-gradient(160deg, #0F172A 0%, #005558 50%, #00C4CC 100%)',
    id: 'growGym',
  },
]

const SLIDE_MS = 5000

/** Past this much horizontal travel the gesture is a swipe, not a tap. */
const SWIPE_CLAIM_PX = 10
/** Past this much, letting go advances instead of snapping back. */
const SWIPE_COMMIT_PX = 56

export function Welcome() {
  const { t, i18n } = useTranslation()
  const { user, loading } = useAuth()
  const navigate = useNavigate()
  const [index, setIndex] = useState(0)
  const [rolesOpen, setRolesOpen] = useState(false)
  const [images, setImages] = useState<Partial<Record<HeroSlot, string>>>({})
  // Live finger offset, in px, while a swipe is in progress.
  const [dragDx, setDragDx] = useState(0)
  const [dragging, setDragging] = useState(false)
  const drag = useRef<{ id: number; x: number; y: number; claimed: boolean } | null>(null)

  const rtl = directionOf(i18n.language) === 'rtl'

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
    // Quietly optional: no artwork just means the gradients show, which is a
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

  return (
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
        // Shortest way round the loop, so wrapping from the last slide to the
        // first slides forwards instead of rewinding through the middle.
        let offset = i - index
        if (offset > SLIDES.length / 2) offset -= SLIDES.length
        if (offset < -SLIDES.length / 2) offset += SLIDES.length
        const adjacent = Math.abs(offset) <= 1
        // translateX is physical, so Arabic has to be flipped by hand: later
        // slides queue up on the left the way the dots do.
        if (rtl) offset = -offset
        return (
          <div
            key={s.id}
            aria-hidden={i !== index}
            className={dragging ? 'absolute inset-0' : 'absolute inset-0 transition-all duration-700 ease-out'}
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

      {/* Scrim: the headline sits top-left and the CTA bottom, so both ends are
          darkened rather than the middle where the subject usually is. */}
      <div className="absolute inset-0 bg-gradient-to-b from-black/70 via-black/25 to-black/85" />

      <div className="relative flex flex-col h-full px-6 pt-8 pb-8">
        {/* White: this one sits on photography, not on the app's white shell. */}
        <FLLogo size={44} tone="light" />

        <div className="mt-7">
          <h1 className="text-[34px] leading-[1.12] font-extrabold text-white tracking-tight">
            <Trans
              i18nKey={`welcome.slide.${slide.id}.headline`}
              components={{ 1: <span className="text-teal-300" /> }}
            />
          </h1>
          <p className="text-sm text-white/85 mt-3 max-w-[19rem] leading-relaxed">
            {t(`welcome.slide.${slide.id}.body`)}
          </p>
        </div>

        <div className="mt-5 flex gap-1.5" role="tablist" aria-label={t('welcome.chooseHighlight')}>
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

        <div className="flex-1" />

        {rolesOpen ? (
          <div className="space-y-2.5">
            <p className="text-xs font-semibold text-white/70 uppercase tracking-wider text-center mb-1">
              {t('welcome.joinAs')}
            </p>
            <Link to="/register/client">
              <RoleTile icon={<ProfileIcon size={20} active />} title={t('welcome.role.client.title')}
                subtitle={t('welcome.role.client.subtitle')} />
            </Link>
            <Link to="/register/coach">
              <RoleTile icon={<BriefcaseIcon size={20} active />} title={t('welcome.role.coach.title')}
                subtitle={t('welcome.role.coach.subtitle')} />
            </Link>
            <Link to="/register/gym">
              <RoleTile icon={<BuildingIcon size={20} active />} title={t('welcome.role.gym.title')}
                subtitle={t('welcome.role.gym.subtitle')} />
            </Link>
            <button
              onClick={() => setRolesOpen(false)}
              className="w-full h-11 text-sm font-semibold text-white/70"
            >
              {t('common.back')}
            </button>
          </div>
        ) : (
          <>
            <button
              onClick={() => setRolesOpen(true)}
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
          </>
        )}
      </div>
    </div>
  )
}

function RoleTile({
  icon,
  title,
  subtitle,
}: {
  icon: React.ReactNode
  title: string
  subtitle: string
}) {
  return (
    <div className="flex items-center gap-3.5 p-3.5 rounded-card bg-white/95 backdrop-blur-sm
                    shadow-card active:scale-[0.99] transition-transform">
      <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
        {icon}
      </div>
      <div className="min-w-0">
        <p className="font-semibold text-ink-900">{title}</p>
        <p className="text-xs text-ink-500 mt-0.5 truncate">{subtitle}</p>
      </div>
      <div className="ms-auto">
        <svg className="rtl-mirror" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#CBD5E1"
          strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M9 18l6-6-6-6" />
        </svg>
      </div>
    </div>
  )
}
