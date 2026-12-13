import test from 'node:test'
import assert from 'node:assert/strict'

import { accessLabel, capabilitiesOf } from '../../src/lib/access.ts'
import {
  comparePermissions,
  permissionLabel,
} from '../../src/lib/access-labels.ts'
import { formatAppVersion } from '../../src/lib/app-version.ts'
import { formatMoney, moneyInputValue } from '../../src/commons/utils/money.ts'
import login from '../../src/validations/login.ts'
import inventory from '../../src/validations/inventory.ts'

const allocation = (
  sectorId: number,
  roleName: string,
  permissions: string[],
) => ({ sectorId, roleId: sectorId, roleName, permissions })

test('o cargo vale só no setor dele', () => {
  const access = capabilitiesOf({
    administrator: false,
    allocations: [
      allocation(1, 'Gestor', ['MANAGE_SECTOR']),
      allocation(2, 'Operador', ['MANAGE_ITEM']),
    ],
  })
  assert.equal(access.canManageInventoryIn(1), true)
  assert.equal(access.canManageInventoryIn(2), false)
  assert.equal(access.canManageInventoryIn(null), false)
  assert.equal(access.canOperateItemsIn(2), true)
  assert.equal(access.canOperateItemsIn(undefined), false)
  const admin = capabilitiesOf({ administrator: true, allocations: [] })
  assert.equal(admin.canManageInventoryIn(null), true)
  assert.equal(admin.canOperateItemsIn(9), true)
  assert.equal(admin.canReadSectors, true)
})

test('rótulo do acesso no menu', () => {
  const label = (names: string[], administrator = false) =>
    accessLabel({
      administrator,
      allocations: names.map((name, index) => allocation(index, name, [])),
    })
  assert.equal(label([], true), 'Administrador')
  assert.equal(label([]), 'Sem acesso')
  assert.equal(label(['A', 'A']), 'A')
  assert.equal(label(['A', 'B']), 'Vários cargos')
})

test('permissões, versão e dinheiro', () => {
  assert.equal(permissionLabel('MANAGE_ITEM'), 'Gerenciar Item')
  assert.equal(permissionLabel('OUTRA'), 'OUTRA')
  assert.deepEqual(
    ['X', 'MANAGE_SECTOR', 'VIEW_SECTOR'].sort(comparePermissions),
    ['VIEW_SECTOR', 'MANAGE_SECTOR', 'X'],
  )
  assert.equal(formatAppVersion(), 'dev')
  assert.equal(formatAppVersion('v1.0.0'), 'v1.0.0')
  assert.equal(formatAppVersion('1.0.0'), 'v1.0.0')
  assert.equal(formatMoney(null), '—')
  assert.match(formatMoney(10), /10,00/)
  assert.equal(moneyInputValue(undefined), '')
  assert.equal(moneyInputValue('R$ 1.234,50'), '1234,50')
})

test('formulários: mensagem para campo ausente e data passada', () => {
  assert.deepEqual(
    login.safeParse({}).error?.issues.map((issue) => issue.message),
    ['Informe o usuário', 'Informe a senha'],
  )
  assert.equal(login.safeParse({ username: 1, password: 2 }).success, false)
  const messages = inventory
    .safeParse({ description: null })
    .error?.issues.map((issue) => issue.message)
  assert.ok(messages?.includes('Insira o nome do inventário'))
  assert.ok(messages?.includes('Informe a data prevista de finalização'))
  const past = inventory.safeParse({
    name: 'A',
    description: null,
    plannedEndDate: '2000-01-01',
    sectorId: 1,
  })
  assert.match(past.error!.issues[0].message, /anterior/)
  assert.equal(
    inventory.safeParse({ name: 1, plannedEndDate: 2 }).success,
    false,
  )
})
