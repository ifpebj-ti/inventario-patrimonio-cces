import { expect, test } from './fixtures'
import { inventory, mockApi } from './mock-api'

// Aparelho sem câmera, respostas incompletas do servidor e o seletor de data.
test('sem câmera o leitor orienta a digitar o código', async ({ page }) => {
  await page.addInitScript(() => {
    navigator.mediaDevices.getUserMedia = () =>
      Promise.reject(new DOMException('negada', 'NotAllowedError'))
    navigator.mediaDevices.enumerateDevices = () => Promise.resolve([])
  })
  await mockApi(page)
  await page.goto('/inventory/1')
  await page.getByRole('button', { name: 'Escanear ou digitar código' }).click()
  const dialog = page.getByRole('dialog', { name: /Scanner/ })
  await expect(dialog.getByText('inicializar a câmera')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
})

test('limpar itens com resposta sem detalhes usa a mensagem padrão', async ({
  page,
}) => {
  await mockApi(page, {
    routes: { 'DELETE /inventory/clear-items': [200, {}] },
  })
  await page.goto('/inventory/1')
  await page
    .getByRole('button', { name: 'Limpar itens sem conferência' })
    .click()
  await page.getByRole('button', { name: 'Sim, limpar inventário' }).click()
  await expect(
    page.getByText('Itens sem conferência removidos do inventário.'),
  ).toBeVisible()
})

test('importação recusada com relatório mostra as falhas', async ({ page }) => {
  await mockApi(page, {
    routes: {
      'GET /inventory/inventory-items': [200, []],
      'POST /inventory/validate-sheet': [
        200,
        { message: 'ok', newRooms: [], existingRooms: [] },
      ],
      'POST /inventory/add-items': [
        400,
        {
          totalProcessed: 1,
          successes: 0,
          failures: 1,
          failedItems: [
            { code: '1', line: 2, message: 'Repetido', success: false },
          ],
        },
      ],
    },
  })
  await page.goto('/inventory/1')
  const input = page.getByLabel('Arquivo CSV')
  await expect(input).toBeEnabled()
  await input.setInputFiles({
    name: 'itens.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from('codigo;descricao\n1;Mesa\n'),
  })
  await page.getByRole('button', { name: 'Processar' }).click()
  await page.getByRole('button', { name: /Ver erros/ }).click()
  await expect(page.getByRole('dialog')).toContainText('Repetido')
})

for (const status of [422, 500]) {
  test(`finalizar recusado com ${status} sem mensagem`, async ({ page }) => {
    await mockApi(page, {
      routes: {
        'GET /inventory/1': [200, { inventory, canFinalize: true }],
        'POST /inventory/1/finalize': [status, {}],
      },
    })
    await page.goto('/inventory/1')
    await page
      .getByRole('button', { name: /Finalizar inventário/ })
      .first()
      .click()
    await page.getByRole('dialog').getByRole('button').last().click()
    await expect(page.getByRole('alert').first()).toBeVisible()
  })
}

test('a data prevista é escolhida no calendário', async ({ page }) => {
  await mockApi(page)
  await page.goto('/inventory')
  await page
    .getByRole('button', { name: /Novo inventário/i })
    .first()
    .click()
  const dialog = page.getByRole('dialog')
  const field = dialog.getByRole('button', {
    name: 'Data prevista de finalização',
  })
  await field.click()
  await page.getByRole('button', { name: 'Go to the Next Month' }).click()
  await page.getByRole('gridcell', { name: '15' }).getByRole('button').click()
  await expect(field).toContainText(/15\/\d{2}\/\d{4}/)
})
