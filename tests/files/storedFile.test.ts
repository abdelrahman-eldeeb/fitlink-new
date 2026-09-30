/**
 * File fields after the move to R2 (src/lib/storedFile.ts): URLs pass through,
 * pre-R2 inline values still render, and image-vs-PDF follows contentType.
 *
 *   npm test
 */
import { test } from 'node:test'
import assert from 'node:assert/strict'

import { fileSrc, isImageDoc } from '../../src/lib/storedFile.ts'

const signed = 'https://fitlink-dev-private.r2.cloudflarestorage.com/abc.pdf?X-Amz-Expires=900'

test('R2 URLs and data URLs are used as they are', () => {
  assert.equal(fileSrc(signed), signed)
  assert.equal(fileSrc('https://pub-x.r2.dev/abc.png'), 'https://pub-x.r2.dev/abc.png')
  assert.equal(fileSrc('data:image/png;base64,AAAA'), 'data:image/png;base64,AAAA')
})

test('an old health-note PDF stored as bare base64 still opens as a PDF', () => {
  assert.equal(fileSrc('JVBERi0x'), 'data:application/pdf;base64,JVBERi0x')
})

test('a missing file is an empty string, not a crash', () => {
  assert.equal(fileSrc(undefined), '')
  assert.equal(fileSrc(null), '')
})

test('image or PDF follows contentType when the value is a URL', () => {
  assert.equal(isImageDoc('https://x/abc.jpg', 'image/jpeg'), true)
  assert.equal(isImageDoc('https://x/abc.pdf', 'application/pdf'), false)
  // No contentType and a URL: shown as a PDF, the viewer that can show either.
  assert.equal(isImageDoc('https://x/abc'), false)
  assert.equal(isImageDoc('data:image/webp;base64,AAAA'), true)
})
