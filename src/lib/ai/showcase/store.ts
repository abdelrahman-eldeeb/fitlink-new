/**
 * FitLink AI showcase — where the chat is (conversation, overview, directory,
 * a feature), whether presentation mode is on, and each preview's own state.
 *
 * In memory only, like the conversation: leaving a preview for the directory
 * and coming back finds it as it was; "Reset" on a preview, or another
 * account signing in, starts it over. Nothing here is ever sent anywhere.
 */
import type { FeatureId } from './registry'
import type { AiEntity } from '../entities'

export type ShowcaseScreen =
  | { screen: 'chat' }
  | { screen: 'overview' }
  | { screen: 'directory'; category: AiEntity | null }
  | { screen: 'feature'; id: FeatureId }

export interface ShowcaseState {
  owner: string | null
  view: ShowcaseScreen
  presenting: boolean
  /** Bumped by a reset so the preview remounts with its starting state. */
  versions: Partial<Record<FeatureId, number>>
}

let state: ShowcaseState = { owner: null, view: { screen: 'chat' }, presenting: false, versions: {} }
const listeners = new Set<() => void>()
/** `${featureId}:${key}` → value. */
const demo = new Map<string, unknown>()

function set(patch: Partial<ShowcaseState>) {
  state = { ...state, ...patch }
  listeners.forEach(l => l())
}

export const showcase = {
  get: () => state,
  subscribe(listener: () => void) {
    listeners.add(listener)
    return () => { listeners.delete(listener) }
  },

  /** A different account or role starts from the conversation with fresh previews. */
  useOwner(owner: string) {
    if (state.owner === owner) return
    demo.clear()
    state = { owner, view: { screen: 'chat' }, presenting: false, versions: {} }
    listeners.forEach(l => l())
  },

  go: (view: ShowcaseScreen) => set({ view }),
  /** Presentation starts at the overview; leaving it returns to the conversation. */
  startPresentation: () => set({ presenting: true, view: { screen: 'overview' } }),
  exitPresentation: () => set({ presenting: false, view: { screen: 'chat' } }),

  reset(id: FeatureId) {
    for (const key of [...demo.keys()]) if (key.startsWith(`${id}:`)) demo.delete(key)
    set({ versions: { ...state.versions, [id]: (state.versions[id] ?? 0) + 1 } })
  },

  read<T>(id: FeatureId, key: string): T | undefined {
    return demo.get(`${id}:${key}`) as T | undefined
  },
  write<T>(id: FeatureId, key: string, value: T) {
    demo.set(`${id}:${key}`, value)
  },
}
