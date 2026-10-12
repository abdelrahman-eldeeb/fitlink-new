/**
 * FitLink AI — who the assistant is talking to, and what it opens with.
 *
 * Static frontend configuration only: the welcome line and the suggestion
 * chips are i18n keys (`ai.<entity>.*`), never results. Nothing here calls a
 * model or a tool.
 */
import type { UserRole } from '../../types'

export type AiEntity = 'client' | 'coach' | 'gym'

export interface AiEntityConfig {
  entity: AiEntity
  /** The home page the floating companion lives on. */
  homePath: string
  /** `ai.<entity>.welcome` */
  welcomeKey: string
  /** `ai.<entity>.suggest.<id>` — sent as the user's own message when tapped. */
  suggestionKeys: string[]
}

function config(entity: AiEntity, home: string, suggestions: string[]): AiEntityConfig {
  return {
    entity,
    homePath: home,
    welcomeKey: `ai.${entity}.welcome`,
    suggestionKeys: suggestions.map(s => `ai.${entity}.suggest.${s}`),
  }
}

export const AI_ENTITIES: Record<AiEntity, AiEntityConfig> = {
  client: config('client', '/client/home', ['findGym', 'findCoach', 'workout', 'nutrition', 'alternative']),
  coach: config('coach', '/coach/home', ['clients', 'workoutPlan', 'progress', 'draftReply', 'engagement']),
  gym: config('gym', '/gym/home', ['operations', 'equipment', 'classDemand', 'memberships', 'maintenance']),
}

/**
 * The signed-in role decides the entity — not the component's caller — so a
 * client can never be shown the coach's or the gym's configuration. Admin has
 * no companion.
 */
export function entityForRole(role: UserRole | null | undefined): AiEntity | null {
  switch (role) {
    case 'CLIENT': return 'client'
    case 'COACH': return 'coach'
    case 'GYM_MANAGER': return 'gym'
    default: return null
  }
}

/** The companion shows only on the signed-in role's own home page. */
export function showsCompanion(role: UserRole | null | undefined, pathname: string): AiEntity | null {
  const entity = entityForRole(role)
  return entity && AI_ENTITIES[entity].homePath === pathname ? entity : null
}
