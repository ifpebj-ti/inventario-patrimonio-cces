import { expect, test, type Page } from './fixtures'
import { inventory, item, me, mockApi, room, sector } from './mock-api'
import { pickOption } from './select'

// Casos de borda: respostas em formatos alternativos, códigos lidos de formas diferentes,
// relatórios de importação inconsistentes e diálogos que não fecham durante o envio.
const items = [
  item,
  { ...item, id: 2, code: '00052', qrCode: 'uuid-2', divergent: true },
  { ...item, id: 3, code: '' },
]

const scan = async (page: Page, code: string) => {
  await page.getByRole('button', { name: 'Escanear ou digitar código' }).click()
  const dialog = page.getByRole('dialog', { name: /Scanner/ })
  await dialog.getByLabel('Código patrimonial').fill(code)
  await dialog.getByRole('button', { name: 'Buscar item' }).click()
}

const openInventory = async (
  page: Page,
  options: Parameters<typeof mockApi>[1] = {},
) => {
  await mockApi(page, {
    ...options,
    routes: {
      'GET /inventory/inventory-items': [200, items],
      ...options.routes,
    },
  })
  await page.goto('/inventory/1')
  await expect(
    page.getByText('PAT-1').filter({ visible: true }).first(),
  ).toBeVisible()
}

const slow = async () => {
  await new Promise((resolve) => setTimeout(resolve, 1200))
}

test.describe('leitura do código', () => {
  for (const code of [
    '52',
    'uuid-2',
    'https://x.test/item/00052',
    'N-000',
    '999999',
  ]) {
    test(`leitura de ${code}`, async ({ page }) => {
      await openInventory(page, {
        routes: { 'PUT /item/2': [204], 'PUT /item/1': [204] },
      })
      await scan(page, code)
      await expect(page.locator('[data-sonner-toast]').first()).toBeVisible()
    })
  }

  test('setor com salas filtra divergentes e pede a sala', async ({ page }) => {
    await openInventory(page, {
      routes: { 'GET /sectors/1/rooms': [200, [room(1, 'Sala 1')]] },
    })
    await page.getByLabel(/Mostrar só divergentes/).check()
    await page.getByLabel(/Mostrar só divergentes/).uncheck()
    await scan(page, 'PAT-1')
    await expect(page.getByText('Confirme a sala.')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })
})

test('planilha exportada de inventário sem nome válido usa o número', async ({
  page,
}) => {
  await openInventory(page, {
    routes: {
      'GET /inventory/1': [
        200,
        { inventory: { ...inventory, name: '...' }, canFinalize: false },
      ],
      'GET /item/export-sheet': [200, 'x'],
    },
  })
  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Exportar planilha Excel' }).click()
  expect((await download).suggestedFilename()).toContain('inventario-1')
})

test('envio por e-mail valida, segura o diálogo e mostra a falha', async ({
  page,
}) => {
  let status = 500
  await openInventory(page, {
    routes: {
      'POST /item/send-email-sheet': async () => {
        await slow()
        return [status, {}]
      },
    },
  })
  await page.getByRole('button', { name: 'Enviar planilha por e-mail' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Destinatário').fill('a@b')
  await dialog.getByLabel('Assunto').fill('Inventário')
  const send = dialog.getByRole('button', { name: /^Enviar/ }).last()
  await send.click()
  await expect(dialog.getByRole('alert')).toBeVisible()
  await dialog.getByLabel('Destinatário').fill('a@example.com')
  await send.click()
  await page.keyboard.press('Escape')
  await expect(dialog.getByRole('alert')).toBeVisible()
  status = 200
  await send.click()
  await expect(dialog).toHaveCount(0)
})

test.describe('importação', () => {
  const file = {
    name: 'itens.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from('codigo;descricao\n1;Mesa\n'),
  }
  const replies: [string, number, unknown][] = [
    ['sem confirmação', 200, {}],
    [
      'sem item importado',
      201,
      { totalProcessed: 0, successes: 0, failures: 0, failedItems: [] },
    ],
    [
      'com falhas',
      201,
      { totalProcessed: 2, successes: 1, failures: 1, failedItems: [] },
    ],
    [
      'com uma sala nova',
      201,
      {
        totalProcessed: 1,
        successes: 1,
        failures: 0,
        failedItems: [],
        createdRooms: 1,
      },
    ],
    [
      'com salas novas',
      201,
      {
        totalProcessed: 2,
        successes: 2,
        failures: 0,
        failedItems: [],
        createdRooms: 2,
      },
    ],
  ]

  for (const [name, status, body] of replies) {
    test(`resposta ${name}`, async ({ page }) => {
      await mockApi(page, {
        routes: {
          'GET /inventory/inventory-items': [200, []],
          'POST /inventory/validate-sheet': [
            200,
            { message: 'ok', newRooms: ['Sala 9'], existingRooms: [] },
          ],
          'POST /inventory/add-items': [status, body],
        },
      })
      await page.clock.install()
      await page.goto('/inventory/1')
      const input = page.getByLabel('Arquivo CSV')
      await expect(input).toBeEnabled()
      await input.setInputFiles(file)
      await page.getByRole('button', { name: 'Processar' }).click()
      await expect(page.locator('[data-sonner-toast]').first()).toBeVisible()
      if (name.includes('sala')) {
        await page.clock.fastForward(9000)
        await expect(page.getByText('itens.csv')).toHaveCount(0)
      }
    })
  }
})

test.describe('lista de inventários em outros formatos', () => {
  for (const [name, body] of [
    ['data', { data: [inventory] }],
    ['inventories', { inventories: [inventory] }],
    ['desconhecido', { total: 0 }],
  ] as const) {
    test(`formato ${name}`, async ({ page }) => {
      const calls = await mockApi(page, {
        routes: { 'GET /inventory/user-inventories': [200, body] },
      })
      await page.goto('/inventory')
      await expect(
        page.getByRole('heading', { name: /Inventários/ }).first(),
      ).toBeVisible()
      const before = calls.length
      await page.evaluate(() => {
        window.dispatchEvent(new Event('focus'))
        window.dispatchEvent(new Event('inventarium-inventories-updated'))
      })
      await expect.poll(() => calls.length).toBeGreaterThan(before)
    })
  }
})

test('usuário sem alocações nem e-mail ainda navega', async ({ page }) => {
  const bare = { ...me('consult'), email: '' }
  await mockApi(page, {
    routes: {
      'GET /auth/me': [200, { ...bare, sectorIds: [], allocations: [] }],
    },
  })
  await page.goto('/users')
  await expect(page.getByText('Acesso restrito')).toBeVisible()
})

test.describe('diálogos não fecham durante o envio', () => {
  test('setor: alterações contadas e envio em andamento', async ({ page }) => {
    await mockApi(page, {
      role: 'admin',
      routes: {
        'GET /sectors': [200, [{ ...sector, deletable: true }]],
        'PUT /sectors/1': async () => {
          await slow()
          return [200, sector]
        },
      },
    })
    await page.goto('/sectors')
    await page.getByRole('button', { name: 'Expandir filtros' }).click()
    await pickOption(
      page.getByRole('combobox', { name: 'Situação' }),
      'Inativos',
    )
    await page.getByRole('button', { name: /Remover filtro Inativos/ }).click()
    await page.getByRole('button', { name: 'Editar' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel('Nome do setor').fill('Outro')
    await expect(dialog.getByText('1 alteração pendente')).toBeVisible()
    await dialog.getByLabel('Código (opcional)').fill('X1')
    await expect(dialog.getByText('2 alterações pendentes')).toBeVisible()
    await dialog.getByRole('button', { name: /Salvar/ }).click()
    await page.keyboard.press('Escape')
    await expect(dialog).toBeVisible()
    await expect(dialog).toHaveCount(0)
  })

  test('cargo sem descrição: busca, alterações e envio', async ({ page }) => {
    const role = {
      id: 2,
      name: 'Consulta',
      description: null,
      permissionIds: [],
      management: false,
    }
    await mockApi(page, {
      role: 'admin',
      routes: {
        'GET /roles': [200, [role]],
        'GET /permissions': [
          200,
          [
            { id: 3, name: 'VIEW_SECTOR', description: null },
            { id: 4, name: 'OUTRA', description: 'Outra' },
          ],
        ],
        'PUT /roles/2': async () => {
          await slow()
          return [200, role]
        },
      },
    })
    await page.goto('/roles')
    await page.getByRole('button', { name: 'Editar cargo Consulta' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel(/Nome/).fill('Leitura')
    await expect(dialog.getByText('1 alteração pendente')).toBeVisible()
    await dialog.getByRole('checkbox').first().check()
    await expect(dialog.getByText('2 alterações pendentes')).toBeVisible()
    await dialog.getByRole('button', { name: /Salvar/ }).click()
    await page.keyboard.press('Escape')
    await expect(dialog).toBeVisible()
  })
})
