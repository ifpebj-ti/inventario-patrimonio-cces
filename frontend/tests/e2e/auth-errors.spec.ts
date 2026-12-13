import { expect, test, type Page } from './fixtures'
import { mockApi } from './mock-api'

// Login por senha com cada recusa da API, sessão inválida, menu do perfil, menu no celular e a
// trilha de navegação.
const openPasswordForm = async (page: Page) => {
  await page.goto('/')
  await page.getByRole('button', { name: 'Entrar com usuário e senha' }).click()
}

test.describe('login por senha', () => {
  for (const [status, message] of [
    [401, 'Usuário ou senha incorretos.'],
    [429, 'Conta bloqueada, tente novamente mais tarde.'],
    [503, /serviço de autenticação está indisponível/],
    [418, 'Falha inesperada ao entrar. Tente novamente.'],
  ] as const) {
    test(`recusa ${status}`, async ({ page }) => {
      await mockApi(page, {
        signedIn: false,
        routes: { 'POST /auth/login': [status, {}] },
      })
      await openPasswordForm(page)
      await page.getByLabel('Usuário').fill('admin')
      await page.getByLabel('Senha').fill('errada')
      await page.getByRole('button', { name: 'Entrar', exact: true }).click()
      await expect(page.getByRole('alert').first()).toContainText(message)
      await expect(page.getByLabel('Senha')).toHaveValue('')
    })
  }

  test('campos obrigatórios e voltar', async ({ page }) => {
    await mockApi(page, { signedIn: false })
    await openPasswordForm(page)
    await page.getByRole('button', { name: 'Entrar', exact: true }).click()
    await expect(page.getByText('Informe o usuário')).toBeVisible()
    await expect(page.getByText('Informe a senha')).toBeVisible()
    await page.getByRole('button', { name: 'Voltar' }).click()
    await expect(
      page.getByRole('button', { name: 'Entrar com usuário e senha' }),
    ).toBeVisible()
  })

  test('sessão inválida fica no login', async ({ page }) => {
    await mockApi(page, { routes: { 'GET /auth/me': [401, {}] } })
    await page.goto('/')
    await expect(
      page.getByRole('button', { name: 'Entrar com usuário e senha' }),
    ).toBeVisible()
  })

  test('quem já tem sessão sai da tela de login', async ({ page }) => {
    await mockApi(page)
    await page.goto('/')
    await expect(page).toHaveURL(/\/inventory/)
  })
})

test.describe('menu do perfil e trilha', () => {
  const profile = (name: string, email: string) =>
    [
      200,
      {
        id: 7,
        name,
        email,
        administrator: false,
        sectorIds: [],
        allocations: [],
      },
    ] as [number, unknown]

  for (const [name, email, initials] of [
    ['Ana', 'a@x.com', 'AN'],
    ['Ana Maria Souza', 'a@x.com', 'AS'],
    ['', 'bruno@x.com', 'BR'],
    ['', '', 'U'],
  ] as const) {
    test(`iniciais ${initials}`, async ({ page }) => {
      await mockApi(page, {
        routes: { 'GET /auth/me': profile(name, email) },
      })
      await page.goto('/inventory')
      await expect(
        page.getByText(initials, { exact: true }).first(),
      ).toBeVisible()
    })
  }

  test('menu recolhido mantém o perfil e a saída', async ({ page }) => {
    await mockApi(page)
    await page.goto('/inventory')
    await page.getByRole('button', { name: 'Recolher menu lateral' }).click()
    await page.getByRole('button', { name: 'Menu do perfil' }).focus()
    await page.keyboard.press('Enter')
    await page.getByRole('menuitem', { name: 'Sair' }).click()
    await page.getByRole('button', { name: 'Cancelar' }).click()
    await page.getByRole('button', { name: 'Expandir menu lateral' }).click()
    await expect(
      page.getByRole('button', { name: 'Recolher menu lateral' }),
    ).toBeVisible()
  })

  test('no celular o menu abre em gaveta e sai da conta', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 800 })
    await mockApi(page)
    await page.goto('/inventory')
    await page.getByRole('button', { name: /menu/i }).first().click()
    const drawer = page.getByRole('dialog')
    await drawer.getByRole('button', { name: 'Sair da conta' }).click()
    await page.getByRole('button', { name: 'Sair', exact: true }).click()
    await expect(page).toHaveURL(/\/$/)
  })

  test('trilha do inventário até o item e voltar', async ({ page }) => {
    await mockApi(page, { role: 'admin' })
    await page.goto('/inventory/1')
    await page.goto('/inventory/1/item/1')
    const trail = page.getByRole('navigation', { name: /breadcrumb/i })
    await expect(trail.getByText('Item #1')).toBeVisible()
    await expect(trail.getByText('Inventário A')).toBeVisible()
    await page
      .getByRole('button', { name: 'Voltar para a página anterior' })
      .click()
    await expect(page).toHaveURL(/\/inventory\/1$/)
  })

  test('trilha de inventário desconhecido usa o número', async ({ page }) => {
    await mockApi(page, {
      routes: { 'GET /inventory/user-inventories': [200, {}] },
    })
    await page.goto('/inventory/1')
    await expect(
      page.getByRole('navigation', { name: /breadcrumb/i }),
    ).toContainText('Inventário #1')
  })
})
