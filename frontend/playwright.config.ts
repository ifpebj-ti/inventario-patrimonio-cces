import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './tests/e2e',
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  // Na CI gera tambem o HTML navegavel e o JUnit, usados no resumo e no pacote da release.
  reporter: process.env.CI
    ? [
        ['list'],
        ['html', { outputFolder: 'playwright-report', open: 'never' }],
        ['junit', { outputFile: 'test-reports/e2e.xml' }],
      ]
    : 'list',
  outputDir: '.next/test-results',
  use: {
    baseURL: 'http://127.0.0.1:3100',
    channel: process.platform === 'win32' ? 'msedge' : undefined,
    trace: 'retain-on-failure',
  },
  webServer: {
    command: 'npm run dev -- --hostname 127.0.0.1 --port 3100',
    url: 'http://127.0.0.1:3100',
    timeout: 120_000,
    reuseExistingServer: false,
    env: {
      PLAYWRIGHT_TEST: '1',
      NEXT_PUBLIC_API_URL: 'http://127.0.0.1:18080',
      // Client id falso: os testes simulam o script do Google (google-login.spec.ts).
      NEXT_PUBLIC_GOOGLE_CLIENT_ID: 'test-client-id',
    },
  },
})
