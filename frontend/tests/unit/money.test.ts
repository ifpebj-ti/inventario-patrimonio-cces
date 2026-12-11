import test from 'node:test'
import assert from 'node:assert/strict'

import {
  formatMoney,
  moneyInputValue,
  parseMoney,
} from '../../src/commons/utils/money.ts'

test('parseMoney: aceita o valor formatado que a API devolve', () => {
  assert.equal(parseMoney('R$ 600,00'), 600)
  assert.equal(parseMoney('R$ 1.234,56'), 1234.56)
  assert.equal(parseMoney('R$ 4.500,00'), 4500)
})

test('parseMoney: aceita o que a pessoa digita', () => {
  assert.equal(parseMoney('600'), 600)
  assert.equal(parseMoney('150,50'), 150.5)
  assert.equal(parseMoney('150.5'), 150.5)
  assert.equal(parseMoney('4.500'), 4500)
  assert.equal(parseMoney(' 0 '), 0)
  assert.equal(parseMoney(12.5), 12.5)
})

test('parseMoney: rejeita texto que não é valor', () => {
  for (const text of ['', '  ', 'abc', '-5', 'R$', '1,2,3x', null, undefined]) {
    assert.equal(parseMoney(text), null, String(text))
  }
  assert.equal(parseMoney(Number.NaN), null)
})

test('moneyInputValue: "R$ 600,00" vira "600,00" no campo de edição', () => {
  assert.equal(moneyInputValue('R$ 600,00'), '600,00')
  assert.equal(moneyInputValue('R$ 1.234,56'), '1234,56')
  assert.equal(moneyInputValue(150.5), '150,50')
  assert.equal(moneyInputValue(null), '')
})

test('formatMoney: formata em reais e não quebra sem valor', () => {
  assert.equal(formatMoney('R$ 600,00').replace(/\s/g, ' '), 'R$ 600,00')
  assert.equal(formatMoney(1234.5).replace(/\s/g, ' '), 'R$ 1.234,50')
  assert.equal(formatMoney(undefined), '—')
})

test('parseMoney: número gigante demais para representar não vira valor', () => {
  assert.equal(parseMoney('9'.repeat(400)), null)
  assert.equal(parseMoney(Number.POSITIVE_INFINITY), null)
})
