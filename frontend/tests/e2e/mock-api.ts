// API simulada compartilhada pelos specs de erro e de fluxo alternativo: cada teste declara só as
// rotas que mudam ("METODO /caminho"); o resto responde como um setor com um inventário em aberto.
import type { Page, Request } from './fixtures'

export type Reply = [status: number, body?: unknown]
export type Handler = Reply | ((request: Request) => Reply | Promise<Reply>)

export type Role = 'admin' | 'manager' | 'operator' | 'consult'

const permissions = {
  manager: {
    roleId: 1,
    roleName: 'Gestor de Setor',
    permissions: ['MANAGE_SECTOR'],
  },
  operator: {
    roleId: 2,
    roleName: 'Operador de Campo',
    permissions: ['MANAGE_ITEM'],
  },
  consult: { roleId: 3, roleName: 'Consulta', permissions: [] as string[] },
}

export const me = (role: Role) => ({
  id: 7,
  name: 'Pessoa',
  email: 'pessoa@example.com',
  administrator: role === 'admin',
  sectorIds: role === 'admin' ? [] : [1],
  allocations: role === 'admin' ? [] : [{ sectorId: 1, ...permissions[role] }],
})

export const inventory = {
  id: 1,
  name: 'Inventário A',
  description: 'Sala de reuniões',
  createdAt: '13/10/2026',
  updatedAt: null,
  plannedEndDate: '2026-10-30',
  completedAt: null,
  status: 'EM_ANDAMENTO',
  sectorId: 1,
  sectorName: 'Setor A',
  itemCount: 1,
}

export const item = {
  id: 1,
  code: 'PAT-1',
  description: 'Mesa',
  responsible: 'Maria',
  price: 'R$ 10,00',
  locale: 'Sala 1',
  isValid: false,
  validationStatus: 'PENDENTE',
  observations: [] as { id: number | null; content: string }[],
  notesVersion: 1,
}

export const room = (id: number, name: string, deletable = true) => ({
  id,
  name,
  sectorId: 1,
  itemCount: deletable ? 0 : 3,
  deletable,
})

export const sector = { id: 1, name: 'Setor A', code: null, active: true }

export type Call = { method: string; path: string; body: unknown }

export const mockApi = async (
  page: Page,
  {
    role = 'manager',
    routes = {},
    signedIn = true,
  }: {
    role?: Role
    routes?: Record<string, Handler>
    signedIn?: boolean
  } = {},
) => {
  const calls: Call[] = []
  const defaults: Record<string, Handler> = {
    'GET /auth/me': [200, me(role)],
    'GET /inventory/user-inventories': [200, [inventory]],
    'GET /inventory/1': [200, { inventory, canFinalize: false }],
    'GET /inventory/inventory-items': [200, [item]],
    'GET /item/1': [200, item],
    'GET /sectors': [200, [sector]],
  }
  if (signedIn)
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
    const method = request.method()
    const path = new URL(request.url()).pathname
    let reply: Reply = [204]
    if (method !== 'OPTIONS') {
      let body: unknown = null
      try {
        body = request.postDataJSON()
      } catch {
        body = request.postData()
      }
      calls.push({ method, path, body })
      const key = `${method} ${path}`
      const handler = routes[key] ?? defaults[key] ?? [200, []]
      reply = typeof handler === 'function' ? await handler(request) : handler
    }
    const [status, body] = reply
    await route.fulfill({
      status,
      contentType: 'application/json',
      headers: {
        'Access-Control-Allow-Origin': '*',
        'Access-Control-Allow-Headers': 'Authorization, Content-Type, If-Match',
        'Access-Control-Allow-Methods':
          'GET, POST, PUT, PATCH, DELETE, OPTIONS',
      },
      body: status === 204 ? undefined : JSON.stringify(body ?? null),
    })
  })
  return calls
}
