import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

// 物流配送 TMS 前端：开发端口 5178（订货5173/ERP5174/门户5175/MES5176/HR5177 顺延）。
// 后端默认 http://localhost:8086（按既有系统端口顺延推定），/api 走 Vite 代理；
// VITE_API_BASE 可覆盖为直连地址，VITE_PROXY_TARGET 可改代理目标。
// 后端未就绪时 api 层自动降级演示数据（见 src/api/client.ts），页面标注「演示数据」。
export default defineConfig({
  plugins: [vue()],
  base: process.env.VITE_BASE || '/',
  server: {
    port: 5178,
    proxy: {
      '/api': { target: process.env.VITE_PROXY_TARGET || 'http://localhost:8086', changeOrigin: true },
    },
  },
  test: { environment: 'jsdom' },
})
