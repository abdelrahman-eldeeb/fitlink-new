import { useTranslation } from 'react-i18next'
import { ArrowLeft, Clock } from 'lucide-react'
import { VIBE_PREFS, demoVibeSource as source, type Crowd, type VibeGym, type VibeMatch as Match, type VibePref } from '../../../../lib/ai/showcase/vibeMatch'
import { Chips, Meter, Note, Row, Section, Tag, useDemoState, useL } from '../kit'

const ID = 'client.vibe-match' as const
const CROWD_LEVEL: Record<Crowd, number> = { quiet: 0.25, moderate: 0.5, busy: 0.75, packed: 1 }

export function VibeMatch() {
  const { t } = useTranslation()
  const L = useL()
  const [prefs, setPrefs] = useDemoState<VibePref[]>(ID, 'prefs', ['quiet', 'strength'])
  const [open, setOpen] = useDemoState<string | null>(ID, 'open', null)
  const matches = source.match(prefs)
  const current = matches.find(m => m.gym.id === open)
  const pref = (p: VibePref) => t(`aiShowcase.vibe.pref.${p}`)

  if (current) return <GymProfile m={current} prefs={prefs} onBack={() => setOpen(null)} />

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t('aiShowcase.vibe.title')}</h3>
          <p className="text-caption text-ink-500 mt-1">{t('aiShowcase.vibe.hint')}</p>
        </div>
        <Tag>{t('aiShowcase.vibe.demoGyms')}</Tag>
      </div>
      <div className="mt-4">
        <Chips multi label={t('aiShowcase.vibe.prefsLabel')} value={prefs} onChange={v => setPrefs(v as VibePref[])}
          options={VIBE_PREFS.map(p => ({ value: p, label: pref(p) }))} />
      </div>
      {prefs.length === 0 && <p className="mt-4 text-[14px] text-ink-500">{t('aiShowcase.vibe.pickOne')}</p>}

      <ol className="mt-5 space-y-4">
        {matches.map((m, k) => (
          <li key={m.gym.id}>
            <button type="button" onClick={() => setOpen(m.gym.id)}
              className="w-full text-start rounded-card overflow-hidden border bg-surface focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
              <div className="relative aspect-[16/9] bg-hero-panel">
                <img src={m.gym.photo} alt="" className="absolute inset-0 w-full h-full object-cover" loading="lazy" />
                <div aria-hidden className="absolute inset-0 bg-gradient-to-t from-black/75 via-black/10 to-transparent" />
                <div className="absolute inset-x-0 bottom-0 p-3.5 flex items-end justify-between gap-3">
                  <div className="min-w-0">
                    <p className="text-[11px] font-semibold text-white/80">#{k + 1} · {L(m.gym.area)}</p>
                    <p className="text-h2 text-white truncate">{L(m.gym.name)}</p>
                    <p className="text-caption text-white/80 truncate">{L(m.gym.style)}</p>
                  </div>
                  {m.score !== null && (
                    <p className="shrink-0 text-end text-white">
                      <span className="block text-num-l tabular-nums"><bdi>{m.score}%</bdi></span>
                      <span className="block text-[11px] text-white/80">{t('aiShowcase.common.match')}</span>
                    </p>
                  )}
                </div>
              </div>
              <div className="p-3.5 space-y-1.5">
                {m.because.length > 0 && (
                  <p className="text-[14px] text-ink-900">{m.because.map(b => t('aiShowcase.vibe.rated', { pref: pref(b.pref), n: b.rating })).join(' · ')}</p>
                )}
                {m.watchOut && <p className="text-[13px] text-amber-700">{t('aiShowcase.vibe.watchOut', { pref: pref(m.watchOut.pref), n: m.watchOut.rating })}</p>}
                <p className="text-[13px] text-ink-700">{L(m.gym.atmosphere)}</p>
                <p className="text-[13px] text-ink-500 flex items-center gap-1.5"><Clock size={13} aria-hidden /> {t('aiShowcase.vibe.suggested', { time: suggested(m, t, L) })}</p>
                <p className="text-caption text-ink-500">{m.gym.facilities.map(L).join(' · ')}</p>
              </div>
            </button>
          </li>
        ))}
      </ol>
      <Note>{t('aiShowcase.vibe.scoreNote')}</Note>
    </div>
  )
}

function suggested(m: Match, t: (k: string) => string, L: (x: { en: string; ar: string }) => string) {
  const time = L(m.suggestedTime.text)
  return m.suggestedTime.kind === 'default' ? time : `${time} (${t(`aiShowcase.vibe.${m.suggestedTime.kind}`)})`
}

function GymProfile({ m, prefs, onBack }: { m: Match; prefs: VibePref[]; onBack: () => void }) {
  const { t } = useTranslation()
  const L = useL()
  const gym: VibeGym = m.gym
  return (
    <div className="fl-fade-in">
      <button type="button" onClick={onBack} className="inline-flex items-center gap-1.5 text-sm font-semibold text-brand mb-3">
        <ArrowLeft size={16} aria-hidden className="rtl-mirror" /> {t('aiShowcase.common.allMatches')}
      </button>
      <div className="relative aspect-[4/3] rounded-card overflow-hidden bg-hero-panel">
        <img src={gym.photo} alt="" className="absolute inset-0 w-full h-full object-cover" />
        <div aria-hidden className="absolute inset-0 bg-gradient-to-t from-black/75 via-black/10 to-transparent" />
        <div className="absolute inset-x-0 bottom-0 p-4 text-white">
          <p className="text-caption text-white/80">{L(gym.area)}</p>
          <p className="text-h1">{L(gym.name)}</p>
          {m.score !== null && <p className="text-[14px] text-white/90 tabular-nums">{t('aiShowcase.vibe.matchPct', { n: m.score })}</p>}
        </div>
      </div>
      <Section title={t('aiShowcase.vibe.atmosphere')} className="mt-5">
        <Row label={t('aiShowcase.vibe.style')}>{L(gym.style)}</Row>
        <Row label={t('aiShowcase.vibe.music')}>{L(gym.music)}</Row>
        <Row label={t('aiShowcase.vibe.feel')}>{L(gym.atmosphere)}</Row>
        <Row label={t('aiShowcase.vibe.noise')}>{t(`aiShowcase.vibe.noiseLevel.${gym.noise}`)}</Row>
        <Row label={t('aiShowcase.vibe.classes')}>{L(gym.classEnergy)}</Row>
      </Section>
      <Section title={t('aiShowcase.vibe.howBusy')}>
        <div className="space-y-3">
          {(['morning', 'midday', 'evening'] as const).map(p => (
            <Meter key={p} label={t(`aiShowcase.vibe.part.${p}`)} value={CROWD_LEVEL[gym.crowd[p]]} right={t(`aiShowcase.vibe.crowd.${gym.crowd[p]}`)}
              tone={gym.crowd[p] === 'packed' ? 'amber' : 'brand'} />
          ))}
        </div>
        <p className="text-[13px] text-ink-700 mt-3">{t('aiShowcase.vibe.peakLine', { peak: L(gym.peak), off: L(gym.offPeak) })}</p>
        <p className="text-[13px] text-ink-900 font-semibold mt-1">{t('aiShowcase.vibe.forYou', { time: suggested(m, t, L) })}</p>
      </Section>
      <Section title={t('aiShowcase.vibe.ratings')} aside={<Tag>{t('aiShowcase.vibe.setByHand')}</Tag>}>
        <div className="space-y-2.5">
          {VIBE_PREFS.map(p => (
            <Meter key={p} label={t(`aiShowcase.vibe.pref.${p}`) + (prefs.includes(p) ? ` ${t('aiShowcase.vibe.yourPick')}` : '')} value={gym.ratings[p] / 10}
              right={`${gym.ratings[p]} / 10`} tone={prefs.includes(p) ? 'brand' : 'muted'} />
          ))}
        </div>
      </Section>
      <Section title={t('aiShowcase.vibe.facilities')}>
        <p className="text-[14px] text-ink-900">{gym.facilities.map(L).join(' · ')}</p>
        <p className="text-[14px] text-ink-700 mt-1">{gym.amenities.map(L).join(' · ')}</p>
      </Section>
      <Section title={t('aiShowcase.vibe.members')} aside={<Tag>{t('aiShowcase.vibe.aggregate')}</Tag>}>
        <p className="text-[14px] text-ink-700">{L(gym.members)}</p>
      </Section>
    </div>
  )
}
