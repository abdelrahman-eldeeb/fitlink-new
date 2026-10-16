import { useTranslation } from 'react-i18next'
import { ArrowLeft, Check, Heart } from 'lucide-react'
import { Button } from '../../../Button'
import { Initials } from '../../../CoachUI'
import {
  AREAS, ENVIRONMENTS, LEVELS, PARTNER_ACTIVITIES, SLOTS, demoSocialSource as source,
  type ConnectionState, type MatchPart, type PartnerActivity, type PartnerFilters, type PartnerMatch, type Slot,
} from '../../../../lib/ai/showcase/social'
import { Chips, Meter, Note, Section, Select, Tag, useDemoState, useL, useList } from '../kit'

const ID = 'client.social-stacking' as const

/** Words for the parts of a match, shared by the list and the profile. */
function usePartWords() {
  const { t } = useTranslation()
  const list = useList()
  const P = 'aiShowcase.partners'
  return (m: PartnerMatch, part: MatchPart): string => {
    const p = m.profile
    switch (part.key) {
      case 'activities': return m.sharedActivities.length
        ? t(`${P}.bothTrain`, { what: list(m.sharedActivities.map(a => t(`${P}.activity.${a}`))) }) : t(`${P}.noActivity`)
      case 'schedule': return m.sharedSlots.length ? list(m.sharedSlots.map(s => t(`${P}.slot.${s}`))) : t(`${P}.noOverlap`)
      case 'location': return t(m.sameArea ? `${P}.alsoIn` : `${P}.trainsIn`, { area: t(`${P}.area.${p.area}`) })
      case 'level': return t(`${P}.selfReported`, { level: t(`aiShowcase.common.level.${p.level}`) })
      case 'environment': return t(`${P}.prefers`, { env: t(`${P}.env.${p.environment}`) })
    }
  }
}

export function WorkoutPartners() {
  const { t } = useTranslation()
  const L = useL()
  const list = useList()
  const words = usePartWords()
  const [filters, setFilters] = useDemoState<PartnerFilters>(ID, 'filters', source.initialFilters)
  const [open, setOpen] = useDemoState<string | null>(ID, 'open', null)
  const [connections, setConnections] = useDemoState<Record<string, ConnectionState>>(ID, 'connections', {})
  const set = <K extends keyof PartnerFilters>(k: K, v: PartnerFilters[K]) => setFilters(f => ({ ...f, [k]: v }))
  const matches = source.match(filters)
  const current = matches.find(m => m.profile.id === open)
  const stateOf = (id: string) => connections[id] ?? 'none'
  const setState = (id: string, s: ConnectionState) => setConnections(c => ({ ...c, [id]: s }))
  const P = 'aiShowcase.partners'

  if (current) return <Profile m={current} state={stateOf(current.profile.id)} onState={s => setState(current.profile.id, s)} onBack={() => setOpen(null)} />

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${P}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${P}.hint`)}</p>
        </div>
        <Tag>{t(`${P}.fictional`)}</Tag>
      </div>

      <Section title={t(`${P}.lookingFor`)} className="mt-5">
        <p className="text-caption text-ink-500 mb-1.5">{t(`${P}.activities`)}</p>
        <Chips multi label={t(`${P}.activities`)} value={filters.activities} onChange={v => set('activities', v as PartnerActivity[])}
          options={PARTNER_ACTIVITIES.map(a => ({ value: a, label: t(`${P}.activity.${a}`) }))} />
        <p className="text-caption text-ink-500 mt-3 mb-1.5">{t(`${P}.when`)}</p>
        <Chips multi label={t(`${P}.when`)} value={filters.slots} onChange={v => set('slots', v as Slot[])}
          options={SLOTS.map(s => ({ value: s, label: t(`${P}.slot.${s}`) }))} />
        <div className="grid grid-cols-2 gap-2 mt-3">
          <Select label={t(`${P}.areaLabel`)} value={filters.area} onChange={v => set('area', v as PartnerFilters['area'])}
            options={[{ value: 'any', label: t(`${P}.anyArea`) }, ...AREAS.map(a => ({ value: a, label: t(`${P}.area.${a}`) }))]} />
          <Select label={t(`${P}.levelLabel`)} value={filters.level} onChange={v => set('level', v as PartnerFilters['level'])}
            options={[{ value: 'any', label: t(`${P}.anyLevel`) }, ...LEVELS.map(l => ({ value: l, label: t(`aiShowcase.common.level.${l}`) }))]} />
          <Select label={t(`${P}.envLabel`)} value={filters.environment} onChange={v => set('environment', v as PartnerFilters['environment'])} className="col-span-2"
            options={[{ value: 'any', label: t(`${P}.anyEnv`) }, ...ENVIRONMENTS.map(e => ({ value: e, label: t(`${P}.env.${e}`) }))]} />
        </div>
      </Section>

      <Section title={t(`${P}.matches`, { n: matches.length })}>
        {matches.length === 0 ? (
          <p className="py-4 text-[14px] text-ink-500">{t(`${P}.nobody`)}</p>
        ) : (
          <ul className="divide-y divide-ink-100">
            {matches.map(m => (
              <li key={m.profile.id}>
                <button type="button" onClick={() => setOpen(m.profile.id)}
                  className="w-full text-start py-3 flex items-start gap-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand rounded-input">
                  <Initials name={L(m.profile.name)} size={44} />
                  <span className="flex-1 min-w-0">
                    <span className="flex items-center gap-2">
                      <span className="text-h3 text-ink-900">{L(m.profile.name)}</span>
                      {stateOf(m.profile.id) === 'requested' && <span className="text-[11px] font-semibold text-success">{t(`${P}.inviteSentShort`)}</span>}
                      {stateOf(m.profile.id) === 'interested' && <Heart size={13} className="text-brand" aria-label={t(`${P}.interested`)} />}
                    </span>
                    <span className="block text-caption text-ink-500">
                      {list(m.profile.activities.map(a => t(`${P}.activity.${a}`)))} · {t(`aiShowcase.common.level.${m.profile.level}`)} · {t(`${P}.area.${m.profile.area}`)}
                    </span>
                    <span className="block text-[13px] text-ink-700 mt-1">{words(m, m.parts[0])}{m.sharedTimes.length ? ` · ${L(m.sharedTimes[0])}` : ''}</span>
                  </span>
                  <span className="text-end shrink-0">
                    <span className="block text-num-m text-ink-900 tabular-nums">{m.score}</span>
                    <span className="block text-[11px] text-ink-500">{t('aiShowcase.common.of100')}</span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
        )}
        <Note>{t(`${P}.privacy`)}</Note>
      </Section>
    </div>
  )
}

function Profile({ m, state, onState, onBack }: { m: PartnerMatch; state: ConnectionState; onState: (s: ConnectionState) => void; onBack: () => void }) {
  const { t } = useTranslation()
  const L = useL()
  const list = useList()
  const words = usePartWords()
  const p = m.profile
  const P = 'aiShowcase.partners'
  return (
    <div className="fl-fade-in">
      <button type="button" onClick={onBack} className="inline-flex items-center gap-1.5 text-sm font-semibold text-brand mb-4">
        <ArrowLeft size={16} aria-hidden className="rtl-mirror" /> {t('aiShowcase.common.allMatches')}
      </button>
      <div className="flex items-center gap-3">
        <Initials name={L(p.name)} size={56} />
        <div className="min-w-0">
          <h3 className="text-h2 text-ink-900">{L(p.name)}</h3>
          <p className="text-caption text-ink-500">{t(`${P}.trainsAt`, { area: t(`${P}.area.${p.area}`), facility: L(p.facility) })}</p>
        </div>
        <p className="ms-auto text-end"><span className="block text-num-l text-ink-900 tabular-nums">{m.score}</span><span className="text-[11px] text-ink-500">{t('aiShowcase.common.match')}</span></p>
      </div>
      <p className="text-[14px] text-ink-700 mt-3">{L(p.bio)}</p>
      <p className="text-caption text-ink-500 mt-2">{p.interests.map(L).join(' · ')}</p>

      <Section title={t(`${P}.compatibility`)} className="mt-5">
        <div className="space-y-3">
          {m.parts.map(x => (
            <div key={x.key}>
              <Meter label={t(`${P}.part.${x.key}`)} value={x.points / x.max} right={`${x.points} / ${x.max}`} tone={x.points === 0 ? 'muted' : 'brand'} />
              <p className="text-caption text-ink-500 mt-1">{words(m, x)}</p>
            </div>
          ))}
        </div>
      </Section>

      <Section title={t(`${P}.together`)}>
        {m.sharedTimes.length ? (
          <ul className="space-y-1.5">{m.sharedTimes.map(x => <li key={x.en} className="text-[14px] text-ink-900 font-semibold">{L(x)}</li>)}</ul>
        ) : <p className="text-[14px] text-ink-500">{t(`${P}.usuallyFree`, { times: list(Object.values(p.times).map(x => L(x!))) })}</p>}
      </Section>

      <div className="mt-6">
        {state === 'requested' ? (
          <div className="rounded-card border p-4">
            <p className="flex items-center gap-1.5 text-[15px] font-semibold text-success"><Check size={17} aria-hidden /> {t(`${P}.inviteSent`)}</p>
            <p className="text-caption text-ink-500 mt-1">{t(`${P}.previewOnly`, { name: L(p.name).split(' ')[0] })}</p>
            <button type="button" onClick={() => onState('interested')} className="mt-2 text-sm font-semibold text-ink-500">{t(`${P}.withdraw`)}</button>
          </div>
        ) : (
          <div className="flex flex-wrap gap-2">
            <Button size="sm" onClick={() => onState('requested')}>{t(`${P}.sendInvite`)}</Button>
            <Button size="sm" variant="outline" onClick={() => onState(state === 'interested' ? 'none' : 'interested')}>
              <span className="inline-flex items-center gap-1.5"><Heart size={15} aria-hidden className={state === 'interested' ? 'fill-current' : ''} />
                {state === 'interested' ? t(`${P}.interested`) : t(`${P}.markInterested`)}</span>
            </Button>
          </div>
        )}
      </div>
    </div>
  )
}
