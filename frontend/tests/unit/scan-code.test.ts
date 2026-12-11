import test from 'node:test'
import assert from 'node:assert/strict'

import { scanCodeCandidates } from '../../src/lib/scan-code.ts'

const UUID = '3f2b8c1e-9d4a-4e6b-8a1c-0b7d5e2f6a91'
const ESC = String.fromCharCode(0x1b)

test('scan: código limpo volta como único candidato', () => {
  assert.deepEqual(scanCodeCandidates(UUID), [UUID])
  assert.deepEqual(scanCodeCandidates('0052731'), ['0052731'])
})

test('scan: remove o prefixo ESC + c ("^[c") e mantém o código', () => {
  const [first] = scanCodeCandidates(`${ESC}c${UUID}`)
  assert.equal(first, UUID)
})

test('scan: ESC sozinho na frente de código que começa com "c" ainda é encontrado', () => {
  const code = 'c9d2e0a4-1b3f-4c5d-9e7a-2f8b6c4d1a30'
  const candidates = scanCodeCandidates(`${ESC}${code}`)
  assert.ok(candidates.includes(code))
})

test('scan: remove sequências CSI e caracteres de controle soltos', () => {
  assert.equal(scanCodeCandidates(`${ESC}[0m${UUID}`)[0], UUID)
  assert.equal(scanCodeCandidates(`\u0002${UUID}\r\n`)[0], UUID)
  assert.equal(scanCodeCandidates(`\t ${UUID}\u0003 `)[0], UUID)
})

test('scan: remove o identificador de simbologia AIM', () => {
  assert.equal(scanCodeCandidates(`]Q1${UUID}`)[0], UUID)
  assert.equal(scanCodeCandidates(`]C0123456`)[0], '123456')
})

test('scan: texto só com lixo não gera candidatos', () => {
  assert.deepEqual(scanCodeCandidates(ESC), [])
  assert.deepEqual(scanCodeCandidates('  \r\n'), [])
  // ESC + "c" sozinho é ambíguo: pode ser só a sequência (nada sobra) ou um ESC seguido do código "c".
  assert.deepEqual(scanCodeCandidates(`${ESC}c`), ['c'])
})

test('scan: preserva acentos, espaços internos e URLs', () => {
  assert.deepEqual(scanCodeCandidates('Mesa João 12'), ['Mesa João 12'])
  assert.deepEqual(scanCodeCandidates(`https://x.test/item/${UUID}`), [
    `https://x.test/item/${UUID}`,
  ])
})

test('scan: não assume formato — letras, tamanhos variados e hífens passam intactos', () => {
  for (const code of ['123456', '12345678', 'AB-1234', 'PAT.0042/7']) {
    assert.deepEqual(scanCodeCandidates(code), [code])
  }
})

test('scan: código legítimo no formato do prefixo AIM continua entre os candidatos', () => {
  const candidates = scanCodeCandidates(']A1234')
  assert.ok(candidates.includes(']A1234'))
})
