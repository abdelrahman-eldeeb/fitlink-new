/**
 * FitLink AI — what the screen tells a future AI request about where the user
 * is. Identifiers and names of screens only, never private records: the
 * backend loads anything it needs itself, after checking the caller may see it.
 * This object is a hint, never authorization.
 */
import type { AiEntity } from './entities'

export interface AiContext {
  entity: AiEntity
  route: string
  /** A screen name, e.g. 'home'. */
  screen: string
  /** Set by screens that show one record (a coach's profile, a client). */
  subject?: { kind: 'coach' | 'gym' | 'client' | 'booking' | 'equipment'; id: number }
  workflow?: string
}

export function buildAiContext(entity: AiEntity, pathname: string, extra: Partial<Omit<AiContext, 'entity' | 'route'>> = {}): AiContext {
  const segments = pathname.split('/').filter(Boolean)
  return { entity, route: pathname, screen: extra.screen ?? segments[1] ?? 'home', ...extra }
}
