/**
 * Stored links rendered as anchors (src/lib/safeUrl.ts), SA-08.
 *
 *   npm test
 */
import { test } from 'node:test'
import assert from 'node:assert/strict'

import { safeExternalUrl } from '../../src/lib/safeUrl.ts'

test('keeps https links', () => {
  assert.equal(safeExternalUrl('https://maps.app.goo.gl/AbC'), 'https://maps.app.goo.gl/AbC')
  assert.equal(safeExternalUrl('  https://www.google.com/maps  '), 'https://www.google.com/maps')
})

test('drops script and every non-https scheme', () => {
  for (const bad of ['javascript:alert(1)', ' JavaScript:alert(1)', 'java\tscript:alert(1)',
    'data:text/html,<script>1</script>', 'vbscript:x', 'http://maps.google.com', '//evil.example', 'nope', '', null, undefined]) {
    assert.equal(safeExternalUrl(bad as string | null | undefined), null, String(bad))
  }
})
