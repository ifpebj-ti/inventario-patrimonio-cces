import { expect, test, type Page } from './fixtures'
import { inventory, item, mockApi, room, sector } from './mock-api'

// Diálogos não podem fechar (nem reenviar) enquanto a gravação está em andamento, e os formulários
// de inventário validam o que falta.
const slow = async () => {
  await new Promise((resolve) => setTimeout(resolve, 1500))
}

const pressEscapeWhileBusy = async (page: Page, name: string | RegExp) => {
  const dialog = page.getByRole('dialog', { name })
  await page.keyboard.press('Escape')
  await expect(dialog).toBeVisible()
}

test('editar inventário de setor inativo e com campos vazios', async ({
  page,
}) => {
  const legacy = {
    ...inventory,
    description: '',
    plannedEndDate: null,
    createdAt: null,
  }
  await mockApi(page, {
    routes: {
      'GET /inventory/user-inventories': [200, [legacy]],
      'GET /sectors': [200, [{ ...sector, active: false }]],
    },
  })
  await page.goto('/inventory')
  const edit = page
    .getByRole('button', { name: 'Editar Inventário A', exact: true })
    .filter({ visible: true })
  await edit.click()
  const dialog = page.getByRole('dialog', { name: 'Editar Inventário' })
  await dialog.getByRole('textbox').first().fill('')
  await dialog.getByRole('button', { name: 'Salvar Alterações' }).click()
  await expect(dialog).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
})

test('novo inventário valida os campos e fecha com Escape', async ({
  page,
}) => {
  await mockApi(page)
  await page.goto('/inventory')
  await page
    .getByRole('button', { name: /Novo inventário/i })
    .first()
    .click()
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('button', { name: /Criar|Cadastrar|Salvar/ }).click()
  await expect(dialog).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
})

test('confirmação de exclusão segura o Escape enquanto apaga', async ({
  page,
}) => {
  await mockApi(page, {
    routes: {
      'DELETE /inventory/clear-items': async () => {
        await slow()
        return [200, { message: 'Itens removidos.', removed: 1 }]
      },
    },
  })
  await page.goto('/inventory/1')
  await page
    .getByRole('button', { name: 'Limpar itens sem conferência' })
    .click()
  await page.getByRole('button', { name: 'Sim, limpar inventário' }).click()
  await pressEscapeWhileBusy(page, 'Limpar Inventário')
  await expect(page.getByText('Itens removidos.')).toBeVisible()
})

test('gaveta: notas, exclusão e Escape durante a gravação', async ({
  page,
}) => {
  const noted = { ...item, observations: [{ id: 1, content: 'Antiga' }] }
  await mockApi(page, {
    routes: {
      'GET /inventory/inventory-items': [200, [noted]],
      'PUT /item/1': async () => {
        await slow()
        return [200, noted]
      },
      'PATCH /item/1/notes': [200, noted],
    },
  })
  await page.goto('/inventory/1')
  await page.getByRole('button', { name: 'Escanear ou digitar código' }).click()
  await page.getByLabel('Código patrimonial').fill('PAT-1')
  await page.getByRole('button', { name: 'Buscar item' }).click()
  const sheet = page.getByRole('dialog')
  const note = sheet.getByRole('textbox', { name: 'Nova observação' })
  await note.fill('   ')
  await note.press('Enter')
  await note.fill('Nova')
  await sheet
    .getByRole('button', { name: 'Adicionar observação à lista' })
    .click()
  await sheet
    .getByRole('button', { name: 'Deletar observação' })
    .first()
    .click()
  await page.getByRole('button', { name: 'Excluir observação' }).click()
  await sheet.getByRole('button', { name: 'Salvar' }).click()
  await page.keyboard.press('Escape')
  await expect(sheet).toBeVisible()
  await expect(page.getByText(/atualizado!/)).toBeVisible()
})

test('item: editar e marcar não localizado seguram o Escape', async ({
  page,
}) => {
  const roomed = { ...item, roomId: null }
  await mockApi(page, {
    routes: {
      'GET /item/1': [200, roomed],
      'GET /sectors/1/rooms': [200, [room(4, 'Sala 4')]],
      'PUT /item/1': async () => {
        await slow()
        return [200, roomed]
      },
      'PATCH /item/1/not-found': async () => {
        await slow()
        return [200, { ...roomed, validationStatus: 'NAO_LOCALIZADO' }]
      },
    },
  })
  await page.goto('/inventory/1/item/1')
  await page.getByRole('button', { name: 'Editar item' }).click()
  const edit = page.getByRole('dialog', { name: 'Editar item' })
  await edit.getByLabel('Descrição').fill('Mesa nova')
  await edit.getByRole('button', { name: 'Salvar item' }).click()
  await pressEscapeWhileBusy(page, 'Editar item')
  await expect(edit).toHaveCount(0)

  await page.getByRole('button', { name: 'Marcar como não localizado' }).click()
  const missing = page.getByRole('dialog', {
    name: 'Marcar como não localizado',
  })
  await missing.getByLabel('Motivo').fill('Não estava na sala')
  await missing
    .getByRole('button', { name: 'Marcar como não localizado' })
    .click()
  await pressEscapeWhileBusy(page, 'Marcar como não localizado')
  await expect(missing).toHaveCount(0)
})

test('acesso de usuário sem nome segura o Escape ao salvar', async ({
  page,
}) => {
  const user = {
    id: 9,
    name: '',
    email: 'sem@nome.com',
    sectorIds: [],
    allocations: [],
    administrator: false,
    active: true,
  }
  await mockApi(page, {
    role: 'admin',
    routes: {
      'GET /users': [200, [user]],
      'PATCH /users/9/administrator': async () => {
        await slow()
        return [200, { ...user, administrator: true }]
      },
    },
  })
  await page.goto('/users')
  await page.getByRole('button', { name: 'Gerenciar acesso' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('checkbox', { name: /Administrador/ }).check()
  await dialog.getByRole('button', { name: 'Salvar alterações' }).click()
  await page.keyboard.press('Escape')
  await expect(dialog).toBeVisible()
})
