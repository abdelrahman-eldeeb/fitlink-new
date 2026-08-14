import { useEffect, useState } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { heroSlidesApi } from '../../api/heroSlides'
import type { HeroSlot } from '../../api/heroSlides'
import { Spinner } from '../../components/Spinner'
import { FLLogo } from '../../components/Logo'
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
 * The copy lives here; the artwork is uploaded by an admin (Admin → Sign-up
 * Slideshow) and fetched below. A slot with no photo yet falls back to its
 * gradient, so this screen is never broken by missing artwork.
 */
const SLIDES = [
  {
    slot: 'CLIENT_COACH' as HeroSlot,
    gradient: 'linear-gradient(160deg, #0F172A 0%, #00575A 55%, #00ACB3 100%)',
    lead: 'Discover a great new',
    word: 'coach',
    body: 'Book sessions with certified coaches, in person or online.',
  },
  {
    slot: 'CLIENT_GYM' as HeroSlot,
    gradient: 'linear-gradient(160deg, #0F172A 0%, #00696E 55%, #4DDFEA 100%)',
    lead: 'Meet your new favorite',
    word: 'gym',
    body: 'Browse gyms, join a class, and walk through it before you go.',
  },
  {
    slot: 'COACH' as HeroSlot,
    gradient: 'linear-gradient(160deg, #0F172A 0%, #007378 60%, #26D5E4 100%)',
    lead: 'Grow your',
    word: 'client base',
    body: 'Get discovered, manage your bookings, and build training plans in one place.',
  },
  {
    slot: 'GYM' as HeroSlot,
    gradient: 'linear-gradient(160deg, #0F172A 0%, #005558 50%, #00C4CC 100%)',
    lead: 'Pack your classes, Grow your',
    word: 'gym',
    body: 'List your gym, hire coaches, and keep your schedule full.',
  },
]

const SLIDE_MS = 4500

export function Welcome() {
  const { user, loading } = useAuth()
  const navigate = useNavigate()
  const [index, setIndex] = useState(0)
  const [rolesOpen, setRolesOpen] = useState(false)
  const [images, setImages] = useState<Partial<Record<HeroSlot, string>>>({})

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
    // has asked for less motion — the dots still allow browsing by hand.
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    if (reduced || rolesOpen) return
    const timer = setInterval(() => setIndex(i => (i + 1) % SLIDES.length), SLIDE_MS)
    return () => clearInterval(timer)
  }, [rolesOpen])

  // Session restore hits the backend, so it can outrun a bare ring; the
  // 300ms delay keeps a fast restore from flashing one at all.
  if (loading) return <Spinner delayMs={300} label="Checking your session…" />

  const slide = SLIDES[index]

  return (
    <div className="app-shell relative overflow-hidden">
      {/* Stacked so slides cross-fade in place rather than pushing each other. */}
      {SLIDES.map((s, i) => (
        <div
          key={s.word}
          aria-hidden={i !== index}
          className="absolute inset-0 transition-opacity duration-700 ease-out"
          style={{ background: s.gradient, opacity: i === index ? 1 : 0 }}
        >
          {images[s.slot] && (
            <img
              src={images[s.slot]}
              alt=""
              className="w-full h-full object-cover"
            />
          )}
        </div>
      ))}

      {/* Scrim: the headline sits top-left and the CTA bottom, so both ends are
          darkened rather than the middle where the subject usually is. */}
      <div className="absolute inset-0 bg-gradient-to-b from-black/70 via-black/25 to-black/85" />

      <div className="relative flex flex-col h-full px-6 pt-8 pb-8">
        {/* White: this one sits on photography, not on the app's white shell. */}
        <FLLogo size={44} tone="light" />

        <div className="mt-7">
          <h1 className="text-[34px] leading-[1.12] font-extrabold text-white tracking-tight">
            {slide.lead}{' '}
            <span className="text-teal-300">{slide.word}</span>
          </h1>
          <p className="text-sm text-white/85 mt-3 max-w-[19rem] leading-relaxed">
            {slide.body}
          </p>
        </div>

        <div className="mt-5 flex gap-1.5" role="tablist" aria-label="Choose a highlight">
          {SLIDES.map((s, i) => (
            <button
              key={s.word}
              role="tab"
              aria-selected={i === index}
              aria-label={`${s.lead} ${s.word}`}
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
              Join as
            </p>
            <Link to="/register/client">
              <RoleTile icon={<ProfileIcon size={20} active />} title="Client"
                subtitle="Find coaches & gyms, book sessions" />
            </Link>
            <Link to="/register/coach">
              <RoleTile icon={<BriefcaseIcon size={20} active />} title="Coach"
                subtitle="Get hired, manage clients & plans" />
            </Link>
            <Link to="/register/gym">
              <RoleTile icon={<BuildingIcon size={20} active />} title="Gym Manager"
                subtitle="List your gym, hire coaches, run classes" />
            </Link>
            <button
              onClick={() => setRolesOpen(false)}
              className="w-full h-11 text-sm font-semibold text-white/70"
            >
              Back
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
              Get started
            </button>
            <p className="text-center text-sm text-white/75 mt-4">
              Already have an account?{' '}
              <Link to="/login" className="font-semibold text-white underline underline-offset-2">
                Log in
              </Link>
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
      <div className="ml-auto">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#CBD5E1"
          strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M9 18l6-6-6-6" />
        </svg>
      </div>
    </div>
  )
}
