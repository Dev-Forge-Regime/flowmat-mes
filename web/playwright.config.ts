import { defineConfig } from '@playwright/test'

// The real service on a throwaway database given by E2E_DB_URL, never a shared one, with a small stand-in for FlowMat.
const database = process.env.E2E_DB_URL
if (!database) throw new Error('Set E2E_DB_URL to a throwaway PostgreSQL database (docs/running.md).')

export default defineConfig({
  testDir: 'e2e',
  timeout: 45_000,
  workers: 1,
  use: {
    // As the screens were built (docs/running.md).
    baseURL: `http://127.0.0.1:5174${process.env.MES_WEB_BASE || '/'}`,
    actionTimeout: 10_000,
    locale: 'ko-KR',
    timezoneId: 'Asia/Seoul',
    trace: 'retain-on-failure',
    launchOptions: process.env.CHROMIUM_PATH ? { executablePath: process.env.CHROMIUM_PATH } : {},
  },
  webServer: [
    { command: 'node e2e/fake-flowmat.mjs', port: 8190, env: { PORT: '8190', PROJECT: `p${Date.now()}` } },
    {
      command: 'java -jar ../build/libs/flowmat-mes-0.0.1-SNAPSHOT.jar',
      url: 'http://127.0.0.1:8192/actuator/health',
      timeout: 60_000,
      env: {
        MES_DB_URL: database,
        MES_DB_USERNAME: process.env.E2E_DB_USERNAME ?? 'postgres',
        MES_DB_PASSWORD: process.env.E2E_DB_PASSWORD ?? 'postgres',
        MES_PORT: '8192',
        FLOWMAT_API_BASE_URL: 'http://127.0.0.1:8190/api',
      },
    },
    {
      command: 'npx vite preview --host 127.0.0.1 --strictPort',
      port: 5174,
      env: { MES_API_TARGET: 'http://127.0.0.1:8192', FLOWMAT_API_TARGET: 'http://127.0.0.1:8190' },
    },
  ],
})
