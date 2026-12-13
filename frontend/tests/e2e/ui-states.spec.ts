import { expect, test } from './fixtures'
import { inventory, item, mockApi } from './mock-api'
import { pickOption } from './select'

// Dashboard, tabela (ordenação, páginas, cartões no celular), leitor pela câmera e importação.
const today = new Date().toISOString().slice(0, 10)

const dashboardData = [
  { ...inventory, createdAt: today, plannedEndDate: '2000-01-01' },
  {
    ...inventory,
    id: 2,
    name: 'B',
    status: 'CONCLUIDO',
    createdAt: '10/03/2024',
    completedAt: '2024-04-01',
    plannedEndDate: '01/04/2024',
    sectorId: 2,
    sectorName: 'Setor B',
  },
  {
    ...inventory,
    id: 3,
    name: 'C',
    createdAt: null,
    plannedEndDate: null,
    sectorId: null,
    sectorName: null,
  },
]

test.describe('dashboard', () => {
  test('indicadores respondem ao ano e ao setor e levam à lista', async ({
    page,
  }) => {
    await mockApi(page, {
      role: 'admin',
      routes: {
        'GET /inventory/user-inventories': [200, dashboardData],
      },
    })
    await page.goto('/dashboard')
    const total = page.getByRole('button', { name: /Total de inventários/ })
    await expect(total).toContainText('3')
    await pickOption(
      page.getByRole('combobox', { name: 'Ano do dashboard' }),
      '2024',
    )
    await expect(total).toContainText('1')
    await pickOption(
      page.getByRole('combobox', { name: 'Setor do dashboard' }),
      'Setor A',
    )
    await expect(total).toContainText('0')
    await expect(page.getByText('Não há dados de status')).toBeVisible()
    await page.getByRole('button', { name: /^Atrasados/ }).click()
    await expect(page).toHaveURL(/status=VENCIDO/)
    await page.goto('/dashboard')
    await total.click()
    await expect(page).toHaveURL(/\/inventory$/)
  })

  test('falha ao carregar permite tentar de novo', async ({ page }) => {
    let fail = true
    await mockApi(page, {
      role: 'admin',
      routes: {
        'GET /inventory/user-inventories': () => (fail ? [500, {}] : [200, []]),
        'GET /sectors': [500, {}],
      },
    })
    await page.goto('/dashboard')
    const retry = page.getByRole('button', { name: 'Tentar novamente' })
    await expect(retry).toBeVisible()
    fail = false
    await retry.click()
    await expect(page.getByText('Não há dados de status')).toBeVisible()
  })
})

const many = Array.from({ length: 60 }, (_, index) => ({
  ...item,
  id: index + 1,
  code: `C-${String(index + 1).padStart(3, '0')}`,
  description: index === 0 ? '' : 'Mesa',
  responsible: index === 0 ? '' : 'Maria',
  locale: index === 0 ? '' : 'Sala 1',
  price: index === 0 ? '' : index === 1 ? 12.5 : 'R$ 1,00',
  validationStatus: index === 1 ? 'VALIDADO' : 'PENDENTE',
  isValid: index === 1,
}))

test.describe('tabela', () => {
  test('ordena, pagina, filtra e seleciona', async ({ page }) => {
    await mockApi(page, {
      routes: { 'GET /inventory/inventory-items': [200, many] },
    })
    await page.goto('/inventory/1')
    const table = page.getByRole('table')
    await expect(table.getByText('C-001')).toBeVisible()
    await page.getByRole('button', { name: 'Próxima página' }).click()
    await expect(table.getByText('C-051')).toBeVisible()
    await page
      .getByRole('button', { name: 'Página anterior', exact: true })
      .click()
    const code = table.getByRole('button', { name: 'Código' })
    await code.click()
    await code.click()
    await page.getByLabel('Selecionar linha 1', { exact: true }).check()
    await page.getByLabel('Selecionar linha 1', { exact: true }).uncheck()
    await page.getByLabel('Selecionar todos os itens').click()
    await page.getByLabel('Selecionar todos os itens').click()
    await page.getByPlaceholder('Filtrar...').fill('zzzz')
    await expect(table.getByText('C-001')).toHaveCount(0)
    await page.getByPlaceholder('Filtrar...').fill('')
    await table.getByRole('button', { name: /Visualizar C-002/ }).hover()
    await table.getByRole('row', { name: /C-002/ }).dblclick()
    await expect(page).toHaveURL(/\/inventory\/1\/item\/2/)
  })

  test('no celular os cartões têm as mesmas ações', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 800 })
    await mockApi(page, {
      routes: {
        'GET /inventory/inventory-items': [200, many.slice(0, 3)],
      },
    })
    await page.goto('/inventory/1')
    await page.getByLabel('Selecionar item C-001').check()
    await page.getByLabel('Selecionar item C-001').uncheck()
    await page
      .getByRole('button', { name: 'Deletar C-001' })
      .filter({ visible: true })
      .click()
    await page.getByRole('button', { name: 'Cancelar' }).click()
    await page.getByRole('button', { name: 'Ver detalhes' }).first().click()
    await expect(page).toHaveURL(/\/item\/1/)
  })

  test('no celular a lista de inventários mostra status e edição', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 800 })
    await mockApi(page)
    await page.goto('/inventory')
    await page
      .getByRole('button', { name: 'Editar Inventário A' })
      .filter({ visible: true })
      .click()
    await page.getByRole('button', { name: 'Cancelar' }).click()
    await page.getByText('Inventário A').filter({ visible: true }).click()
    await expect(page).toHaveURL(/\/inventory\/1$/)
  })

  test('inventário sem itens', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 800 })
    await mockApi(page, {
      routes: { 'GET /inventory/inventory-items': [200, []] },
    })
    await page.goto('/inventory/1')
    await expect(page.getByText('Nenhum registro encontrado.')).toBeVisible()
  })
})

test.describe('importação', () => {
  const file = {
    name: 'itens.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from('codigo;descricao\n1;Mesa\n'),
  }

  test('salas novas, erros da importação e nova validação', async ({
    page,
  }) => {
    let imports = 0
    await mockApi(page, {
      routes: {
        'GET /inventory/inventory-items': [200, []],
        'POST /inventory/validate-sheet': [
          200,
          {
            message: 'ok',
            newRooms: ['Sala 1', 'Sala 2'],
            existingRooms: ['Sala 3'],
          },
        ],
        'POST /inventory/add-items': () => {
          imports += 1
          return [500, {}]
        },
      },
    })
    await page.goto('/inventory/1')
    await page.getByRole('button', { name: 'Colunas esperadas' }).click()
    await page.keyboard.press('Escape')
    const input = page.getByLabel('Arquivo CSV')
    await expect(input).toBeEnabled()
    await input.setInputFiles(file)
    await expect(page.getByText(/validad|valid/i).first()).toBeVisible()
    await page.getByRole('button', { name: 'Remover' }).click()
    await expect(page.getByText('itens.csv')).toHaveCount(0)

    const transfer = await page.evaluateHandle(() => {
      const data = new DataTransfer()
      data.items.add(new File(['nome\n1\n'], 'ruim.csv'))
      return data
    })
    const drop = page.getByRole('button', {
      name: 'Selecionar ou soltar planilha CSV',
    })
    await drop.dispatchEvent('dragover', { dataTransfer: transfer })
    await drop.dispatchEvent('dragleave', { dataTransfer: transfer })
    await drop.dispatchEvent('drop', { dataTransfer: transfer })
    await expect(page.getByRole('alert').first()).toBeAttached()
    await expect(
      page.getByText('Coluna "Código" não encontrada'),
    ).not.toHaveCount(0)
    await page.getByRole('button', { name: 'Validar novamente' }).click()
    await page.getByRole('button', { name: 'Remover' }).click()
    expect(imports).toBe(0)
  })
})
