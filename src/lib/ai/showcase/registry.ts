/**
 * FitLink AI showcase — the 14 planned features as interactive previews.
 *
 * Each entry here is the front end of a capability in `../capabilities.ts`
 * (same id). The capability stays PLANNED: the preview runs on the demo data
 * and deterministic rules in this folder, never on a model or a backend.
 * Replacing a feature's demo source with a real one later leaves its screen
 * as it is.
 */
import type { AiEntity } from '../entities'

export type FeatureId =
  | 'client.equipment-swap'
  | 'client.rest-day-concierge'
  | 'client.progress-vault'
  | 'client.vibe-match'
  | 'client.cross-pass-optimizer'
  | 'client.social-stacking'
  | 'coach.voice-to-plan'
  | 'coach.churn-detector'
  | 'coach.form-auditor'
  | 'coach.style-clone'
  | 'gym.demand-predictor'
  | 'gym.maintenance-predictor'
  | 'gym.pricing-radar'
  | 'gym.traffic-analytics'

export interface ShowcaseFeature {
  id: FeatureId
  category: AiEntity
  /** `aiShowcase.features.<key>.title` / `.summary` in translation.json. */
  key: string
  /** Benefits from the full-screen chat; presentation mode opens it full screen. */
  wide: boolean
}

export const SHOWCASE_FEATURES: readonly ShowcaseFeature[] = [
  { id: 'client.equipment-swap', category: 'client', wide: false, key: 'equipmentSwap' },
  { id: 'client.rest-day-concierge', category: 'client', wide: false, key: 'restDay' },
  { id: 'client.progress-vault', category: 'client', wide: true, key: 'vault' },
  { id: 'client.vibe-match', category: 'client', wide: false, key: 'vibe' },
  { id: 'client.cross-pass-optimizer', category: 'client', wide: true, key: 'crossPass' },
  { id: 'client.social-stacking', category: 'client', wide: false, key: 'partners' },
  { id: 'coach.voice-to-plan', category: 'coach', wide: false, key: 'voice' },
  { id: 'coach.churn-detector', category: 'coach', wide: false, key: 'engagement' },
  { id: 'coach.form-auditor', category: 'coach', wide: false, key: 'video' },
  { id: 'coach.style-clone', category: 'coach', wide: false, key: 'style' },
  { id: 'gym.demand-predictor', category: 'gym', wide: true, key: 'demand' },
  { id: 'gym.maintenance-predictor', category: 'gym', wide: false, key: 'care' },
  { id: 'gym.pricing-radar', category: 'gym', wide: false, key: 'pricing' },
  { id: 'gym.traffic-analytics', category: 'gym', wide: true, key: 'floor' },
]

export const CATEGORY_ORDER: readonly AiEntity[] = ['client', 'coach', 'gym']

/** The viewer's own category first; all three are always reachable. */
export function categoriesFor(entity: AiEntity): AiEntity[] {
  return [entity, ...CATEGORY_ORDER.filter(c => c !== entity)]
}

export function featuresIn(category: AiEntity): ShowcaseFeature[] {
  return SHOWCASE_FEATURES.filter(f => f.category === category)
}

export function featureById(id: FeatureId): ShowcaseFeature {
  const f = SHOWCASE_FEATURES.find(x => x.id === id)
  if (!f) throw new Error(`Unknown showcase feature ${id}`)
  return f
}

/** Presentation order: client, coach, gym. Wraps at neither end. */
export function neighbours(id: FeatureId): { prev: FeatureId | null; next: FeatureId | null; index: number; total: number } {
  const order = CATEGORY_ORDER.flatMap(c => featuresIn(c).map(f => f.id))
  const index = order.indexOf(id)
  return {
    prev: index > 0 ? order[index - 1] : null,
    next: index >= 0 && index < order.length - 1 ? order[index + 1] : null,
    index,
    total: order.length,
  }
}
