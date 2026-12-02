import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue(), vueDevTools()],
  server: {
    // 监听所有网卡，允许内网其他设备通过本机 IP 访问
    host: '0.0.0.0',
    port: 8125,
    proxy: {
      // 开发环境将 /api 请求代理到后端服务
      '/api': {
        target: 'http://localhost:8124',
        changeOrigin: true,
        // SSE 长连接（电路图生成耗时较长）：禁用代理超时，避免连接被中间层提前断开
        timeout: 0,
        proxyTimeout: 0,
      },
    },
  },
  optimizeDeps: {
    // 依赖扫描入口只认 index.html。
    // Vite 默认拿 glob "**/*.html" 当预构建扫描根，会把 .workbuddy/tmp 下历史遗留的
    // 几十个测试页（各自还引用 node_modules 里的库、甚至整份 x6.min.js）也扫一遍 ——
    // 实测冷启动卡在「scanning dependencies...」80s+，这就是「每次启动都要等很久」的主因。
    // 业务代码全部经 index.html -> /src/main.ts 进图，只留这一个根，新增依赖照常能被发现。
    entries: ['index.html'],
  },
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
})
