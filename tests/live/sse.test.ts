/**
 * The live event stream's parser (src/lib/sse.ts), fed the way a network
 * delivers it: in arbitrary pieces.
 *
 *   npm test
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import { createSseParser } from '../../src/lib/sse.ts'

function collect() {
  const out: Array<[string, string]> = []
  return { out, feed: createSseParser((n, d) => out.push([n, d])) }
}

const STREAM = 'event:ready\ndata:{"ok":true}\n\n'
  + ':hb\n\n'
  + 'event:message\ndata:{"id":7,"content":"hi"}\n\n'
  + 'event:notification\ndata:{"refType":"CONVERSATION"}\n\n'

describe('SSE parser', () => {
  test('whole events, in order; heartbeats ignored', () => {
    const { out, feed } = collect()
    feed(STREAM)
    assert.deepEqual(out.map(e => e[0]), ['ready', 'message', 'notification'])
    assert.equal(JSON.parse(out[1][1]).content, 'hi')
  })

  test('split at every possible point gives the same events', () => {
    const { out: whole, feed: all } = collect()
    all(STREAM)
    for (let i = 1; i < STREAM.length; i++) {
      const { out, feed } = collect()
      feed(STREAM.slice(0, i))
      feed(STREAM.slice(i))
      assert.deepEqual(out, whole, `split at ${i}`)
    }
  })

  test('one character at a time, with \\r\\n line endings', () => {
    const { out, feed } = collect()
    for (const ch of STREAM.replace(/\n/g, '\r\n')) feed(ch)
    assert.deepEqual(out.map(e => e[0]), ['ready', 'message', 'notification'])
  })

  test('an unfinished event waits for its blank line', () => {
    const { out, feed } = collect()
    feed('event:message\ndata:{"id":1}\n')
    assert.equal(out.length, 0)
    feed('\n')
    assert.equal(out.length, 1)
  })

  test('multi-line data joins with newlines; a leading space is dropped', () => {
    const { out, feed } = collect()
    feed('event:x\ndata: line one\ndata: line two\n\n')
    assert.deepEqual(out, [['x', 'line one\nline two']])
  })
})
