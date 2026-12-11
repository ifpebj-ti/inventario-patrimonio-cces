import { expect, test, type Page } from '@playwright/test'
import { NOTES_CONFLICT_MESSAGE } from '../../src/services/item'

// Observações do item com versão (FIN-13): o PATCH leva a versão que a tela viu no If-Match e, se
// outra pessoa salvou antes (409), a tela recarrega, avisa e mostra a lista atual. O servidor é
// coberto nos testes de Java; aqui conferimos o que a interface envia e mostra.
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

type Notes = { id: number; content: string }[]

type Calls = { patches: { ifMatch: string | undefined; body: Notes }[] }

const setup = async (
  page: Page,
  options: { conflictOnFirstPatch?: boolean } = {},
): Promise<Calls> => {
  const calls: Calls = { patches: [] }
  // Estado "do servidor": a versão e as observações vigentes.
  let version = 3
  let notes: Notes = [{ id: 1, content: 'Antiga' }]
  let conflictPending = options.conflictOnFirstPatch ?? false
  const item = () => ({
    id: 1,
    code: 'PAT-1',
    description: 'Mesa',
    responsible: 'Maria',
    price: 'R$ 10,00',
    locale: 'Sala 1',
    isValid: false,
    validationStatus: 'PENDENTE',
    observations: notes,
    notesVersion: version,
  })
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
    const send = (code: number, body: unknown) =>
      route.fulfill({
        status: code,
        contentType: 'application/json',
        headers: {
          'Access-Control-Allow-Origin': '*',
          'Access-Control-Allow-Headers':
            'Authorization, Content-Type, If-Match',
          'Access-Control-Allow-Methods':
            'GET, POST, PUT, PATCH, DELETE, OPTIONS',
        },
        body: code === 204 ? undefined : JSON.stringify(body),
      })
    if (request.method() === 'OPTIONS') return send(204, null)
    if (path === '/auth/me')
      return send(200, {
        id: 7,
        name: 'Pessoa',
        email: 'pessoa@example.com',
        administrator: false,
        sectorIds: [1],
        allocations: [
          {
            sectorId: 1,
            roleId: 2,
            roleName: 'Operador de Campo',
            permissions: ['MANAGE_ITEM'],
          },
        ],
      })
    if (path === '/inventory/user-inventories') return send(200, [inventory])
    if (path === '/inventory/1')
      return send(200, { inventory, canFinalize: false })
    if (path === '/inventory/inventory-items') return send(200, [])
    if (path === '/item/1/notes' && request.method() === 'PATCH') {
      const ifMatch = request.headers()['if-match']
      const body = request.postDataJSON() as Notes
      calls.patches.push({ ifMatch, body })
      if (conflictPending) {
        // Outra pessoa salvou antes: o servidor já está na versão 4 com a nota dela.
        conflictPending = false
        version = 4
        notes = [{ id: 2, content: 'Nota da outra pessoa' }]
        return send(409, { status: 409, detail: 'alteradas por outra pessoa' })
      }
      if (ifMatch !== `"${version}"`) return send(409, { status: 409 })
      notes = body.map((note, index) => ({ ...note, id: 100 + index }))
      version += 1
      return send(200, item())
    }
    if (path === '/item/1') return send(200, item())
    if (path === '/sectors')
      return send(200, [{ id: 1, name: 'Setor A', code: null, active: true }])
    return send(200, [])
  })
  return calls
}

const openNotes = async (page: Page) => {
  await page.goto('/inventory/1/item/1')
  await page.getByRole('button', { name: 'Editar observações' }).click()
  const dialog = page.getByRole('dialog', { name: 'Editar observações' })
  await expect(dialog).toBeVisible()
  return dialog
}

test.describe('observações do item com versão', () => {
  test('salvar envia a versão vista no If-Match e a seguinte usa a nova versão', async ({
    page,
  }) => {
    const calls = await setup(page)
    const dialog = await openNotes(page)
    await expect(dialog.getByText('Antiga')).toBeVisible()

    await dialog
      .getByRole('textbox', { name: 'Nova observação' })
      .fill('Primeira')
    await dialog.getByRole('button', { name: 'Salvar observações' }).click()
    await expect(
      page.getByText('Observações atualizadas com sucesso.'),
    ).toBeVisible()
    expect(calls.patches[0].ifMatch).toBe('"3"')
    expect(calls.patches[0].body.map((note) => note.content)).toEqual([
      'Antiga',
      'Primeira',
    ])

    await page.getByRole('button', { name: 'Editar observações' }).click()
    const again = page.getByRole('dialog', { name: 'Editar observações' })
    await again
      .getByRole('textbox', { name: 'Nova observação' })
      .fill('Segunda')
    await again.getByRole('button', { name: 'Salvar observações' }).click()
    await expect.poll(() => calls.patches.length).toBe(2)
    expect(calls.patches[1].ifMatch).toBe('"4"')
  })

  test('conflito (409) avisa, recarrega a lista atual e deixa salvar de novo', async ({
    page,
  }) => {
    const calls = await setup(page, { conflictOnFirstPatch: true })
    const dialog = await openNotes(page)

    await dialog
      .getByRole('textbox', { name: 'Nova observação' })
      .fill('Minha nota')
    await dialog.getByRole('button', { name: 'Salvar observações' }).click()

    await expect(dialog.getByText(NOTES_CONFLICT_MESSAGE)).toBeVisible()
    // A lista passa a ser a atual, com a nota da outra pessoa, e o modal continua aberto.
    await expect(dialog.getByText('Nota da outra pessoa')).toBeVisible()
    await expect(dialog.getByText('Antiga')).toHaveCount(0)
    expect(calls.patches).toHaveLength(1)
    expect(calls.patches[0].ifMatch).toBe('"3"')

    // Conferido, salva de novo, agora com a versão atual.
    await dialog
      .getByRole('textbox', { name: 'Nova observação' })
      .fill('Minha nota')
    await dialog.getByRole('button', { name: 'Salvar observações' }).click()
    await expect(
      page.getByText('Observações atualizadas com sucesso.'),
    ).toBeVisible()
    expect(calls.patches).toHaveLength(2)
    expect(calls.patches[1].ifMatch).toBe('"4"')
    expect(calls.patches[1].body.map((note) => note.content)).toEqual([
      'Nota da outra pessoa',
      'Minha nota',
    ])
  })
})
