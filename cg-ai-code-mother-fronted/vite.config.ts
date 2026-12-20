import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    vueDevTools(),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    proxy: {
      // 不 rewrite，后端 context-path 就是 /api
      '/api': {
        // 本机 8123 被 g-ai-agent 占用，本项目后端容器映射到 8124
        target: 'http://localhost:8124',
        changeOrigin: true,
      },
    },
  },
})
