import { expect, test, type Page } from '@playwright/test'

// Edição dos dados do item. A API devolve o preço formatado ("R$ 600,00"); o back-end valida de
// fato (testes em Java). Aqui conferimos o que a interface envia e mostra.
const DUPLICATE =
  'Já existe um item com o código PAT-2 neste inventário. Informe outro código.'

const inventory = {
  id: 1,
  name: 'Inventário A',
  description: '',
  createdAt: '13/10/2026',
  updatedAt: null,
  plannedEndDate: '2026-10-30',
  completedAt: null,
  status: 'EM_ANDAMENTO',
  sectorId: 1,
  sectorName: 'Setor A',
  itemCount: 1,
}

type Calls = { updates: Record<string, unknown>[] }

const setup = async (page: Page, conflict?: string): Promise<Calls> => {
  const calls: Calls = { updates: [] }
  let item: Record<string, unknown> = {
    id: 1,
    code: 'PAT-1',
    description: 'Mesa',
    responsible: 'Maria',
    price: 'R$ 600,00',
    locale: 'Sala 1',
    isValid: false,
    validationStatus: 'PENDENTE',
    observations: [],
  }
  await page.context().addCookies([
    {
      name: 'inventarium.token',
      value: 'test-session',
      domain: '127.0.0.1',
      path: '/',
    },
  ])
  await page.route('http://127.0.0.1:18080/**', async (route) => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    const headers = {
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Headers': 'Authorization, Content-Type',
      'Access-Control-Allow-Methods': 'GET, POST, PUT, PATCH, DELETE, OPTIONS',
    }
    const send = (
      code: number,
      body: unknown,
      contentType = 'application/json',
    ) =>
      route.fulfill({
        status: code,
        contentType,
        headers,
        body: code === 204 ? undefined : JSON.stringify(body),
      })
    if (request.method() === 'OPTIONS') return send(204, null)
    if (path === '/auth/me')
      return send(200, {
        id: 7,
        name: 'Gestora',
        email: 'gestora@example.com',
        administrator: false,
        sectorIds: [1],
        allocations: [
          {
            sectorId: 1,
            roleId: 1,
            roleName: 'Gestor de Setor',
            permissions: ['MANAGE_SECTOR'],
          },
        ],
      })
    if (path === '/inventory/user-inventories') return send(200, [inventory])
    if (path === '/inventory/1')
      return send(200, { inventory, canFinalize: true })
    if (path === '/inventory/inventory-items') return send(200, [])
    if (path === '/item/1' && request.method() === 'PUT') {
      calls.updates.push(request.postDataJSON())
      if (conflict)
        return send(
          409,
          { title: 'Conflict', status: 409, detail: conflict },
          'application/problem+json',
        )
      item = { ...item, ...request.postDataJSON(), price: 'R$ 700,50' }
      return send(200, item)
    }
    if (path === '/item/1') return send(200, item)
    if (path === '/sectors')
      return send(200, [{ id: 1, name: 'Setor A', code: null, active: true }])
    return send(200, [])
  })
  return calls
}

const openEdit = async (page: Page) => {
  await page.goto('/inventory/1/item/1')
  await expect(page.getByText('R$ 600,00')).toBeVisible()
  await page.getByRole('button', { name: 'Editar item', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: 'Editar item', exact: true })
  await expect(dialog).toBeVisible()
  return dialog
}

test.describe('editar item', () => {
  test('o valor formatado da API não bloqueia o salvamento e vai como número', async ({
    page,
  }) => {
    const calls = await setup(page)
    const dialog = await openEdit(page)

    await expect(dialog.getByLabel('Valor (R$)')).toHaveValue('600,00')
    await dialog.getByLabel('Descrição').fill('Mesa grande')
    await dialog
      .getByRole('button', { name: 'Salvar item', exact: true })
      .click()

    await expect(dialog).toHaveCount(0)
    expect(calls.updates).toHaveLength(1)
    expect(calls.updates[0]).toMatchObject({
      code: 'PAT-1',
      description: 'Mesa grande',
      price: 600,
    })
    await expect(page.getByText('R$ 700,50')).toBeVisible()
  })

  test('valor digitado inválido continua barrado no formulário', async ({
    page,
  }) => {
    const calls = await setup(page)
    const dialog = await openEdit(page)

    await dialog.getByLabel('Valor (R$)').fill('abc')
    await dialog
      .getByRole('button', { name: 'Salvar item', exact: true })
      .click()

    await expect(
      dialog.getByText('Informe um valor válido, maior ou igual a zero.'),
    ).toBeVisible()
    expect(calls.updates).toHaveLength(0)
  })

  test('código duplicado mostra o motivo que o servidor informou', async ({
    page,
  }) => {
    const calls = await setup(page, DUPLICATE)
    const dialog = await openEdit(page)

    await dialog.getByLabel('Código').fill('PAT-2')
    await dialog
      .getByRole('button', { name: 'Salvar item', exact: true })
      .click()

    await expect(dialog.getByText(DUPLICATE)).toBeVisible()
    await expect(
      dialog.getByText('Informe um valor válido, maior ou igual a zero.'),
    ).toHaveCount(0)
    expect(calls.updates).toHaveLength(1)
    expect(calls.updates[0]).toMatchObject({ code: 'PAT-2', price: 600 })
  })
})
