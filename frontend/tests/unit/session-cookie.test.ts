import test from 'node:test'
import assert from 'node:assert/strict'

import { sessionCookieOptions } from '../../src/lib/session-cookie.ts'

test('cookie de sessão: Secure quando a página é HTTPS', () => {
  assert.equal(sessionCookieOptions('https:').secure, true)
})

test('cookie de sessão: sem Secure em HTTP, para o ambiente local', () => {
  assert.equal(sessionCookieOptions('http:').secure, false)
})

test('cookie de sessão: mantém prazo de 8h, path raiz e SameSite Lax', () => {
  const { maxAge, path, sameSite } = sessionCookieOptions('https:')

  assert.deepEqual(
    { maxAge, path, sameSite },
    { maxAge: 8 * 60 * 60, path: '/', sameSite: 'lax' },
  )
})
