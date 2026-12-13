import { expect, test, type Page } from './fixtures'
import { item, mockApi, room } from './mock-api'
import { pickOption } from './select'

// Caminhos de erro e estados alternativos da página do item: o que a pessoa vê quando o servidor
// recusa, quando faltam dados e quando o setor tem salas.
const openEdit = async (page: Page) => {
  await page.goto('/inventory/1/item/1')
  await page.getByRole('button', { name: 'Editar item' }).click()
  return page.getByRole('dialog', { name: 'Editar item' })
}

const openNotes = async (page: Page) => {
  await page.goto('/inventory/1/item/1')
  await page.getByRole('button', { name: 'Editar observações' }).click()
  return page.getByRole('dialog', { name: 'Editar observações' })
}

test.describe('carregamento e campos vazios', () => {
  test('item que não carrega mostra o erro', async ({ page }) => {
    await mockApi(page, { routes: { 'GET /item/1': [404, {}] } })
    await page.goto('/inventory/1/item/1')
    await expect(
      page.getByText('Não foi possível carregar o item.'),
    ).toBeVisible()
  })

  test('campos vazios aparecem como não informados', async ({ page }) => {
    await mockApi(page, {
      routes: {
        'GET /item/1': [
          200,
          {
            ...item,
            description: null,
            responsible: '',
            locale: null,
            observations: null,
          },
        ],
      },
    })
    await page.goto('/inventory/1/item/1')
    await expect(page.getByText('Não informado')).toHaveCount(3)
    await expect(page.getByText('Nenhuma observação registrada.')).toBeVisible()
    const dialog = await openEdit(page)
    await expect(dialog.getByLabel('Descrição')).toHaveValue('')
  })

  test('item validado mostra a sala encontrada e a divergência', async ({
    page,
  }) => {
    await mockApi(page, {
      routes: {
        'GET /item/1': [
          200,
          {
            ...item,
            isValid: true,
            validationStatus: 'VALIDADO',
            foundRoomName: 'Sala 9',
            divergent: true,
          },
        ],
      },
    })
    await page.goto('/inventory/1/item/1')
    await expect(page.getByText('Sala 9')).toBeVisible()
    await expect(page.getByText('Divergente')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Editar item' })).toHaveCount(
      0,
    )
  })
})

test.describe('edição do item', () => {
  test('valor inválido não é enviado e cancelar fecha', async ({ page }) => {
    const calls = await mockApi(page)
    const dialog = await openEdit(page)
    await dialog.getByLabel('Valor (R$)').fill('abc')
    await dialog.getByRole('button', { name: 'Salvar item' }).click()
    await expect(
      dialog.getByText('Informe um valor válido, maior ou igual a zero.'),
    ).toBeVisible()
    expect(calls.filter((call) => call.method === 'PUT')).toHaveLength(0)
    await dialog.getByRole('button', { name: 'Cancelar' }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  for (const [name, reply, message] of [
    [
      'motivo do servidor',
      [409, { detail: 'Código já usado.' }],
      'Código já usado.',
    ],
    ['403', [403, {}], /não permite esta alteração/],
    ['409 sem motivo', [409, {}], /só é possível registrar observações/],
    ['500', [500, {}], 'Não foi possível salvar o item. Tente novamente.'],
  ] as const) {
    test(`erro ao salvar: ${name}`, async ({ page }) => {
      await mockApi(page, { routes: { 'PUT /item/1': [...reply] } })
      const dialog = await openEdit(page)
      await dialog.getByRole('button', { name: 'Salvar item' }).click()
      await expect(dialog.getByText(message)).toBeVisible()
    })
  }

  test('sem salas o local é texto livre e vai junto', async ({ page }) => {
    const calls = await mockApi(page, {
      routes: { 'PUT /item/1': [200, { ...item, description: 'Cadeira' }] },
    })
    const dialog = await openEdit(page)
    await dialog.getByLabel('Código patrimonial').fill(' PAT-2 ')
    await dialog.getByLabel('Descrição').fill('Cadeira')
    await dialog.getByLabel('Carga (responsável)').fill('João')
    await dialog.getByLabel('Sala / Local').fill('Depósito')
    await dialog.getByRole('button', { name: 'Salvar item' }).click()
    await expect(page.getByText('Item atualizado com sucesso.')).toBeVisible()
    expect(calls.find((call) => call.method === 'PUT')?.body).toMatchObject({
      code: 'PAT-2',
      locale: 'Depósito',
      roomId: null,
      price: 10,
    })
  })

  test('com salas a sala é escolhida na lista', async ({ page }) => {
    const calls = await mockApi(page, {
      routes: {
        'GET /sectors/1/rooms': [200, [room(4, 'Sala 4'), room(5, 'Sala 5')]],
        'PUT /item/1': [200, item],
      },
    })
    const dialog = await openEdit(page)
    await pickOption(
      dialog.getByRole('combobox', { name: 'Sala cadastrada' }),
      'Sala 5',
    )
    await dialog.getByRole('button', { name: 'Salvar item' }).click()
    await expect(page.getByText('Item atualizado com sucesso.')).toBeVisible()
    expect(calls.find((call) => call.method === 'PUT')?.body).toMatchObject({
      roomId: 5,
      locale: 'Sala 1',
    })
  })
})

test.describe('observações e não localizado', () => {
  test('editar, excluir com confirmação e salvar', async ({ page }) => {
    const notes = [
      { id: 1, content: 'Primeira' },
      { id: 2, content: 'Segunda' },
      { id: 3, content: 'Terceira' },
    ]
    const calls = await mockApi(page, {
      routes: {
        'GET /item/1': [200, { ...item, observations: notes }],
        'PATCH /item/1/notes': [200, item],
      },
    })
    const dialog = await openNotes(page)
    const edit = dialog.getByRole('button', { name: 'Editar', exact: true })
    const remove = dialog.getByRole('button', { name: 'Excluir', exact: true })
    const confirm = page.getByRole('button', { name: 'Excluir observação' })

    // Excluir a nota anterior à que está em edição desloca o índice de edição.
    await edit.nth(2).click()
    await dialog.getByLabel('Texto da observação').fill('Terceira revisada')
    await remove.first().click()
    await confirm.click()
    await expect(dialog.getByLabel('Texto da observação')).toHaveValue(
      'Terceira revisada',
    )
    // Excluir a própria nota em edição sai do modo de edição.
    await remove.nth(1).click()
    await confirm.click()
    await expect(dialog.getByLabel('Texto da observação')).toHaveCount(0)

    await edit.click()
    await dialog.getByLabel('Texto da observação').fill('   ')
    await expect(
      dialog.getByRole('button', { name: 'Salvar observações' }),
    ).toBeDisabled()
    await dialog.getByLabel('Texto da observação').fill(' Final ')
    await dialog.getByRole('button', { name: 'Concluir edição' }).click()
    await dialog.getByRole('button', { name: 'Salvar observações' }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
    expect(calls.find((call) => call.method === 'PATCH')?.body).toEqual([
      { id: 2, content: 'Final' },
    ])
  })

  test('erro ao salvar observações mantém o modal', async ({ page }) => {
    await mockApi(page, { routes: { 'PATCH /item/1/notes': [500, {}] } })
    const dialog = await openNotes(page)
    await expect(dialog.getByText(/Nenhuma observação/)).toBeVisible()
    await dialog.getByRole('textbox', { name: 'Nova observação' }).fill('Nota')
    await dialog.getByRole('button', { name: 'Adicionar à lista' }).click()
    await dialog.getByRole('button', { name: 'Salvar observações' }).click()
    await expect(
      dialog.getByText('Não foi possível salvar as observações.'),
    ).toBeVisible()
    await dialog.getByRole('button', { name: 'Fechar modal' }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  test('conflito sem conseguir recarregar ainda avisa', async ({ page }) => {
    let saved = false
    await mockApi(page, {
      routes: {
        // Depois do conflito a recarga falha.
        'GET /item/1': () => (saved ? [500, {}] : [200, item]),
        'PATCH /item/1/notes': () => {
          saved = true
          return [409, {}]
        },
      },
    })
    const dialog = await openNotes(page)
    await dialog.getByRole('textbox', { name: 'Nova observação' }).fill('Nota')
    await dialog.getByRole('button', { name: 'Salvar observações' }).click()
    await expect(dialog.getByText(/Outra pessoa alterou/)).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
  })

  for (const [status, message] of [
    [400, 'Informe o motivo, com até 255 caracteres.'],
    [403, /não permite marcar itens/],
    [500, 'Não foi possível marcar o item. Tente novamente.'],
  ] as const) {
    test(`marcar como não localizado com erro ${status}`, async ({ page }) => {
      await mockApi(page, {
        routes: { 'PATCH /item/1/not-found': [status, {}] },
      })
      await page.goto('/inventory/1/item/1')
      await page
        .getByRole('button', { name: 'Marcar como não localizado' })
        .click()
      const dialog = page.getByRole('dialog', {
        name: 'Marcar como não localizado',
      })
      await dialog.getByLabel('Motivo').fill('Não está na sala')
      await dialog
        .getByRole('button', { name: 'Marcar como não localizado' })
        .click()
      await expect(dialog.getByText(message)).toBeVisible()
      await page.keyboard.press('Escape')
      await expect(page.getByRole('dialog')).toHaveCount(0)
    })
  }
})
