import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Check, X } from 'lucide-react'
import { Dialog } from './Dialog'
import { Button } from './Button'

/**
 * FitLink avatars — the client's picture on their own profile (phase_cc).
 *
 * Clients pick one of these instead of uploading a photo; only the key is
 * stored (client_profiles.avatar_key), so the artwork can be redrawn or
 * replaced here without touching saved data. Keys must stay stable: a key
 * removed from this list falls back to the neutral silhouette.
 *
 * Drawn as flat SVG busts on a 120×120 grid so they stay crisp from a 32px
 * list row to the 112px profile header.
 */

type Hair = 'crop' | 'buzz' | 'curly' | 'ponytail' | 'bun' | 'long' | 'hijab'
type Top = 'tee' | 'tank' | 'hoodie'
type Extra = 'headband' | 'cap' | 'beard'

interface AvatarSpec {
  key: string
  bg: string
  skin: string
  hair: string
  hairStyle: Hair
  top: string
  topStyle: Top
  extras?: Extra[]
  accent?: string
}

export const AVATARS: AvatarSpec[] = [
  { key: 'a01', bg: '#CFF5F6', skin: '#E8B894', hair: '#2B1D16', hairStyle: 'crop',     top: '#0E9AA0', topStyle: 'tee' },
  { key: 'a02', bg: '#FDE7D9', skin: '#F6D3B8', hair: '#6B3E26', hairStyle: 'ponytail', top: '#F2795B', topStyle: 'tank', extras: ['headband'], accent: '#FFFFFF' },
  { key: 'a03', bg: '#DDEFFC', skin: '#C98E68', hair: '#0E7C86', hairStyle: 'hijab',    top: '#1F3B57', topStyle: 'hoodie' },
  { key: 'a04', bg: '#FFF1C9', skin: '#7A4A2E', hair: '#1A1311', hairStyle: 'curly',    top: '#E9B44C', topStyle: 'tee' },
  { key: 'a05', bg: '#E6E9FF', skin: '#A86B47', hair: '#1E1612', hairStyle: 'buzz',     top: '#3557C9', topStyle: 'tank', extras: ['beard'] },
  { key: 'a06', bg: '#E3F5E1', skin: '#5A3621', hair: '#120D0B', hairStyle: 'bun',      top: '#2F855A', topStyle: 'tee' },
  { key: 'a07', bg: '#FCE3E3', skin: '#F6D3B8', hair: '#C68B4B', hairStyle: 'crop',     top: '#D9485F', topStyle: 'tee',  extras: ['cap'], accent: '#1F2937' },
  { key: 'a08', bg: '#F1E6F6', skin: '#E8B894', hair: '#3B2416', hairStyle: 'long',     top: '#7E5BA6', topStyle: 'hoodie' },
  { key: 'a09', bg: '#D7F2EC', skin: '#C98E68', hair: '#1A1311', hairStyle: 'crop',     top: '#E9B44C', topStyle: 'tank', extras: ['headband'], accent: '#F2795B' },
  { key: 'a10', bg: '#ECE7DF', skin: '#A86B47', hair: '#2A1A12', hairStyle: 'long',     top: '#0E9AA0', topStyle: 'tank', extras: ['headband'], accent: '#1F3B57' },
  { key: 'a11', bg: '#FDEBD2', skin: '#E8B894', hair: '#B5651D', hairStyle: 'bun',      top: '#475569', topStyle: 'hoodie' },
  { key: 'a12', bg: '#E2ECF3', skin: '#F6D3B8', hair: '#9CA3AF', hairStyle: 'crop',     top: '#2F855A', topStyle: 'tee',  extras: ['beard'] },
]

export function findAvatar(key: string | null | undefined): AvatarSpec | null {
  return AVATARS.find(a => a.key === key) ?? null
}

const SHADE = 'rgba(0,0,0,0.14)'

function AvatarArt({ spec, clip }: { spec: AvatarSpec; clip: string }) {
  const { skin, hair, hairStyle, top, topStyle, extras = [], accent = '#FFFFFF' } = spec
  const hijab = hairStyle === 'hijab'
  return (
    <g clipPath={`url(#${clip})`}>
      <rect width="120" height="120" fill={spec.bg} />

      {/* Hair that falls behind the head and shoulders. */}
      {hairStyle === 'long' && <path d="M37 54 C37 32 47 25 60 25 C73 25 83 32 83 54 L86 92 L34 92 Z" fill={hair} />}
      {hairStyle === 'ponytail' && <ellipse cx="83" cy="58" rx="7" ry="15" fill={hair} transform="rotate(-14 83 58)" />}
      {hijab && <path d="M34 58 C34 33 45 24 60 24 C75 24 86 33 86 58 L88 80 C88 92 76 98 60 98 C44 98 32 92 32 80 Z" fill={hair} />}

      {/* Neck and shoulders. */}
      {!hijab && <rect x="52" y="66" width="16" height="22" rx="6" fill={skin} />}
      {!hijab && <rect x="52" y="68" width="16" height="6" rx="3" fill={SHADE} />}
      {topStyle === 'tank' ? (
        <>
          <path d="M18 120 C20 98 36 88 60 88 C84 88 100 98 102 120 Z" fill={skin} />
          <path d="M38 120 L41 95 C44 91 48 89 51 89 Q60 99 69 89 C72 89 76 91 79 95 L82 120 Z" fill={top} />
        </>
      ) : (
        <path d="M18 120 C20 98 36 87 60 87 C84 87 100 98 102 120 Z" fill={top} />
      )}
      {topStyle === 'tee' && <path d="M50 88 Q60 97 70 88" fill="none" stroke={SHADE} strokeWidth="3" strokeLinecap="round" />}
      {topStyle === 'hoodie' && (
        <>
          <path d="M42 92 C46 82 74 82 78 92" fill="none" stroke={SHADE} strokeWidth="6" strokeLinecap="round" />
          <path d="M55 96 L54 108 M65 96 L66 108" stroke="rgba(255,255,255,0.7)" strokeWidth="2" strokeLinecap="round" />
        </>
      )}

      {/* Head. */}
      <ellipse cx="60" cy="52" rx={hijab ? 16 : 19} ry={hijab ? 19 : 22} fill={skin} />
      {!hijab && (
        <>
          <ellipse cx="41" cy="54" rx="3.2" ry="4.5" fill={skin} />
          <ellipse cx="79" cy="54" rx="3.2" ry="4.5" fill={skin} />
        </>
      )}

      {/* Hair on top of the head. */}
      {(hairStyle === 'crop' || hairStyle === 'ponytail' || hairStyle === 'bun' || hairStyle === 'long') && (
        <path d="M40 52 C38 33 48 27 60 27 C73 27 83 33 80 52 C78 43 71 37 60 37 C50 37 43 42 40 52 Z" fill={hair} />
      )}
      {hairStyle === 'buzz' && (
        <path d="M41 48 C41 34 50 29 60 29 C71 29 80 34 79 48 C76 41 69 37 60 37 C51 37 44 41 41 48 Z" fill={hair} opacity="0.92" />
      )}
      {hairStyle === 'curly' && (
        <g fill={hair}>
          <circle cx="44" cy="42" r="8" /><circle cx="51" cy="34" r="9" /><circle cx="61" cy="31" r="9.5" />
          <circle cx="71" cy="34" r="9" /><circle cx="77" cy="43" r="7.5" /><circle cx="41" cy="50" r="5.5" />
          <circle cx="80" cy="51" r="5" />
        </g>
      )}
      {hairStyle === 'bun' && <circle cx="60" cy="24" r="8" fill={hair} />}

      {/* Face — kept minimal so twelve of them read as one family. */}
      <circle cx="53" cy="54" r="1.9" fill="#1F2937" opacity="0.85" />
      <circle cx="67" cy="54" r="1.9" fill="#1F2937" opacity="0.85" />
      <path d="M55 62.5 Q60 66.5 65 62.5" fill="none" stroke="#1F2937" strokeOpacity="0.7" strokeWidth="1.8" strokeLinecap="round" />

      {extras.includes('beard') && (
        <path d="M42 56 C43 71 51 76 60 76 C69 76 77 71 78 56 C75 64 68 68.5 60 68.5 C52 68.5 45 64 42 56 Z" fill={hair} />
      )}
      {extras.includes('headband') && (
        <path d="M40.5 42 C47 36 73 36 79.5 42 L79.8 47.5 C73 41.5 47 41.5 40.2 47.5 Z" fill={accent} />
      )}
      {extras.includes('cap') && (
        <>
          <path d="M39 46 C39 31 49 25 60 25 C72 25 81 31 81 46 Z" fill={accent} />
          <path d="M60 46 L92 46 C92 50 86 51 80 50 L60 50 Z" fill={accent} />
          <circle cx="60" cy="26" r="2" fill="rgba(255,255,255,0.5)" />
        </>
      )}
    </g>
  )
}

/** The neutral bust — a client who has not picked yet, and a coach with no
 *  photo. Brand-tinted, no face, so it never pretends to be someone. */
function SilhouetteArt({ clip }: { clip: string }) {
  return (
    <g clipPath={`url(#${clip})`}>
      <rect width="120" height="120" fill="var(--color-surface-tint-1)" />
      <g fill="var(--color-brand)" opacity="0.32">
        <ellipse cx="60" cy="50" rx="19" ry="22" />
        <path d="M18 120 C20 96 36 84 60 84 C84 84 100 96 102 120 Z" />
      </g>
    </g>
  )
}

/**
 * A client's avatar by key. `rounded` picks the frame: the profile header uses
 * a soft squircle, lists and pickers a circle.
 */
export function FitAvatar({ avatarKey, size = 48, rounded = 'full', className = '', label }: {
  avatarKey: string | null | undefined
  size?: number
  rounded?: 'full' | 'squircle'
  className?: string
  /** Accessible name; decorative (hidden) when omitted. */
  label?: string
}) {
  const clip = `fa-${useId().replace(/:/g, '')}`
  const spec = findAvatar(avatarKey)
  const r = rounded === 'full' ? 60 : 34
  return (
    <svg viewBox="0 0 120 120" width={size} height={size} className={`shrink-0 ${className}`}
      role={label ? 'img' : undefined} aria-label={label} aria-hidden={label ? undefined : true}>
      <defs><clipPath id={clip}><rect width="120" height="120" rx={r} /></clipPath></defs>
      {spec ? <AvatarArt spec={spec} clip={clip} /> : <SilhouetteArt clip={clip} />}
    </svg>
  )
}

/**
 * A coach's picture in a list: their own photo when they uploaded one, the
 * FitLink silhouette when they didn't — never a giant initial. Kept apart from
 * the client avatar set on purpose: coaches don't pick from it.
 */
export function CoachAvatar({ image, size = 44, className = '' }: {
  image?: string | null
  size?: number
  className?: string
}) {
  const [failed, setFailed] = useState(false)
  if (image && !failed) {
    return (
      <img src={image} alt="" onError={() => setFailed(true)} loading="lazy"
        style={{ width: size, height: size }}
        className={`shrink-0 rounded-full object-cover bg-ink-100 ${className}`} />
    )
  }
  return <FitAvatar avatarKey={null} size={size} className={className} />
}

/**
 * "Choose your avatar" — a bottom sheet over the profile. The pick is only a
 * preview until the client confirms, so browsing never saves anything.
 */
export function AvatarPicker({ current, saving, onSave, onClose }: {
  current: string | null
  saving: boolean
  onSave: (key: string) => void
  onClose: () => void
}) {
  const { t } = useTranslation()
  const [picked, setPicked] = useState<string | null>(current)
  const title = t('client.avatar.title')

  return (
    <Dialog label={title} onClose={saving ? undefined : onClose}
      className="fixed inset-0 z-[60] bg-black/50 flex items-end justify-center fl-fade-in"
      onClick={e => { if (e.target === e.currentTarget && !saving) onClose() }}>
      <div className="w-full max-w-[430px] rounded-t-sheet bg-surface shadow-card-md fl-sheet-up"
        style={{ paddingBottom: 'max(16px, env(safe-area-inset-bottom))' }}>
        <div className="pt-2.5 flex justify-center" aria-hidden>
          <span className="w-10 h-1 rounded-full bg-ink-300" />
        </div>
        <div className="flex items-start justify-between px-5 pt-3">
          <div>
            <h2 className="text-xl font-bold tracking-tight rtl:tracking-normal text-ink-900">{title}</h2>
            <p className="text-sm text-ink-500 mt-0.5">{t('client.avatar.hint')}</p>
          </div>
          <button type="button" onClick={onClose} disabled={saving} aria-label={t('common.close')}
            className="w-10 h-10 -me-2 rounded-full flex items-center justify-center text-ink-900">
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* The live preview: what the profile will show. */}
        <div className="flex justify-center pt-4 pb-5">
          <FitAvatar key={picked ?? 'none'} avatarKey={picked} size={96} rounded="squircle" className="fl-pop" />
        </div>

        <div role="radiogroup" aria-label={title} className="grid grid-cols-4 gap-3 px-5">
          {AVATARS.map((a, i) => {
            const on = picked === a.key
            return (
              <button key={a.key} type="button" role="radio" aria-checked={on}
                aria-label={t('client.avatar.option', { n: i + 1 })}
                onClick={() => setPicked(a.key)}
                className={`relative aspect-square rounded-full transition-transform duration-150 active:scale-95 ${
                  on ? 'ring-[3px] ring-[var(--color-brand)] ring-offset-2 ring-offset-[var(--color-surface)]' : ''
                }`}>
                <FitAvatar avatarKey={a.key} size={120} className="w-full h-full" />
                {on && (
                  <span className="absolute -bottom-0.5 -end-0.5 w-6 h-6 rounded-full bg-brand-fill text-on-fill
                                   flex items-center justify-center border-2 border-[var(--color-surface)] fl-pop">
                    <Check className="w-3.5 h-3.5" strokeWidth={3} />
                  </span>
                )}
              </button>
            )
          })}
        </div>

        <div className="px-5 pt-6">
          <Button fullWidth loading={saving} disabled={!picked || picked === current}
            onClick={() => picked && onSave(picked)}>
            {saving ? t('common.saving') : t('client.avatar.use')}
          </Button>
        </div>
      </div>
    </Dialog>
  )
}
