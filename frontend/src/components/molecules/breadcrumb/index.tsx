'use client'

import { Button as UiButton } from '@/components/ui/button'
import {
  Breadcrumb as UiBreadcrumb,
  BreadcrumbItem as UiBreadcrumbItem,
  BreadcrumbLink as UiBreadcrumbLink,
  BreadcrumbList as UiBreadcrumbList,
  BreadcrumbPage as UiBreadcrumbPage,
  BreadcrumbSeparator as UiBreadcrumbSeparator,
} from '@/components/ui/breadcrumb'
import { Fragment } from 'react'

import Link from 'next/link'
import { usePathname, useRouter } from 'next/navigation'
import { Home, ArrowLeft } from 'lucide-react'
import { useInventory } from '@/contexts/InventoryContext'
import { useAuth } from '@/hooks/useAuth'

export interface BreadcrumbItem {
  label: string
  href: string
  isCurrent: boolean
  isHome?: boolean
}

const ROUTE_LABELS: Record<string, string> = {
  sectors: 'Setores',
  users: 'Usuários',
  roles: 'Cargos e permissões',
}

export function Breadcrumb() {
  const pathname = usePathname()
  const router = useRouter()
  const { inventories } = useInventory()
  const { user } = useAuth()
  const hasDashboard = !!user?.administrator

  const cleanPath = (pathname || '').replace(/\/+$/, '')
  const isDashboard = cleanPath === '/dashboard'

  // Monta a trilha dinâmica de navegação (breadcrumbs)
  const items: BreadcrumbItem[] = []

  if (isDashboard) {
    items.push({
      label: 'Início',
      href: '/dashboard',
      isCurrent: true,
      isHome: true,
    })
  } else {
    // Adiciona o nó raiz "Início" apontando para o dashboard, que só administradores têm.
    if (hasDashboard) {
      items.push({
        label: 'Início',
        href: '/dashboard',
        isCurrent: false,
        isHome: true,
      })
    }

    const [section, inventoryId, , itemId] = cleanPath
      .split('/')
      .filter(Boolean)

    if (section === 'inventory') {
      items.push({
        label: 'Inventários',
        href: '/inventory',
        isCurrent: !inventoryId,
      })

      if (inventoryId) {
        const name = inventories.find(
          (inv) => String(inv.id) === inventoryId,
        )?.name
        items.push({
          label: name?.trim() ? name : `Inventário #${inventoryId}`,
          href: `/inventory/${inventoryId}`,
          isCurrent: !itemId,
        })
      }

      // Detalhe do item: /inventory/[id]/item/[itemId]
      if (itemId) {
        items.push({
          label: `Item #${itemId}`,
          href: `/inventory/${inventoryId}/item/${itemId}`,
          isCurrent: true,
        })
      }
    } else {
      items.push({
        label: ROUTE_LABELS[section] ?? section,
        href: cleanPath,
        isCurrent: true,
      })
    }
  }

  return (
    <div className="flex items-center gap-2 sm:gap-3 min-w-0 flex-1">
      {/* Botão de voltar: exibido quando não estiver na raiz do sistema */}
      {!isDashboard && (
        <UiButton
          variant="ghost"
          size="icon"
          onClick={() => router.back()}
          type="button"
          aria-label="Voltar para a página anterior"
          title="Voltar para a página anterior"
          accessKey="b"
          className="shrink-0 text-muted-foreground"
        >
          <ArrowLeft className="size-5" aria-hidden="true" />
        </UiButton>
      )}

      {/* Trilha de navegação semântica */}
      <UiBreadcrumb className="min-w-0 flex-1">
        <UiBreadcrumbList className="text-xs sm:text-sm font-medium">
          {items.map((item, index) => (
            <Fragment key={`${item.href}-${item.label}-${index}`}>
              {index > 0 && <UiBreadcrumbSeparator />}
              <UiBreadcrumbItem className="min-w-0">
                {item.isCurrent ? (
                  <UiBreadcrumbPage
                    className="font-semibold inline-flex items-center gap-1.5 max-w-[180px] sm:max-w-xs md:max-w-md"
                    title={item.label}
                  >
                    {item.isHome && (
                      <Home
                        className="size-4 text-primary shrink-0"
                        aria-hidden="true"
                      />
                    )}
                    <span className="truncate">{item.label}</span>
                  </UiBreadcrumbPage>
                ) : (
                  <UiBreadcrumbLink asChild>
                    <Link
                      href={item.href}
                      className="inline-flex items-center gap-1.5 max-w-[140px] sm:max-w-xs"
                      title={item.label}
                    >
                      {item.isHome && (
                        <Home className="size-4 shrink-0" aria-hidden="true" />
                      )}
                      <span className="truncate">{item.label}</span>
                    </Link>
                  </UiBreadcrumbLink>
                )}
              </UiBreadcrumbItem>
            </Fragment>
          ))}
        </UiBreadcrumbList>
      </UiBreadcrumb>
    </div>
  )
}

export default Breadcrumb
