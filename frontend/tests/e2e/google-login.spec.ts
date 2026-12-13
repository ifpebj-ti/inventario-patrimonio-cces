import { expect, test, type Page } from './fixtures'
import { me, mockApi, type Handler } from './mock-api'

// Login pelo Google com o script do provedor simulado: o botão falso devolve a credencial pedida.
const gsi = (credential: string) => `
  window.google = { accounts: { id: {
    initialize: (config) => { window.__gsi = config },
    renderButton: (parent) => {
      const button = document.createElement('button')
      button.textContent = 'Entrar com o Google'
      button.onclick = () =>
        window.__gsi.callback({ credential: '${credential}', clientId: 'x' })
      parent.appendChild(button)
    },
    prompt: () => {}, cancel: () => {},
  } } }
`

const openLogin = async (
  page: Page,
  credential: string,
  routes: Record<string, Handler> = {},
) => {
  await mockApi(page, { signedIn: false, routes })
  await page.route('https://accounts.google.com/gsi/client*', (route) =>
    route.fulfill({
      contentType: 'application/javascript',
      body: gsi(credential),
    }),
  )
  await page.goto('/')
  return page.getByRole('button', { name: 'Entrar com o Google' })
}

for (const [status, message] of [
  [401, 'Use sua conta institucional'],
  [429, 'Conta bloqueada'],
  [503, 'indisponível no momento'],
] as const) {
  test(`login recusado com ${status} explica o motivo`, async ({ page }) => {
    const button = await openLogin(page, 'token', {
      'POST /auth/google': [status, {}],
    })
    await button.click()
    await expect(page.getByRole('alert').first()).toContainText(message)
  })
}

test('sem credencial do Google avisa a falha', async ({ page }) => {
  const button = await openLogin(page, '')
  await button.click()
  await expect(page.getByText('login com o Google')).toBeVisible()
  await page.getByRole('button', { name: 'Entrar com usuário e senha' }).click()
  await page.getByRole('button', { name: 'Voltar' }).click()
  await expect(page.getByText('conta institucional para')).toBeVisible()
})

test('script do Google bloqueado avisa', async ({ page }) => {
  await mockApi(page, { signedIn: false })
  await page.route('https://accounts.google.com/gsi/client*', (route) =>
    route.abort(),
  )
  await page.goto('/')
  await expect(page.getByText('login com o Google')).toBeVisible()
})

test('login aceito leva aos inventários', async ({ page }) => {
  const button = await openLogin(page, 'token', {
    'POST /auth/google': [200, { token: 'sessao', user: me('manager') }],
  })
  await button.click()
  await expect(page).toHaveURL(/\/inventory/)
})
