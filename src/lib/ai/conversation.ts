/**
 * FitLink AI — the conversation: message model, the one handler seam, and an
 * in-memory store.
 *
 * Phase 1 (frontend only): the active handler is `placeholderHandler`, which
 * answers honestly that AI is not connected. It makes no request and invents
 * nothing. Connecting real AI later = `setConversationHandler(realHandler)`;
 * the store, the message list and the composer stay as they are.
 *
 * Kept in memory only (no localStorage, no backend): a conversation lasts as
 * long as the app is open, and is dropped when a different account or role
 * signs in.
 */
import type { AiContext } from './context'

/** Structured pieces an assistant reply is made of. The chat renders each kind. */
export type AssistantPart =
  | { kind: 'text'; text: string }
  /** A fixed, localised line (`t(key)`), so it follows the app language. */
  | { kind: 'notice'; key: string; tone: 'info' | 'error' }
  /** Links to existing FitLink screens. */
  | { kind: 'actions'; actions: { label: string; to: string }[] }
  | { kind: 'recommendations'; items: { title: string; detail?: string; to?: string }[] }
  | { kind: 'workout-plan'; title: string; exercises: { name: string; sets?: number; reps?: string }[] }
  /** Asks before a capability acts. `actionId` is answered by the capability. */
  | { kind: 'confirm'; text: string; actionId: string; confirmLabel: string }

export interface ChatMessage {
  id: string
  role: 'user' | 'assistant' | 'system'
  /** The user's own words. */
  text?: string
  /** An assistant or system reply. */
  parts?: AssistantPart[]
  at: number
}

export interface ConversationRequest {
  text: string
  history: ChatMessage[]
  context: AiContext
  signal: AbortSignal
}

export type ConversationHandler = (req: ConversationRequest) => Promise<AssistantPart[]>

/** Phase 1: no AI behind the chat, and it says so. */
export const placeholderHandler: ConversationHandler = async () =>
  [{ kind: 'notice', key: 'ai.notConnected', tone: 'info' }]

let activeHandler: ConversationHandler = placeholderHandler
/** True once a real handler is plugged in — the header shows "connected" only then. */
let connected = false

export function setConversationHandler(handler: ConversationHandler) {
  activeHandler = handler
  connected = handler !== placeholderHandler
  emit()
}

export type ChatMode = 'compact' | 'full'

export interface ConversationState {
  /** `${userId}:${entity}` — whose conversation this is. */
  owner: string | null
  messages: ChatMessage[]
  draft: string
  /** A request is in flight (never set for the instant placeholder answer's sake alone). */
  busy: boolean
  mode: ChatMode
  connected: boolean
}

const initial = (owner: string | null): ConversationState =>
  ({ owner, messages: [], draft: '', busy: false, mode: 'compact', connected })

let state: ConversationState = initial(null)
const listeners = new Set<() => void>()
let seq = 0
let inFlight: AbortController | null = null

function emit() {
  state = { ...state, connected }
  listeners.forEach(l => l())
}

function set(patch: Partial<ConversationState>) {
  state = { ...state, ...patch }
  emit()
}

function message(role: ChatMessage['role'], body: Pick<ChatMessage, 'text' | 'parts'>): ChatMessage {
  seq += 1
  return { id: `m${seq}`, role, ...body, at: Date.now() }
}

export const conversation = {
  get: () => state,
  subscribe(listener: () => void) {
    listeners.add(listener)
    return () => { listeners.delete(listener) }
  },

  /** Switches to `owner`'s conversation; another user's or role's is dropped. */
  useOwner(owner: string) {
    if (state.owner === owner) return
    inFlight?.abort()
    inFlight = null
    state = initial(owner)
    emit()
  },

  setDraft: (draft: string) => set({ draft }),
  setMode: (mode: ChatMode) => set({ mode }),

  /** "Start over": the user explicitly clears the conversation. */
  reset() {
    inFlight?.abort()
    inFlight = null
    state = { ...initial(state.owner), mode: state.mode }
    emit()
  },

  /**
   * Adds the user's message and asks the active handler. Returns false for an
   * empty message or while a reply is still pending.
   */
  async send(raw: string, context: AiContext, handler: ConversationHandler = activeHandler): Promise<boolean> {
    const text = raw.trim()
    if (!text || state.busy) return false
    const owner = state.owner
    const history = state.messages
    set({ messages: [...history, message('user', { text })], draft: '', busy: true })

    const controller = new AbortController()
    inFlight = controller
    let parts: AssistantPart[]
    let role: ChatMessage['role'] = 'assistant'
    try {
      parts = await handler({ text, history, context, signal: controller.signal })
    } catch {
      parts = [{ kind: 'notice', key: 'ai.error', tone: 'error' }]
      role = 'system'
    }
    // Signed out, switched account, or "Start over" while waiting: drop it.
    if (controller.signal.aborted || state.owner !== owner) return true
    inFlight = null
    set({ messages: [...state.messages, message(role, { parts })], busy: false })
    return true
  },
}
