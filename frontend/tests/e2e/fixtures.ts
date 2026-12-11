// `test` dos specs: igual ao do Playwright e, quando COVERAGE=1, guarda o JavaScript executado no
// navegador para o relatório de cobertura (tests/coverage-tools/run.cjs).
import { test as base } from '@playwright/test'
import MCR from 'monocart-coverage-reports'

import options from '../coverage-tools/options.cjs'

export { expect } from '@playwright/test'
export type { Locator, Page, Request, Route } from '@playwright/test'

export const test = base.extend<{ coverage: void }>({
  coverage: [
    async ({ page }, use) => {
      if (process.env.COVERAGE !== '1') return use()

      await page.coverage.startJSCoverage({ resetOnNavigation: false })
      await use()
      const entries = await page.coverage.stopJSCoverage()
      if (entries.length > 0) await MCR(options).add(entries)
    },
    { auto: true },
  ],
})
