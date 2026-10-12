/**
 * FitLink AI — the registry future capabilities plug into.
 *
 * Every entry is PLANNED: none has an implementation, so none is offered in
 * the chat and none can run. Connecting one later means giving it an
 * `execute` handler and moving its status to 'connected' — the chat, the
 * message list and the composer do not change.
 *
 * Frontend context passed to `execute` is a hint, never authorization: the
 * backend behind each handler must check the caller's own permissions before
 * it reads private data or acts.
 */
import type { AiEntity } from './entities'
import type { AiContext } from './context'
import type { AssistantPart } from './conversation'

/** Where a capability is in its life. Only 'connected' may run. */
export type CapabilityStatus = 'planned' | 'available' | 'connected'

/** One run of a connected capability. */
export type CapabilityRunState = 'executing' | 'succeeded' | 'failed'

/** What a capability hands back — the structured parts the chat renders. */
export type CapabilityOutput = 'text' | 'recommendations' | 'workout-plan' | 'gym-results' | 'actions' | 'confirmation'

export interface CapabilityInput {
  name: string
  kind: 'text' | 'location' | 'record-id' | 'media' | 'voice' | 'date-range'
  required: boolean
}

export interface AiCapability {
  /** Stable — stored with runs and used by the backend later. Never rename. */
  id: string
  name: string
  description: string
  entity: AiEntity
  status: CapabilityStatus
  inputs: CapabilityInput[]
  output: CapabilityOutput[]
  /** What the backend must confirm the caller may do, e.g. 'client:read-own-progress'. */
  permissions: string[]
  execute?: (input: Record<string, unknown>, context: AiContext, signal: AbortSignal) => Promise<AssistantPart[]>
}

function planned(
  id: string, entity: AiEntity, name: string, description: string,
  inputs: CapabilityInput[], output: CapabilityOutput[], permissions: string[],
): AiCapability {
  return { id, entity, name, description, status: 'planned', inputs, output, permissions }
}

const text = (name: string, required = true): CapabilityInput => ({ name, kind: 'text', required })

export const AI_CAPABILITIES: readonly AiCapability[] = [
  // Client
  planned('client.equipment-swap', 'client', 'AI Gym Equipment Swap & Crowded-Gym Router',
    'Suggests an alternative exercise or a quieter gym when equipment is taken.',
    [text('exercise'), { name: 'location', kind: 'location', required: false }],
    ['recommendations', 'gym-results', 'actions'], ['client:read-own-plan', 'gyms:read-public']),
  planned('client.rest-day-concierge', 'client', 'Contextual Rest-Day AI Concierge',
    'Plans a rest day around recent training and recovery.',
    [{ name: 'range', kind: 'date-range', required: false }],
    ['text', 'recommendations'], ['client:read-own-progress', 'client:read-own-health']),
  planned('client.progress-vault', 'client', 'Cross-Gym Progress Retention Vault',
    'Keeps a client\'s progress continuous across gyms and coaches.',
    [], ['text', 'actions'], ['client:read-own-progress']),
  planned('client.vibe-match', 'client', 'AI Gym Vibe & Demographic Matching',
    'Matches a client to gyms whose atmosphere fits them.',
    [text('preferences', false), { name: 'location', kind: 'location', required: false }],
    ['gym-results'], ['gyms:read-public']),
  planned('client.cross-pass-optimizer', 'client', 'AI Multi-Gym Cross-Pass Optimizer',
    'Finds the best mix of passes and memberships across gyms.',
    [{ name: 'location', kind: 'location', required: false }],
    ['recommendations', 'actions'], ['client:read-own-memberships', 'gyms:read-public']),
  planned('client.social-stacking', 'client', 'Real-Time Cross-App Social Stacking',
    'Brings activity from connected fitness apps into one view.',
    [], ['text'], ['client:read-own-connections']),
  // Coach
  planned('coach.voice-to-plan', 'coach', 'Voice-to-Plan Instant AI Logger',
    'Turns a spoken note into a structured workout plan draft.',
    [{ name: 'note', kind: 'voice', required: true }, { name: 'clientId', kind: 'record-id', required: false }],
    ['workout-plan', 'confirmation'], ['coach:write-own-plans', 'coach:read-linked-client']),
  planned('coach.churn-detector', 'coach', 'Coach Client Churn & Friction Detector',
    'Flags clients who may be about to drop off.',
    [], ['recommendations', 'actions'], ['coach:read-linked-clients']),
  planned('coach.form-auditor', 'coach', 'Automated Client Video Form Auditor',
    'Reviews a client\'s exercise video for form issues.',
    [{ name: 'video', kind: 'media', required: true }, { name: 'clientId', kind: 'record-id', required: true }],
    ['text', 'recommendations'], ['coach:read-linked-client']),
  planned('coach.style-clone', 'coach', 'Coaching Style Trait AI Clone',
    'Drafts replies and plans in the coach\'s own style.',
    [text('request')], ['text', 'confirmation'], ['coach:read-own-content']),
  // Gym
  planned('gym.demand-predictor', 'gym', 'Local Event & Weather Demand Predictor',
    'Forecasts busy periods from local events and weather.',
    [{ name: 'range', kind: 'date-range', required: false }], ['text', 'recommendations'], ['gym:read-own-schedule']),
  planned('gym.maintenance-predictor', 'gym', 'AI Gym Maintenance & Equipment Lifespan Predictor',
    'Estimates when equipment needs service or replacement.',
    [], ['recommendations', 'actions'], ['gym:read-own-equipment']),
  planned('gym.pricing-radar', 'gym', 'Local Competitor & Dynamic Pricing Radar',
    'Compares the gym\'s pricing with nearby gyms.',
    [], ['text', 'recommendations'], ['gym:read-own-pricing', 'gyms:read-public']),
  planned('gym.traffic-analytics', 'gym', 'Computer Vision Spatial & Traffic Analytics',
    'Shows how members move through and use the space.',
    [{ name: 'range', kind: 'date-range', required: false }], ['text'], ['gym:read-own-analytics']),
]

export function capabilitiesFor(entity: AiEntity): AiCapability[] {
  return AI_CAPABILITIES.filter(c => c.entity === entity)
}

/** A capability may run only once it is connected AND has a handler. */
export function isOperational(c: AiCapability): boolean {
  return c.status === 'connected' && typeof c.execute === 'function'
}
