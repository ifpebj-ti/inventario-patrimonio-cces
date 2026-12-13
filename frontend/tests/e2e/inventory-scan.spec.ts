import { expect, test, type Page } from './fixtures'
import { inventory, item, mockApi, room } from './mock-api'
import { pickOption } from './select'

// Leitura de código no inventário (digitação manual), a gaveta que ela abre e as ações da tela:
// apagar item, limpar, exportar e enviar a planilha.
const items = [
  item,
  { ...item, id: 2, code: '0052', description: 'Cadeira' },
  {
    ...item,
    id: 3,
    code: 'PAT-3',
    validationStatus: 'NAO_LOCALIZADO',
  },
]

const scan = async (page: Page, code: string) => {
  await page.getByRole('button', { name: 'Escanear ou digitar código' }).click()
  const dialog = page.getByRole('dialog', { name: /Scanner/ })
  await dialog.getByLabel('Código patrimonial').fill(code)
  await dialog.getByRole('button', { name: 'Buscar item' }).click()
  await expect(dialog).toHaveCount(0)
}

const drawer = (page: Page) => page.getByRole('dialog')

const open = async (page: Page, routes: Parameters<typeof mockApi>[1] = {}) => {
  const calls = await mockApi(page, {
    ...routes,
    routes: {
      'GET /inventory/inventory-items': [200, items],
      ...routes.routes,
    },
  })
  await page.goto('/inventory/1')
  await expect(
    page.getByText('PAT-1').filter({ visible: true }).first(),
  ).toBeVisible()
  return calls
}

test.describe('leitura de código', () => {
  test('valida o item e a gaveta grava observações', async ({ page }) => {
    const verified = { ...item, isValid: true, validationStatus: 'VALIDADO' }
    const calls = await open(page, {
      routes: {
        'PUT /item/1': [200, verified],
        'PATCH /item/1/notes': [200, verified],
      },
    })
    await scan(page, 'pat-1')
    await expect(page.getByText('Patrimônio "PAT-1" verificado!')).toBeVisible()

    const sheet = drawer(page)
    await expect(sheet.getByText('Item conferido fisicamente')).toBeVisible()
    await sheet
      .getByRole('textbox', { name: 'Nova observação' })
      .fill('Riscada')
    await sheet
      .getByRole('button', { name: 'Adicionar observação à lista' })
      .click()
    await sheet.getByRole('textbox', { name: 'Nova observação' }).fill('Torta')
    await sheet
      .getByRole('button', { name: 'Adicionar observação à lista' })
      .click()
    await sheet
      .getByRole('button', { name: 'Deletar observação' })
      .first()
      .click()
    await page.getByRole('button', { name: 'Excluir observação' }).click()
    await sheet.getByRole('textbox', { name: 'Nova observação' }).fill('Solta')
    await sheet.getByRole('button', { name: 'Salvar' }).click()

    await expect(page.getByText('Patrimônio PAT-1 atualizado!')).toBeVisible()
    expect(calls.find((call) => call.method === 'PATCH')?.body).toEqual([
      { id: null, content: 'Torta' },
      { id: null, content: 'Solta' },
    ])
  })

  test('código com zeros, id ou endereço encontra o item', async ({ page }) => {
    await open(page, { routes: { 'PUT /item/2': [200, items[1]] } })
    await scan(page, '52')
    await expect(page.getByText('Patrimônio "0052" verificado!')).toBeVisible()
    await drawer(page).getByRole('button', { name: 'Fechar gaveta' }).click()
    await scan(page, 'https://exemplo.test/itens/2')
    await expect(drawer(page).getByText('0052')).toBeVisible()
  })

  test('código desconhecido avisa', async ({ page }) => {
    await open(page)
    await scan(page, 'NAO-EXISTE-99')
    await expect(page.getByText(/não pertence a este inventário/)).toBeVisible()
  })

  test('item não localizado não é validado pela leitura', async ({ page }) => {
    const calls = await open(page)
    await scan(page, 'PAT-3')
    await expect(
      page.getByText(/está marcado como não localizado/),
    ).toBeVisible()
    const sheet = drawer(page)
    await expect(
      sheet.getByRole('button', { name: 'Não localizado' }),
    ).toBeDisabled()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
    expect(calls.filter((call) => call.method === 'PUT')).toHaveLength(0)
  })

  test('falha ao gravar a verificação avisa e a gaveta trata o erro', async ({
    page,
  }) => {
    await open(page, { routes: { 'PUT /item/1': [500, {}] } })
    await scan(page, 'PAT-1')
    await expect(
      page.getByText('Erro ao salvar verificação no servidor.'),
    ).toBeVisible()
    const sheet = drawer(page)
    await sheet.getByRole('button', { name: 'Verificado' }).click()
    await expect(sheet.getByText('Pendente de conferência')).toBeVisible()
    await sheet.getByRole('button', { name: 'Salvar' }).click()
    await expect(
      page.getByText('Não foi possível salvar o item.'),
    ).toBeVisible()
  })

  test('conflito e erro nas observações pela gaveta', async ({ page }) => {
    let status = 409
    await open(page, {
      routes: {
        'PUT /item/1': [200, item],
        'PATCH /item/1/notes': () => [status, {}],
      },
    })
    await scan(page, 'PAT-1')
    const sheet = drawer(page)
    await sheet.getByRole('textbox', { name: 'Nova observação' }).fill('Nota')
    await sheet.getByRole('button', { name: 'Salvar' }).click()
    await expect(page.getByText(/Outra pessoa alterou/)).toBeVisible()
    status = 500
    await sheet.getByRole('textbox', { name: 'Nova observação' }).fill('Outra')
    await sheet.getByRole('button', { name: 'Salvar' }).click()
    await expect(
      page.getByText('Não foi possível salvar o item.'),
    ).toBeVisible()
  })

  test('com salas a gaveta pede a sala e marca a divergência', async ({
    page,
  }) => {
    const roomed = {
      ...item,
      roomId: 4,
      roomName: 'Sala 4',
      description: '',
    }
    const calls = await open(page, {
      routes: {
        'GET /sectors/1/rooms': [200, [room(4, 'Sala 4'), room(5, 'Sala 5')]],
        'GET /inventory/inventory-items': [
          200,
          [roomed, { ...item, id: 2, code: 'PAT-2' }],
        ],
        'PUT /item/1': [200, { ...roomed, isValid: true, divergent: true }],
      },
    })
    await scan(page, 'PAT-2')
    let sheet = drawer(page)
    await expect(sheet.getByText('Escolha a sala para validar')).toBeVisible()
    await expect(sheet.getByText('não tem sala cadastrada')).toBeVisible()
    await sheet.getByRole('button', { name: 'Fechar gaveta' }).click()

    await scan(page, 'PAT-1')
    sheet = drawer(page)
    await expect(sheet.getByText('Sala cadastrada: Sala 4.')).toBeVisible()
    await pickOption(
      sheet.getByRole('combobox', { name: 'Sala em que o item está' }),
      'Sala 5',
    )
    await expect(sheet.getByRole('alert')).toContainText('Divergente')
    await sheet.getByRole('button', { name: 'Validar item' }).click()
    await expect(page.getByText('Patrimônio PAT-1 atualizado!')).toBeVisible()
    expect(calls.find((call) => call.method === 'PUT')?.body).toMatchObject({
      foundRoomId: 5,
    })
    await page.getByLabel(/Mostrar só divergentes/).check()
    await expect(page.getByText('PAT-2')).toHaveCount(0)
  })

  test('item já validado em outra sala mostra o registro', async ({ page }) => {
    await open(page, {
      routes: {
        'GET /sectors/1/rooms': [200, [room(4, 'Sala 4')]],
        'GET /inventory/inventory-items': [
          200,
          [
            {
              ...item,
              isValid: true,
              validationStatus: 'VALIDADO',
              roomId: 4,
              foundRoomId: 4,
            },
          ],
        ],
      },
    })
    await scan(page, 'PAT-1')
    await expect(
      drawer(page).getByText('Sala registrada na validação.'),
    ).toBeVisible()
  })

  test('com a câmera disponível o leitor mostra a mira', async ({
    browser,
  }) => {
    const context = await browser.newContext({ permissions: ['camera'] })
    const page = await context.newPage()
    await open(page)
    await page
      .getByRole('button', { name: 'Escanear ou digitar código' })
      .click()
    const dialog = page.getByRole('dialog', { name: /Scanner/ })
    await expect(dialog.getByText('Acessando câmera...')).toHaveCount(0)
    await dialog.getByRole('button', { name: 'Fechar scanner' }).click()
    await expect(dialog).toHaveCount(0)
    await context.close()
  })
})

test.describe('ações do inventário', () => {
  test('apagar item: sucesso, conflito e falha', async ({ page }) => {
    let reply: [number, unknown] = [409, { detail: 'Item tem histórico.' }]
    await open(page, {
      routes: { 'DELETE /inventory/delete-item': () => reply },
    })
    const remove = async () => {
      await page
        .getByRole('button', { name: /(Deletar|Excluir).*PAT-1/ })
        .first()
        .click()
      await page.getByRole('button', { name: 'Sim, deletar' }).click()
    }
    await remove()
    await expect(page.getByText('Item tem histórico.')).toBeVisible()
    reply = [500, {}]
    await remove()
    await expect(page.getByText('Falha ao deletar o item.')).toBeVisible()
    reply = [204, null]
    await remove()
    await expect(
      page.getByText('Item "PAT-1" deletado com sucesso!'),
    ).toBeVisible()
  })

  test('exportar usa o nome do inventário e falha não quebra a tela', async ({
    page,
  }) => {
    let fail = false
    await open(page, {
      routes: {
        'GET /inventory/1': [
          200,
          {
            inventory: { ...inventory, name: 'A/B: 2026.' },
            canFinalize: false,
          },
        ],
        'GET /item/export-sheet': () => (fail ? [500, {}] : [200, 'x']),
      },
    })
    const button = page
      .getByRole('button', { name: /Exportar|Planilha/ })
      .last()
    const download = page.waitForEvent('download')
    await page.getByRole('button', { name: /Exportar/ }).click()
    expect((await download).suggestedFilename()).toBe('A_B_ 2026.xlsx')
    fail = true
    await page.getByRole('button', { name: /Exportar/ }).click()
    await expect(button).toBeVisible()
  })

  for (const [status, message] of [
    [400, /domínio não permitido/],
    [403, /não permite enviar/],
    [429, /Muitos envios/],
    [502, /servidor de e-mail não aceitou/],
    [500, 'Não foi possível enviar.'],
    [200, 'Planilha enviada por e-mail.'],
  ] as const) {
    test(`enviar planilha por e-mail: ${status}`, async ({ page }) => {
      await open(page, {
        routes: { 'POST /item/send-email-sheet': [status, {}] },
      })
      await page.getByRole('button', { name: /e-?mail/i }).click()
      const dialog = page.getByRole('dialog')
      await dialog.getByLabel('Destinatário').fill('a@ifpe.edu.br')
      await dialog.getByLabel('Assunto').fill('Inventário')
      await dialog.getByRole('button', { name: /^Enviar/ }).click()
      await expect(page.getByText(message)).toBeVisible()
    })
  }

  test('limpar inventário: falha e sucesso', async ({ page }) => {
    let fail = true
    let empty = false
    await open(page, {
      routes: {
        'GET /inventory/inventory-items': () => [200, empty ? [] : items],
        'DELETE /inventory/clear-items': () => {
          if (fail) return [409, { detail: 'Inventário finalizado.' }]
          empty = true
          return [200, { message: 'Itens removidos.', removed: 3 }]
        },
      },
    })
    const clear = page.getByRole('button', { name: /Limpar/ })
    await clear.click()
    await page.getByRole('button', { name: 'Sim, limpar inventário' }).click()
    await expect(page.getByText('Inventário finalizado.')).toBeVisible()
    fail = false
    await page.getByRole('button', { name: 'Sim, limpar inventário' }).click()
    await expect(page.getByText('Itens removidos.')).toBeVisible()
    await expect(
      page.getByRole('button', { name: 'Inventário já está vazio' }),
    ).toBeVisible()
  })

  test('itens que não carregam deixam a lista vazia', async ({ page }) => {
    await mockApi(page, {
      routes: { 'GET /inventory/inventory-items': [500, {}] },
    })
    await page.goto('/inventory/1')
    await expect(page.getByText('PAT-1')).toHaveCount(0)
    await expect(
      page.getByRole('region', { name: 'Situação do inventário' }),
    ).toBeVisible()
  })
})
