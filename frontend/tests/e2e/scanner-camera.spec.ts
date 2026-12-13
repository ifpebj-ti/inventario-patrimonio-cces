import { expect, test } from './fixtures'
import { item, mockApi } from './mock-api'

// Leitura pela câmera, com a câmera falsa do Chromium. Fica num arquivo próprio porque
// `launchOptions` vale para o worker inteiro.
test.use({
  permissions: ['camera'],
  launchOptions: {
    args: [
      '--use-fake-device-for-media-stream',
      '--use-fake-ui-for-media-stream',
    ],
  },
})

test('o código lido pela câmera valida o item', async ({ page }) => {
  // O leitor usa o BarcodeDetector do navegador quando existe: aqui ele sempre "vê" o código.
  await page.addInitScript(() => {
    class FakeDetector {
      static getSupportedFormats() {
        return Promise.resolve(['qr_code', 'code_128'])
      }

      detect() {
        return Promise.resolve([
          {
            rawValue: 'PAT-1',
            format: 'qr_code',
            boundingBox: { x: 0, y: 0, width: 10, height: 10 },
          },
        ])
      }
    }
    Object.assign(window, { BarcodeDetector: FakeDetector })
  })
  await mockApi(page, {
    routes: {
      'PUT /item/1': [
        200,
        { ...item, isValid: true, validationStatus: 'VALIDADO' },
      ],
    },
  })
  await page.goto('/inventory/1')
  await expect(
    page.getByText('PAT-1').filter({ visible: true }).first(),
  ).toBeVisible()
  await page.getByRole('button', { name: 'Escanear ou digitar código' }).click()
  await expect(page.getByText('Patrimônio "PAT-1" verificado!')).toBeVisible()
})
