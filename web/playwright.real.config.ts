import { defineConfig } from '@playwright/test'

/** Against a real FlowMat; scripts/with-real-flowmat.sh starts everything and runs it. Not in CI: it builds FlowMat. */
export default defineConfig({
  testDir: './e2e-real',
  outputDir: './test-results/real',
  workers: 1,
  timeout: 90_000,
  reporter: 'list',
  use: {
    baseURL: `${process.env.REAL_ORIGIN}/mes/`,
    actionTimeout: 10_000,
    viewport: { width: 1024, height: 768 },
    locale: 'ko-KR',
    timezoneId: 'Asia/Seoul',
    trace: 'off',
    launchOptions: process.env.CHROMIUM_PATH ? { executablePath: process.env.CHROMIUM_PATH } : {},
  },
})
