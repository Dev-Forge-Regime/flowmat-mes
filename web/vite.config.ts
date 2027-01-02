import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// One origin for the page, this service and FlowMat, as a reverse proxy gives in a deployment (docs/running.md). FlowMat keeps the
// path /api because its sign-in cookie is set for /api/auth.
const proxy = {
  '/mes-api': {
    target: process.env.MES_API_TARGET ?? 'http://127.0.0.1:8082',
    changeOrigin: true,
    rewrite: (path: string) => path.replace(/^\/mes-api/, '/api'),
  },
  '/api': { target: process.env.FLOWMAT_API_TARGET ?? 'http://127.0.0.1:8080', changeOrigin: true },
}

// The path the screens are served under, such as /mes/ beside FlowMat's own screens at /. Fixed when they are built.
const base = process.env.MES_WEB_BASE || '/'
if (!/^\/(.+\/)?$/.test(base)) throw new Error('MES_WEB_BASE starts and ends with a slash, such as /mes/.')

export default defineConfig({
  base,
  plugins: [react()],
  server: { port: 5174, proxy },
  preview: { port: 5174, proxy },
  test: { include: ['src/**/*.test.ts'] },
})
