import test from 'node:test'
import assert from 'node:assert/strict'

import {
  getSpreadsheetFailure,
  inspectCsv,
  readImportResponse,
  readValidationResponse,
  SpreadsheetRequestError,
} from '../../src/commons/utils/spreadsheet.ts'

const csv = (text: string, name = 'itens.csv') => new File([text], name)

const rejects = (file: File, message: RegExp) =>
  assert.rejects(inspectCsv(file), { message })

test('inspectCsv: recusa o arquivo inteiro', async () => {
  await rejects(csv('a', 'itens.xlsx'), /apenas arquivos \.csv/)
  await rejects(csv(''), /está vazio/)
  await rejects(csv('codigo;"nome\n1;a'), /Cabeçalho CSV inválido/)
  await rejects(csv('nome;preco\na;1'), /Coluna "Código" não encontrada/)
  await rejects(csv('codigo;nome\n\n'), /não contém itens/)
  const broken = csv('codigo\n1')
  broken.text = () => Promise.reject(new Error('leitura'))
  await rejects(broken, /Não foi possível ler/)
})

test('inspectCsv: aponta o erro de cada linha', async () => {
  const errors = await inspectCsv(
    csv(
      [
        '﻿Cód;Descrição;Valor',
        '1;"Mesa ""grande""";R$ 1.200,50',
        '1;repetido;10',
        ';sem código;10.5',
        `${'9'.repeat(31)};longo;`,
        '2;preço ruim;-4',
        '3;faltam colunas',
        '4;"aspas"x;1',
        '5;me"io;1',
        '6;"aberta;1',
        '',
      ].join('\r\n'),
    ),
  )
  const byLine = new Map(errors.map((error) => [error.line, error.errors[0]]))
  assert.equal(byLine.has(2), false)
  assert.match(byLine.get(3)!, /repetido no arquivo/)
  assert.match(byLine.get(4)!, /não pode ser vazio/)
  assert.match(byLine.get(5)!, /mais de 30/)
  assert.match(byLine.get(6)!, /Valor inválido/)
  assert.match(byLine.get(7)!, /Quantidade de colunas/)
  assert.match(byLine.get(8)!, /Texto após o fechamento/)
  assert.match(byLine.get(9)!, /posição inválida/)
  assert.match(byLine.get(10)!, /Aspas não fechadas/)
})

test('inspectCsv: aceita vírgula e tabulação, com ou sem preço', async () => {
  assert.deepEqual(await inspectCsv(csv('patrimonio,nome\n1,a')), [])
  assert.deepEqual(await inspectCsv(csv('tombamento\tcusto\n1\t')), [])
})

test('readValidationResponse: só aprova o que o servidor confirmou', () => {
  assert.deepEqual(readValidationResponse(200, { message: 'ok' }), {
    newRooms: [],
    existingRooms: [],
  })
  assert.deepEqual(
    readValidationResponse(200, { hasErrors: false, newRooms: ['A'] }),
    { newRooms: ['A'], existingRooms: [] },
  )
  assert.throws(() => readValidationResponse(200, {}), /não confirmou/)
  assert.throws(() => readValidationResponse(200, 'x'), /inválida/)
  assert.throws(
    () => readValidationResponse(200, { hasErrors: true }),
    /não foi aprovada/,
  )
  assert.throws(
    () => readValidationResponse(400, { message: 'Recusada.' }),
    /Recusada\./,
  )
  assert.throws(
    () =>
      readValidationResponse(400, {
        errors: [{ code: '1', line: 2, errors: ['x'] }],
      }),
    /Erros encontrados/,
  )
})

test('readImportResponse: confere a soma dos totais', () => {
  const report = {
    totalProcessed: 2,
    successes: 1,
    failures: 1,
    failedItems: [{ code: '2', line: 3, message: 'dup', success: false }],
  }
  assert.deepEqual(readImportResponse(report).errors, [
    { code: '2', line: 3, errors: ['dup'] },
  ])
  assert.equal(
    readImportResponse({
      'totalProcessed\n': 1,
      'successes\n': 1,
      'failures\n': 0,
      'failedItems\n': [],
    }).successes,
    1,
  )
  for (const bad of [
    null,
    'x',
    {},
    { ...report, totalProcessed: 0 },
    { ...report, successes: 2 },
    { ...report, failedItems: [] },
  ]) {
    assert.throws(() => readImportResponse(bad), /importação inválida/)
  }
})

test('getSpreadsheetFailure: traduz o status da API', () => {
  const failure = (status?: number, data?: unknown) =>
    getSpreadsheetFailure({
      isAxiosError: true,
      response: status === undefined ? undefined : { status, data },
    }).message
  const own = new SpreadsheetRequestError('própria')
  assert.equal(getSpreadsheetFailure(own), own)
  assert.match(failure(401), /sessão expirou/)
  assert.match(failure(403), /não tem permissão/)
  assert.match(failure(), /conectar ao servidor/)
  assert.match(failure(503), /indisponível/)
  assert.equal(failure(409, { detail: 'Finalizado.' }), 'Finalizado.')
  assert.equal(failure(409, { message: 'Conflito.' }), 'Conflito.')
  assert.equal(failure(400, { message: 'Ruim.' }), 'Ruim.')
  assert.match(getSpreadsheetFailure(new Error('x')).message, /concluir/)
})
