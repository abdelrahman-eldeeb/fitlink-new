/**
 * FitLink AI, phase 1 (frontend only): entity selection, the capability
 * registry, and the conversation store with its honest placeholder.
 *
 *   npm test
 */
import { test, describe, beforeEach } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import { AI_ENTITIES, entityForRole, showsCompanion } from '../../src/lib/ai/entities.ts'
import { AI_CAPABILITIES, capabilitiesFor, isOperational } from '../../src/lib/ai/capabilities.ts'
import { buildAiContext } from '../../src/lib/ai/context.ts'
import { conversation, placeholderHandler, type ConversationHandler } from '../../src/lib/ai/conversation.ts'

const ctx = buildAiContext('client', '/client/home')

describe('entity', () => {
  test('comes from the signed-in role; admin has none', () => {
    assert.equal(entityForRole('CLIENT'), 'client')
    assert.equal(entityForRole('COACH'), 'coach')
    assert.equal(entityForRole('GYM_MANAGER'), 'gym')
    assert.equal(entityForRole('ADMIN'), null)
    assert.equal(entityForRole(null), null)
  })

  test('companion shows only on the role\'s own home page', () => {
    assert.equal(showsCompanion('CLIENT', '/client/home'), 'client')
    assert.equal(showsCompanion('COACH', '/coach/home'), 'coach')
    assert.equal(showsCompanion('GYM_MANAGER', '/gym/home'), 'gym')
    assert.equal(showsCompanion('CLIENT', '/client/explore'), null)
    // A role never gets another role's configuration, whatever the path.
    assert.equal(showsCompanion('CLIENT', '/coach/home'), null)
    assert.equal(showsCompanion('COACH', '/gym/home'), null)
    assert.equal(showsCompanion('ADMIN', '/admin/home'), null)
  })

  test('each entity has a welcome line and five suggestions of its own', () => {
    for (const cfg of Object.values(AI_ENTITIES)) {
      assert.equal(cfg.suggestionKeys.length, 5)
      assert.ok(cfg.welcomeKey.startsWith(`ai.${cfg.entity}.`))
      assert.ok(cfg.suggestionKeys.every(k => k.startsWith(`ai.${cfg.entity}.suggest.`)))
    }
  })

  test('every configured string exists in English and Arabic', () => {
    for (const lang of ['en', 'ar']) {
      const dict = JSON.parse(readFileSync(new URL(`../../src/locales/${lang}/translation.json`, import.meta.url), 'utf8'))
      const get = (key: string) => key.split('.').reduce((o: any, k) => o?.[k], dict)
      const keys = [
        ...Object.values(AI_ENTITIES).flatMap(c => [c.welcomeKey, ...c.suggestionKeys]),
        'ai.notConnected', 'ai.error', 'ai.name', 'ai.tagline', 'ai.greeting.title', 'ai.greeting.body',
      ]
      for (const k of keys) assert.equal(typeof get(k), 'string', `${lang}: ${k}`)
    }
  })
})

describe('capability registry', () => {
  test('holds the 14 planned capabilities, none operational', () => {
    assert.equal(AI_CAPABILITIES.length, 14)
    assert.equal(new Set(AI_CAPABILITIES.map(c => c.id)).size, 14)
    assert.equal(capabilitiesFor('client').length, 6)
    assert.equal(capabilitiesFor('coach').length, 4)
    assert.equal(capabilitiesFor('gym').length, 4)
    assert.ok(AI_CAPABILITIES.every(c => c.status === 'planned' && !c.execute && !isOperational(c)))
    assert.ok(AI_CAPABILITIES.every(c => c.permissions.length > 0))
  })

  test('only connected + a handler counts as operational', () => {
    const c = { ...capabilitiesFor('gym')[0] }
    assert.equal(isOperational({ ...c, status: 'connected' }), false)
    assert.equal(isOperational({ ...c, status: 'connected', execute: async () => [] }), true)
    assert.equal(isOperational({ ...c, status: 'available', execute: async () => [] }), false)
  })
})

describe('context', () => {
  test('carries entity, route and screen only', () => {
    assert.deepEqual(buildAiContext('coach', '/coach/home'), { entity: 'coach', route: '/coach/home', screen: 'home' })
  })
})

describe('conversation', () => {
  let n = 0
  beforeEach(() => { n += 1; conversation.useOwner(`u${n}:client`) })

  test('rejects an empty message', async () => {
    assert.equal(await conversation.send('   \n', ctx), false)
    assert.equal(conversation.get().messages.length, 0)
  })

  test('placeholder answers honestly, with no network request', async () => {
    const realFetch = globalThis.fetch
    let fetched = false
    globalThis.fetch = (async () => { fetched = true; throw new Error('no') }) as typeof fetch
    try {
      assert.equal(await conversation.send('  find me a gym  ', ctx), true)
    } finally {
      globalThis.fetch = realFetch
    }
    const [user, reply] = conversation.get().messages
    assert.equal(user.role, 'user')
    assert.equal(user.text, 'find me a gym')
    assert.equal(reply.role, 'assistant')
    assert.deepEqual(reply.parts, [{ kind: 'notice', key: 'ai.notConnected', tone: 'info' }])
    assert.equal(conversation.get().busy, false)
    assert.equal(conversation.get().draft, '')
    assert.equal(fetched, false)
    assert.deepEqual(await placeholderHandler({ text: 'x', history: [], context: ctx, signal: new AbortController().signal }),
      [{ kind: 'notice', key: 'ai.notConnected', tone: 'info' }])
  })

  test('keeps going: many messages stay in order', async () => {
    for (let i = 0; i < 30; i++) await conversation.send(`m${i}`, ctx)
    const msgs = conversation.get().messages
    assert.equal(msgs.length, 60)
    assert.equal(msgs[58].text, 'm29')
    assert.equal(new Set(msgs.map(m => m.id)).size, 60)
  })

  test('a second message while one is pending is refused', async () => {
    let release!: () => void
    const slow: ConversationHandler = () => new Promise(r => { release = () => r([{ kind: 'text', text: 'ok' }]) })
    const first = conversation.send('one', ctx, slow)
    assert.equal(conversation.get().busy, true)
    assert.equal(await conversation.send('two', ctx, slow), false)
    release()
    await first
    assert.equal(conversation.get().messages.length, 2)
  })

  test('a failing handler becomes an error notice, not a crash', async () => {
    await conversation.send('hi', ctx, async () => { throw new Error('down') })
    const reply = conversation.get().messages[1]
    assert.equal(reply.role, 'system')
    assert.deepEqual(reply.parts, [{ kind: 'notice', key: 'ai.error', tone: 'error' }])
    assert.equal(conversation.get().busy, false)
  })

  test('another account never sees the conversation, nor a late reply', async () => {
    await conversation.send('mine', ctx)
    conversation.setDraft('unsent')
    let release!: () => void
    const pending = conversation.send('late', ctx, () => new Promise(r => { release = () => r([{ kind: 'text', text: 'x' }]) }))
    conversation.useOwner('someone-else:coach')
    release()
    await pending
    assert.deepEqual(conversation.get().messages, [])
    assert.equal(conversation.get().draft, '')
    assert.equal(conversation.get().busy, false)
  })

  test('the same owner keeps its conversation and mode; start over clears messages only', async () => {
    await conversation.send('a', ctx)
    conversation.setMode('full')
    conversation.useOwner(conversation.get().owner!)
    assert.equal(conversation.get().messages.length, 2)
    conversation.reset()
    assert.equal(conversation.get().messages.length, 0)
    assert.equal(conversation.get().mode, 'full')
  })
})
