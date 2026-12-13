import assert from 'node:assert/strict'
import { test } from 'node:test'

import login from '../../src/validations/login.ts'

const messages = (input: unknown) =>
  login.safeParse(input).error?.issues.map((issue) => issue.message)

test('login exige usuario e senha, ausentes ou vazios', () => {
  assert.deepEqual(messages({}), ['Informe o usuário', 'Informe a senha'])
  assert.deepEqual(messages({ username: '  ', password: '' }), [
    'Informe o usuário',
    'Informe a senha',
  ])
  assert.equal(messages({ username: 1, password: 2 })?.length, 2)
  assert.equal(messages({ username: 'admin', password: 'x' }), undefined)
})
