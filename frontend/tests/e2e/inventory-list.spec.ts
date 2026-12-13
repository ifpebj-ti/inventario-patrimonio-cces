import { expect, test, type Page } from './fixtures'
import { inventory, mockApi } from './mock-api'
import { pickOption } from './select'

// Lista de inventários (filtros, criação, edição, exclusão) e a finalização, com os erros da API.
const list = [
  inventory,
  {
    ...inventory,
    id: 2,
    name: 'Inventário Antigo',
    description: '',
    status: 'CONCLUIDO',
    createdAt: '2024-05-01',
    completedAt: '2024-06-01T10:00:00',
    plannedEndDate: null,
    sectorName: 'Setor A',
  },
  {
    ...inventory,
    id: 3,
    name: 'Sem data',
    status: 'VENCIDO',
    createdAt: 'ontem',
    sectorId: null,
    sectorName: null,
  },
]

const day = new Date()
day.setDate(day.getDate() + 1)

const routes = {
  'GET /inventory/user-inventories': [200, list] as [number, unknown],
}

const open = (page: Page) => page.goto('/inventory')

const pickDate = async (page: Page) => {
  await page
    .getByRole('button', { name: 'Data prevista de finalização' })
    .click()
  await page
    .getByRole('gridcell')
    .getByRole('button')
    .and(page.locator(':enabled'))
    .last()
    .click()
}

test.describe('filtros da lista', () => {
  test('nome, status, setor e ano filtram e podem ser removidos', async ({
    page,
  }) => {
    await mockApi(page, { routes })
    await open(page)
    await page.getByRole('button', { name: 'Expandir filtros' }).click()
    await page.getByLabel('Buscar inventários').fill('antigo')
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por status' }),
      'Finalizados',
    )
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por setor' }),
      'Setor A',
    )
    await pickOption(
      page.getByRole('combobox', { name: 'Filtrar por ano' }),
      '2024',
    )
    await expect(page.getByText('1 de 3 inventários')).toBeVisible()
    await page.getByRole('button', { name: 'Recolher filtros' }).click()
    for (const label of ['Nome: antigo', 'Finalizados', 'Setor A', 'Ano: 2024'])
      await page
        .getByRole('button', { name: `Remover filtro ${label}` })
        .click()
    await expect(page.getByText('3 de 3 inventários')).toBeVisible()
  })

  test('status vindo do endereço', async ({ page }) => {
    await mockApi(page, { routes })
    await page.goto('/inventory?status=OPEN')
    await expect(page.getByText('1 de 3 inventários')).toBeVisible()
    await page.goto('/inventory?status=VENCIDO')
    await expect(page.getByText('1 de 3 inventários')).toBeVisible()
  })

  test('falha ao listar permite tentar de novo', async ({ page }) => {
    let fail = true
    await mockApi(page, {
      routes: {
        'GET /inventory/user-inventories': () =>
          fail ? [500, {}] : [200, { data: list }],
        'GET /sectors': [500, {}],
      },
    })
    await open(page)
    await expect(
      page.getByText('Não foi possível carregar o catálogo de setores.'),
    ).toBeVisible()
    await expect(page.getByRole('alert').first()).toContainText(
      'Não foi possível carregar os inventários.',
    )
    fail = false
    await page.getByRole('button', { name: 'Tentar novamente' }).click()
    await expect(page.getByText('3 de 3 inventários')).toBeVisible()
  })
})

test.describe('criar, editar e excluir', () => {
  for (const [name, reply, message] of [
    ['sucesso', [201, inventory], 'Inventário criado com sucesso!'],
    ['motivo', [400, { detail: 'Nome repetido.' }], 'Nome repetido.'],
    [
      'ocorrência',
      [500, { occurrenceId: 'abc' }],
      'Erro ao criar inventário. Código: abc',
    ],
  ] as const) {
    test(`novo inventário: ${name}`, async ({ page }) => {
      await mockApi(page, {
        routes: { 'POST /inventory/new-inventory': [...reply] },
      })
      await open(page)
      await page.getByRole('button', { name: 'Novo Inventário' }).click()
      const dialog = page.getByRole('dialog', { name: 'Novo Inventário' })
      await dialog.getByRole('button', { name: 'Criar Inventário' }).click()
      await expect(dialog.getByText('Informe uma data')).toHaveCount(0)
      await dialog.getByLabel('Nome do inventário').fill('Novo')
      await pickOption(
        dialog.getByRole('combobox', { name: 'Setor responsável' }),
        'Setor A',
      )
      await pickDate(page)
      await dialog.getByRole('button', { name: 'Criar Inventário' }).click()
      await expect(page.getByText(message)).toBeVisible()
    })
  }

  test('novo inventário sem setores avisa', async ({ page }) => {
    await mockApi(page, { routes: { 'GET /sectors': [500, {}] } })
    await open(page)
    await page.getByRole('button', { name: 'Novo Inventário' }).click()
    await expect(
      page.getByText('Não foi possível carregar os setores.'),
    ).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  const openEdit = async (page: Page, name = 'Inventário A') => {
    await open(page)
    await page
      .getByRole('button', { name: `Editar ${name}`, exact: true })
      .click()
    return page.getByRole('dialog', { name: 'Editar Inventário' })
  }

  test('editar valida o formulário e salva', async ({ page }) => {
    let status = 500
    await mockApi(page, {
      routes: { ...routes, 'PUT /inventory/1': () => [status, inventory] },
    })
    const dialog = await openEdit(page)
    await dialog.getByLabel('Nome', { exact: true }).fill('ab')
    await dialog.getByRole('button', { name: 'Salvar Alterações' }).click()
    await expect(dialog.getByText(/pelo menos 3 caracteres/)).toBeVisible()
    await dialog.getByLabel('Nome', { exact: true }).fill('Renomeado')
    await dialog.getByLabel('Descrição').fill('')
    await dialog.getByRole('button', { name: 'Salvar Alterações' }).click()
    await expect(
      page.getByText('Não foi possível atualizar o inventário.'),
    ).toBeVisible()
    status = 200
    await dialog.getByRole('button', { name: 'Salvar Alterações' }).click()
    await expect(
      page.getByText('Inventário atualizado com sucesso.'),
    ).toBeVisible()
  })

  test('editar inventário legado sem setor nem data', async ({ page }) => {
    await mockApi(page, {
      role: 'admin',
      routes: {
        ...routes,
        'GET /sectors': [
          200,
          [{ id: 1, name: 'Setor A', code: null, active: false }],
        ],
      },
    })
    const dialog = await openEdit(page, 'Sem data')
    await dialog.getByRole('button', { name: 'Salvar Alterações' }).click()
    await expect(dialog.getByText('Selecione o setor')).not.toHaveCount(0)
    await dialog.getByRole('button', { name: 'Cancelar' }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  test('editar com setores indisponíveis permite recarregar', async ({
    page,
  }) => {
    let fail = false
    await mockApi(page, {
      routes: {
        'GET /sectors': () =>
          fail
            ? [500, {}]
            : [200, [{ id: 1, name: 'Setor A', code: null, active: true }]],
      },
    })
    await open(page)
    await expect(page.getByText('Inventário A').first()).toBeAttached()
    fail = true
    await page
      .getByRole('button', { name: 'Editar Inventário A', exact: true })
      .click()
    const dialog = page.getByRole('dialog', { name: 'Editar Inventário' })
    await expect(
      dialog.getByRole('button', { name: 'Salvar Alterações' }),
    ).toBeDisabled()
    fail = false
    await dialog
      .getByRole('button', { name: 'Tentar carregar setores novamente' })
      .click()
    await expect(
      dialog.getByRole('button', { name: 'Salvar Alterações' }),
    ).toBeEnabled()
    await dialog.getByRole('button', { name: 'Fechar modal' }).click()
  })

  test('excluir: falha e sucesso', async ({ page }) => {
    let status = 500
    await mockApi(page, {
      routes: { 'DELETE /inventory/1': () => [status, {}] },
    })
    await open(page)
    const remove = async () => {
      await page
        .getByRole('button', { name: 'Deletar Inventário A', exact: true })
        .click()
      await page
        .getByRole('dialog')
        .getByRole('button', { name: 'Excluir' })
        .click()
    }
    await remove()
    await expect(
      page.getByText('Não foi possível excluir o inventário.'),
    ).toBeVisible()
    status = 204
    await remove()
    await expect(
      page.getByText('Inventário excluído com sucesso.'),
    ).toBeVisible()
  })
})

test.describe('finalização do inventário', () => {
  const region = (page: Page) =>
    page.getByRole('region', { name: 'Situação do inventário' })

  test('atrasado e finalizado mostram a situação', async ({ page }) => {
    let status = 'VENCIDO'
    await mockApi(page, {
      routes: {
        'GET /inventory/1': () => [
          200,
          {
            inventory: {
              ...inventory,
              status,
              completedAt:
                status === 'CONCLUIDO' ? '2026-10-20T10:00:00' : null,
            },
            canFinalize: false,
          },
        ],
      },
    })
    await page.goto('/inventory/1')
    await expect(region(page).getByText('Atrasado')).toBeVisible()
    status = 'CONCLUIDO'
    await page.reload()
    await expect(region(page).getByText(/Finalizado em/)).toBeVisible()
  })

  for (const [status, message] of [
    [403, /não tem permissão para finalizar/],
    [404, 'Inventário não encontrado.'],
    [500, 'Não foi possível concluir a operação.'],
  ] as const) {
    test(`situação que não carrega: ${status}`, async ({ page }) => {
      await mockApi(page, { routes: { 'GET /inventory/1': [status, {}] } })
      await page.goto('/inventory/1')
      await expect(region(page).getByRole('alert')).toContainText(message)
      await region(page)
        .getByRole('button', { name: 'Atualizar situação' })
        .click()
      await expect(region(page).getByRole('alert')).toContainText(message)
    })
  }

  for (const [status, body, message] of [
    [409, {}, 'já foi finalizado'],
    [403, {}, 'não tem permissão'],
    [422, { message: 'Faltam 2 itens.' }, 'Faltam 2 itens.'],
    [422, {}, 'Ainda há itens pendentes'],
    [500, {}, 'Não foi possível concluir'],
  ] as const) {
    test(`finalizar com erro ${status} ${message}`, async ({ page }) => {
      await mockApi(page, {
        routes: {
          'GET /inventory/1': [200, { inventory, canFinalize: true }],
          'POST /inventory/1/finalize': [status, body],
          'PATCH /inventory/1/finalize': [status, body],
        },
      })
      await page.goto('/inventory/1')
      await region(page)
        .getByRole('button', { name: 'Finalizar inventário' })
        .click()
      await page.getByRole('button', { name: 'Sim, finalizar' }).click()
      await expect(region(page).getByRole('alert')).toContainText(message)
    })
  }
})
