import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { ArrowLeft, ArrowRight, ChevronRight, MessageCircle, Presentation, RotateCcw } from 'lucide-react'
import { Button } from '../../Button'
import { Segmented } from '../../Segmented'
import { conversation } from '../../../lib/ai/conversation'
import type { AiEntity } from '../../../lib/ai/entities'
import { categoriesFor, featureById, featuresIn, neighbours, type FeatureId } from '../../../lib/ai/showcase/registry'
import { showcase } from '../../../lib/ai/showcase/store'
import { Tag, useShowcase } from './kit'
import { EquipmentSwap } from './features/EquipmentSwap'
import { RestDayConcierge } from './features/RestDayConcierge'
import { ProgressVault } from './features/ProgressVault'
import { VibeMatch } from './features/VibeMatch'
import { CrossPassPlanner } from './features/CrossPassPlanner'
import { WorkoutPartners } from './features/WorkoutPartners'
import { VoiceToPlan } from './features/VoiceToPlan'
import { ClientEngagement } from './features/ClientEngagement'
import { VideoFormReview } from './features/VideoFormReview'
import { StyleDrafts } from './features/StyleDrafts'
import { DemandForecast } from './features/DemandForecast'
import { EquipmentCare } from './features/EquipmentCare'
import { PricingRadar } from './features/PricingRadar'
import { FloorAnalytics } from './features/FloorAnalytics'

const SCREENS: Record<FeatureId, () => JSX.Element> = {
  'client.equipment-swap': EquipmentSwap,
  'client.rest-day-concierge': RestDayConcierge,
  'client.progress-vault': ProgressVault,
  'client.vibe-match': VibeMatch,
  'client.cross-pass-optimizer': CrossPassPlanner,
  'client.social-stacking': WorkoutPartners,
  'coach.voice-to-plan': VoiceToPlan,
  'coach.churn-detector': ClientEngagement,
  'coach.form-auditor': VideoFormReview,
  'coach.style-clone': StyleDrafts,
  'gym.demand-predictor': DemandForecast,
  'gym.maintenance-predictor': EquipmentCare,
  'gym.pricing-radar': PricingRadar,
  'gym.traffic-analytics': FloorAnalytics,
}

/**
 * The FitLink AI showcase inside the existing chat panel: an overview (the
 * presentation's opening), a directory by category, and the 14 previews.
 * Follows the app language and direction; every number in it is demo data.
 */
export function Showcase({ entity }: { entity: AiEntity }) {
  const { t } = useTranslation()
  const s = useShowcase()
  const scrollRef = useRef<HTMLDivElement>(null)
  const viewKey = s.view.screen === 'feature' ? s.view.id : s.view.screen

  // Each screen starts at its top.
  useEffect(() => { scrollRef.current?.scrollTo({ top: 0 }) }, [viewKey])

  // Presentation opens wide previews full screen; the user can still restore.
  useEffect(() => {
    if (s.presenting && s.view.screen === 'feature' && featureById(s.view.id).wide) conversation.setMode('full')
  }, [s.presenting, viewKey])

  return (
    <div className="flex-1 min-h-0 flex flex-col">
      {s.presenting && (
        <div className="flex items-center justify-between gap-2 px-4 py-1.5 border-b bg-surface-tint-1">
          <span className="flex items-center gap-1.5 text-caption text-brand font-semibold">
            <Presentation size={14} aria-hidden /> {t('aiShowcase.shell.presentationMode')}
          </span>
          <button type="button" onClick={() => { showcase.exitPresentation(); conversation.setMode('compact') }}
            className="text-caption font-semibold text-ink-700 px-2 py-1 rounded-input hover:bg-surface focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
            {t('aiShowcase.shell.exitPresentation')}
          </button>
        </div>
      )}
      {s.view.screen === 'feature'
        ? <FeatureFrame id={s.view.id} presenting={s.presenting} version={s.versions[s.view.id] ?? 0} scrollRef={scrollRef} />
        : (
          <div ref={scrollRef} className="flex-1 overflow-y-auto overscroll-contain">
            {s.view.screen === 'overview'
              ? <Overview entity={entity} presenting={s.presenting} />
              : <Directory entity={entity} category={s.view.screen === 'directory' ? s.view.category : null} presenting={s.presenting} />}
          </div>
        )}
    </div>
  )
}

function Overview({ entity, presenting }: { entity: AiEntity; presenting: boolean }) {
  const { t } = useTranslation()
  const order = categoriesFor(entity)
  return (
    <div className="px-5 py-6 fl-fade-in">
      <div className="flex items-center gap-2">
        <Tag tone="brand">{t('aiShowcase.common.interactivePreview')}</Tag><Tag>{t('aiShowcase.common.demoData')}</Tag>
      </div>
      <h2 className="text-h1 text-ink-900 mt-3">FitLink AI</h2>
      <p className="text-body text-ink-700 mt-2 max-w-[52ch]">{t('aiShowcase.shell.intro')}</p>
      <div className="mt-6 divide-y divide-ink-100 border-y border-ink-100">
        {order.map(cat => (
          <button key={cat} type="button" onClick={() => showcase.go({ screen: 'directory', category: cat })}
            className="w-full text-start py-4 flex gap-3 items-start group focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand rounded-input">
            <span className="flex-1 min-w-0">
              <span className="flex items-center gap-2">
                <span className="text-h3 text-ink-900">{t(`aiShowcase.shell.for.${cat}`)}</span>
                <span className="text-caption text-ink-500">{t('aiShowcase.shell.featureCount', { n: featuresIn(cat).length })}</span>
              </span>
              <span className="block text-[14px] text-ink-700 mt-1">{t(`aiShowcase.shell.value.${cat}`)}</span>
            </span>
            <ChevronRight size={18} className="shrink-0 mt-1 text-ink-500 group-hover:text-brand rtl-mirror" aria-hidden />
          </button>
        ))}
      </div>
      <p className="text-caption text-ink-500 mt-3">{t('aiShowcase.shell.notMeasured')}</p>
      <div className="mt-6 flex flex-wrap gap-2">
        <Button onClick={() => showcase.go({ screen: 'feature', id: featuresIn(order[0])[0].id })}>
          {t('aiShowcase.shell.startWith', { category: t(`aiShowcase.category.${order[0]}`) })}
        </Button>
        <Button variant="outline" onClick={() => showcase.go({ screen: 'directory', category: null })}>{t('aiShowcase.shell.allFeatures')}</Button>
      </div>
      {!presenting && (
        <button type="button" onClick={() => showcase.go({ screen: 'chat' })}
          className="mt-5 inline-flex items-center gap-1.5 text-sm font-semibold text-ink-500 hover:text-ink-900">
          <MessageCircle size={16} aria-hidden /> {t('ai.explore.backToChat')}
        </button>
      )}
    </div>
  )
}

function Directory({ entity, category, presenting }: { entity: AiEntity; category: AiEntity | null; presenting: boolean }) {
  const { t } = useTranslation()
  const order = categoriesFor(entity)
  const active = category ?? order[0]
  return (
    <div className="px-5 py-5 fl-fade-in">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-h2 text-ink-900">{t('ai.explore.open')}</h2>
          <p className="text-caption text-ink-500 mt-1">{t('aiShowcase.shell.directoryHint')}</p>
        </div>
        {!presenting && (
          <button type="button" onClick={() => { showcase.startPresentation(); conversation.setMode('full') }}
            className="shrink-0 inline-flex items-center gap-1.5 h-9 px-3 rounded-pill border border-border-brand-subtle text-[13px] font-semibold text-brand hover:bg-surface-tint-1">
            <Presentation size={15} aria-hidden /> {t('aiShowcase.shell.present')}
          </button>
        )}
      </div>
      <div className="mt-4">
        <Segmented value={active} onChange={v => showcase.go({ screen: 'directory', category: v as AiEntity })}
          options={order.map(c => ({ value: c, label: t(`aiShowcase.category.${c}`) }))} />
      </div>
      <ol className="mt-4 divide-y divide-ink-100">
        {featuresIn(active).map(f => (
          <li key={f.id}>
            <button type="button" onClick={() => showcase.go({ screen: 'feature', id: f.id })}
              className="w-full text-start py-3.5 flex items-center gap-3 group focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand rounded-input">
              <span className="w-7 shrink-0 text-num-m text-ink-300 tabular-nums">{neighbours(f.id).index + 1}</span>
              <span className="flex-1 min-w-0">
                <span className="block text-h3 text-ink-900">{t(`aiShowcase.features.${f.key}.title`)}</span>
                <span className="block text-[13px] text-ink-500 mt-0.5">{t(`aiShowcase.features.${f.key}.summary`)}</span>
              </span>
              <ChevronRight size={18} className="shrink-0 text-ink-500 group-hover:text-brand rtl-mirror" aria-hidden />
            </button>
          </li>
        ))}
      </ol>
      <div className="mt-5 flex items-center gap-4">
        <button type="button" onClick={() => showcase.go({ screen: 'overview' })}
          className="text-sm font-semibold text-brand">{t('aiShowcase.shell.overview')}</button>
        {!presenting && (
          <button type="button" onClick={() => showcase.go({ screen: 'chat' })}
            className="inline-flex items-center gap-1.5 text-sm font-semibold text-ink-500 hover:text-ink-900">
            <MessageCircle size={16} aria-hidden /> {t('ai.explore.backToChat')}
          </button>
        )}
      </div>
    </div>
  )
}

function FeatureFrame({ id, presenting, version, scrollRef }: {
  id: FeatureId
  presenting: boolean
  version: number
  scrollRef: React.RefObject<HTMLDivElement>
}) {
  const { t } = useTranslation()
  const f = featureById(id)
  const Screen = SCREENS[id]
  const nav = neighbours(id)
  return (
    <>
      <div className="flex items-center gap-1 ps-1 pe-2 py-1.5 border-b">
        <button type="button" aria-label={t('aiShowcase.shell.allFeatures')} title={t('aiShowcase.shell.allFeatures')}
          onClick={() => showcase.go({ screen: 'directory', category: f.category })}
          className="h-10 w-10 shrink-0 rounded-full flex items-center justify-center text-ink-700 hover:bg-[var(--color-page)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
          <ArrowLeft size={19} className="rtl-mirror" />
        </button>
        <div className="flex-1 min-w-0">
          <p className="text-caption text-ink-500 truncate">
            {t(`aiShowcase.category.${f.category}`)} · {t('aiShowcase.shell.position', { n: nav.index + 1, total: nav.total })}
          </p>
          <h2 className="text-h3 text-ink-900 truncate">{t(`aiShowcase.features.${f.key}.title`)}</h2>
        </div>
        <button type="button" onClick={() => showcase.reset(id)}
          className="shrink-0 inline-flex items-center gap-1.5 h-9 px-3 rounded-pill text-[13px] font-semibold text-ink-700 hover:bg-[var(--color-page)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
          <RotateCcw size={15} aria-hidden /> {t('aiShowcase.common.reset')}
        </button>
      </div>
      <div ref={scrollRef} className="flex-1 overflow-y-auto overscroll-contain">
        <div key={version} className="px-4 sm:px-5 py-4 fl-fade-in">
          <Screen />
        </div>
      </div>
      {presenting && (
        <div className="flex items-center justify-between gap-2 px-3 py-2 border-t">
          <Button variant="ghost" size="sm" disabled={!nav.prev}
            onClick={() => nav.prev && showcase.go({ screen: 'feature', id: nav.prev })}>
            <span className="inline-flex items-center gap-1"><ArrowLeft size={16} aria-hidden className="rtl-mirror" /> {t('aiShowcase.shell.previous')}</span>
          </Button>
          <span className="text-caption text-ink-500 tabular-nums"><bdi>{nav.index + 1} / {nav.total}</bdi></span>
          <Button size="sm" disabled={!nav.next}
            onClick={() => nav.next && showcase.go({ screen: 'feature', id: nav.next })}>
            <span className="inline-flex items-center gap-1">{t('aiShowcase.shell.next')} <ArrowRight size={16} aria-hidden className="rtl-mirror" /></span>
          </Button>
        </div>
      )}
    </>
  )
}
