import { expect, test, type Page } from './fixtures'
import { mockApi, room, type Handler } from './mock-api'
import { pickOption } from './select'

// Telas administrativas quando a API recusa, a lista vem vazia ou o dado mudou no servidor.
const sector = {
  id: 1,
  name: 'Setor A',
  code: 'SA',
  active: true,
  deletable: true,
}
const inactive = {
  id: 2,
  name: 'Setor B',
  code: null,
  active: false,
  deletable: false,
}
const roles = [
  {
    id: 1,
    name: 'Gestor de Setor',
    description: null,
    permissionIds: [1, 2],
    management: true,
  },
  { id: 2, name: 'Consulta', description: 'Lê', permissionIds: [3] },
]
const member = (
  id: number,
  name: string,
  roleId: number,
  extra: Record<string, unknown> = {},
) => ({
  id,
  name,
  email: `u${id}@x.com`,
  sectorIds: [1],
  allocations: [
    {
      sectorId: 1,
      roleId,
      roleName: roleId === 1 ? 'Gestor de Setor' : 'Consulta',
      permissions: [],
    },
  ],
  administrator: false,
  active: true,
  ...extra,
})

const admin = (page: Page, routes: Record<string, Handler> = {}) =>
  mockApi(page, {
    role: 'admin',
    routes: {
      'GET /sectors': [200, [sector, inactive]],
      'GET /roles': [200, roles],
      'GET /permissions': [
        200,
        [{ id: 3, name: 'VIEW_SECTOR', description: null }],
      ],
      ...routes,
    },
  })

const openRooms = async (page: Page) => {
  await page.goto('/sectors')
  await page.getByRole('button', { name: 'Salas' }).first().click()
  return page.getByRole('dialog', { name: 'Salas de Setor A' })
}

const openMembers = async (page: Page) => {
  await page.goto('/sectors')
  await page
    .getByRole('button', { name: 'Usuários associados' })
    .first()
    .click()
  return page.getByRole('dialog', { name: 'Usuários de Setor A' })
}

test.describe('salas do setor', () => {
  test('falha ao listar permite recarregar, e lista vazia', async ({
    page,
  }) => {
    let fail = true
    await admin(page, {
      'GET /sectors/1/rooms': () => (fail ? [500, {}] : [200, []]),
    })
    const sheet = await openRooms(page)
    await expect(sheet.getByRole('alert')).toBeVisible()
    fail = false
    await sheet.getByRole('button', { name: 'Tentar novamente' }).click()
    await expect(sheet.getByText('Nenhuma sala cadastrada')).toBeVisible()
  })

  test('cadastrar valida nome repetido e mostra recusa', async ({ page }) => {
    let status = 400
    await admin(page, {
      'GET /sectors/1/rooms': [200, [room(1, 'Almoxarifado', false)]],
      'POST /sectors/1/rooms': () => [status, room(2, 'Sala 2')],
    })
    const sheet = await openRooms(page)
    const input = sheet.getByLabel('Nome da nova sala')
    const add = sheet.getByRole('button', { name: 'Adicionar' })
    await input.fill('  ALMOXARIFADO ')
    await add.click()
    await expect(sheet.getByText('Já existe uma sala')).toBeVisible()
    await input.fill('Sala 2')
    await add.click()
    await expect(sheet.getByText(/Dados inválidos/)).toBeVisible()
    status = 201
    await add.click()
    await expect(page.getByText('Sala cadastrada.')).toBeVisible()
    await expect(sheet.getByText('2 salas.')).toBeVisible()
  })

  test('renomear: repetido, recusa, sucesso e cancelar', async ({ page }) => {
    let status = 500
    await admin(page, {
      'GET /sectors/1/rooms': [200, [room(1, 'Sala 1'), room(2, 'Sala 2')]],
      'PUT /rooms/1': () => [status, room(1, 'Sala 3')],
    })
    const sheet = await openRooms(page)
    await sheet.getByRole('button', { name: 'Renomear sala Sala 1' }).click()
    const input = sheet.getByLabel('Novo nome da sala Sala 1')
    const save = sheet.getByRole('button', { name: 'Salvar' })
    await input.fill('sala 2')
    await save.click()
    await expect(sheet.getByText('Já existe uma sala')).toBeVisible()
    await input.fill('Sala 3')
    await save.click()
    await expect(sheet.getByText(/serviço está indisponível/)).toBeVisible()
    status = 200
    await save.click()
    await expect(page.getByText('Sala renomeada.')).toBeVisible()
    await sheet.getByRole('button', { name: 'Renomear sala Sala 2' }).click()
    await sheet.getByRole('button', { name: 'Cancelar' }).click()
    await expect(sheet.getByLabel(/Novo nome/)).toHaveCount(0)
  })

  for (const status of [403, 409]) {
    test(`excluir recusado com ${status} avisa`, async ({ page }) => {
      let reply = status
      await admin(page, {
        'GET /sectors/1/rooms': [200, [room(1, 'Sala 1')]],
        'DELETE /rooms/1': () => [reply, {}],
      })
      const sheet = await openRooms(page)
      const remove = async () => {
        await sheet.getByRole('button', { name: 'Excluir sala Sala 1' }).click()
        await page
          .getByRole('button', { name: 'Excluir', exact: true })
          .last()
          .click()
      }
      await remove()
      await expect(
        page.getByText(
          status === 403 ? /não tem permissão/ : /itens vinculados/,
        ),
      ).toBeVisible()
      reply = 204
      await remove()
      await expect(page.getByText('Sala excluída.')).toBeVisible()
      await page.keyboard.press('Escape')
      await expect(page.getByRole('dialog')).toHaveCount(0)
    })
  }
})

test.describe('usuários do setor', () => {
  const members = [
    member(1, 'Bia', 2),
    member(2, 'Ana', 2, { active: false, administrator: true }),
    member(3, 'Gil', 1),
    { ...member(4, 'Fora', 2), allocations: [] },
  ]

  test('falha ao listar e setor sem ninguém', async ({ page }) => {
    let fail = true
    await admin(page, {
      'GET /sectors/1/users': () => (fail ? [500, {}] : [200, []]),
    })
    const sheet = await openMembers(page)
    await expect(sheet.getByRole('alert')).toBeVisible()
    fail = false
    await sheet.getByRole('button', { name: 'Tentar novamente' }).click()
    await expect(sheet.getByText('Nenhum usuário associado')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  for (const status of [403, 404, 500]) {
    test(`trocar cargo e remover recusados com ${status}`, async ({ page }) => {
      await admin(page, {
        'GET /sectors/1/users': [200, members],
        'PUT /users/1/sectors/1': [status, {}],
        'DELETE /users/1/sectors/1': [status, {}],
      })
      const sheet = await openMembers(page)
      await expect(sheet.getByText('3 usuários')).toBeVisible()
      const role = sheet.getByRole('combobox', { name: 'Cargo de Bia' })
      await pickOption(role, 'Consulta')
      await pickOption(role, 'Gestor de Setor')
      await expect(page.locator('[data-sonner-toast]').first()).toBeVisible()
      await sheet.getByRole('button', { name: 'Remover Bia do setor' }).click()
      await page.getByRole('button', { name: 'Remover', exact: true }).click()
      await expect(
        page.getByRole('button', { name: 'Remover', exact: true }),
      ).toHaveCount(0)
    })
  }

  test('gestor não edita outro gestor nem administrador', async ({ page }) => {
    await mockApi(page, {
      routes: {
        'GET /sectors': [200, [sector]],
        'GET /roles': [200, roles],
        'GET /sectors/1/users': [200, members],
      },
    })
    const sheet = await openMembers(page)
    await expect(
      sheet.getByRole('button', { name: 'Remover Bia do setor' }),
    ).toBeVisible()
    await expect(
      sheet.getByRole('button', { name: 'Remover Gil do setor' }),
    ).toHaveCount(0)
    await expect(
      sheet.getByRole('button', { name: 'Remover Ana do setor' }),
    ).toHaveCount(0)
  })

  const openAllocate = async (page: Page) => {
    const sheet = await openMembers(page)
    await sheet.getByRole('button', { name: 'Adicionar usuários' }).click()
    return page.getByRole('dialog', { name: 'Adicionar usuários a Setor A' })
  }

  test('alocar sem candidatos e com falha ao listar', async ({ page }) => {
    let fail = false
    await admin(page, {
      'GET /sectors/1/assignable-users': () => (fail ? [500, {}] : [200, []]),
    })
    let modal = await openAllocate(page)
    await expect(modal.getByText('Não há usuários ativos')).toBeVisible()
    await modal.getByRole('button', { name: 'Cancelar' }).click()
    fail = true
    await page.getByRole('button', { name: 'Adicionar usuários' }).click()
    modal = page.getByRole('dialog', { name: /Adicionar usuários a/ })
    await expect(modal.getByRole('alert')).toBeVisible()
  })

  for (const status of [400, 403]) {
    test(`alocar recusado com ${status}`, async ({ page }) => {
      await admin(page, {
        'GET /sectors/1/assignable-users': [
          200,
          [{ id: 9, name: 'Caio', email: 'c@x.com' }],
        ],
        'PUT /sectors/1/members': [status, {}],
      })
      const modal = await openAllocate(page)
      await modal.getByLabel('Buscar usuário').fill('zzz')
      await expect(modal.getByText('para esta busca')).toBeVisible()
      await modal.getByLabel('Buscar usuário').fill('')
      const all = modal.getByLabel('Selecionar todos os filtrados')
      await all.check()
      await all.uncheck()
      await modal.getByLabel('Selecionar Caio').check()
      await modal.getByLabel('Selecionar Caio').uncheck()
      await modal.getByLabel('Selecionar Caio').check()
      await modal.getByRole('button', { name: 'Alocar 1 usuário' }).click()
      await expect(modal.getByRole('alert')).toBeVisible()
    })
  }
})

test.describe('setores', () => {
  test('falha ao listar e falha ao ativar', async ({ page }) => {
    let fail = true
    await admin(page, {
      'GET /sectors': () => (fail ? [500, {}] : [200, [sector, inactive]]),
      'PATCH /sectors/2/activate': [403, {}],
    })
    await page.goto('/sectors')
    await expect(
      page.getByRole('button', { name: 'Tentar novamente' }),
    ).toBeVisible()
    fail = false
    await page.getByRole('button', { name: 'Tentar novamente' }).click()
    await page.getByRole('button', { name: 'Ativar', exact: true }).click()
    await page
      .getByRole('button', { name: /Ativar|Confirmar/ })
      .last()
      .click()
    await expect(page.getByText(/não tem permissão/)).toBeVisible()
  })

  for (const status of [404, 403]) {
    test(`excluir recusado com ${status}`, async ({ page }) => {
      await admin(page, { 'DELETE /sectors/1': [status, {}] })
      await page.goto('/sectors')
      await page.getByRole('button', { name: 'Excluir' }).click()
      await page
        .getByRole('dialog')
        .getByRole('button', { name: 'Excluir' })
        .click()
      await expect(page.locator('[data-sonner-toast]').first()).toBeVisible()
    })
  }

  test('busca sem resultado e recusa ao salvar', async ({ page }) => {
    await admin(page, { 'POST /sectors': [403, {}] })
    await page.goto('/sectors')
    await page.getByRole('button', { name: 'Expandir filtros' }).click()
    await page.getByLabel('Buscar setor').fill('nada')
    await expect(page.getByText('Nenhum setor encontrado')).toBeVisible()
    await page.getByRole('button', { name: 'Novo setor' }).click()
    const modal = page.getByRole('dialog', { name: 'Novo setor' })
    await modal.getByLabel('Nome do setor').fill('Setor A')
    await modal.getByRole('button', { name: 'Salvar setor' }).click()
    await expect(modal.getByText('Já existe um setor')).toBeVisible()
    await modal.getByLabel('Nome do setor').fill('   ')
    await modal.getByRole('button', { name: 'Salvar setor' }).click()
    await expect(modal.getByText('Informe o nome do setor.')).toBeVisible()
    await modal.getByLabel('Nome do setor').fill('Novo')
    await modal.getByRole('button', { name: 'Salvar setor' }).click()
    await expect(modal.getByText(/não tem permissão/)).toBeVisible()
  })
})

test.describe('usuários', () => {
  const users = [
    member(1, 'Bia', 2),
    {
      ...member(2, 'Sem Setor', 2),
      sectorIds: [],
      allocations: [],
      active: false,
    },
    {
      ...member(3, 'Outro', 2),
      sectorIds: [99],
      allocations: [
        { sectorId: 99, roleId: 2, roleName: 'Consulta', permissions: [] },
      ],
      administrator: true,
    },
    { ...member(4, '', 2) },
  ]

  test('falha ao listar e filtros de setor e situação', async ({ page }) => {
    let fail = true
    await admin(page, {
      'GET /users': () => (fail ? [500, {}] : [200, users]),
    })
    await page.goto('/users')
    await expect(
      page.getByRole('button', { name: 'Tentar novamente' }),
    ).toBeVisible()
    fail = false
    await page.getByRole('button', { name: 'Tentar novamente' }).click()
    await page.getByRole('button', { name: 'Expandir filtros' }).click()
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por setor' }),
      'Sem setor',
    )
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por situação' }),
      'Inativos',
    )
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por cargo' }),
      'Sem acesso',
    )
    await expect(page.getByText('1 usuários encontrados')).toBeVisible()
    await page.getByLabel('Buscar usuário').fill('ninguem')
    await expect(page.getByText('Nenhum usuário encontrado')).toBeVisible()
    for (const label of [
      'Busca: ninguem',
      'Sem acesso',
      'Inativos',
      'Sem setor',
    ])
      await page
        .getByRole('button', { name: `Remover filtro ${label}` })
        .click()
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por setor' }),
      'Setor B · Inativo',
    )
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por cargo' }),
      'Administradores',
    )
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por situação' }),
      'Ativos',
    )
    await expect(page.getByText('0 usuários encontrados')).toBeVisible()
  })

  test('reativar recusado avisa e o modal mostra setor desconhecido', async ({
    page,
  }) => {
    await admin(page, {
      'GET /users': [200, users],
      'PATCH /users/2/activate': [403, {}],
    })
    await page.goto('/users')
    await page.getByRole('button', { name: 'Ativar Sem Setor' }).click()
    await expect(page.getByText(/não tem permissão/)).toBeVisible()
    await page
      .getByRole('article')
      .filter({ hasText: 'Outro' })
      .getByRole('button', { name: 'Gerenciar acesso' })
      .click()
    await expect(page.getByRole('dialog')).toContainText('Setor #99')
    await page.getByRole('button', { name: 'Fechar diálogo' }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })
})

test.describe('cargos', () => {
  test('falha ao listar, excluir recusado e salvar recusado', async ({
    page,
  }) => {
    let fail = true
    await admin(page, {
      'GET /roles': () =>
        fail
          ? [500, {}]
          : [200, [{ ...roles[1], permissionIds: [], deletable: true }]],
      'DELETE /roles/2': [403, {}],
      'POST /roles': [403, {}],
    })
    await page.goto('/roles')
    await expect(
      page.getByRole('button', { name: 'Tentar novamente' }),
    ).toBeVisible()
    fail = false
    await page.getByRole('button', { name: 'Tentar novamente' }).click()
    await page.getByRole('button', { name: 'Excluir cargo Consulta' }).click()
    await page
      .getByRole('dialog')
      .getByRole('button', { name: 'Excluir' })
      .click()
    await expect(page.locator('[data-sonner-toast]').first()).toBeVisible()
    await page.getByRole('button', { name: 'Novo cargo' }).click()
    const modal = page.getByRole('dialog', { name: 'Novo cargo' })
    await modal.getByLabel(/Nome/).fill('X')
    await modal.getByRole('button', { name: 'Salvar cargo' }).click()
    await expect(modal.getByRole('alert')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  test('quem não é administrador não acessa usuários', async ({ page }) => {
    await mockApi(page)
    await page.goto('/roles')
    await expect(page.getByText('Acesso restrito')).toBeVisible()
    await page.getByRole('link', { name: 'Ir para Inventários' }).click()
    await expect(page).toHaveURL(/\/inventory/)
  })
})
