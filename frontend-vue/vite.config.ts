import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const backend = 'http://127.0.0.1:8080'

export default defineConfig({
  plugins: [vue()],
  server: {
    host: '127.0.0.1',
    proxy: Object.fromEntries(['/api', '/health', '/ready', '/v3/api-docs'].map(path => [path, backend])),
  },
})
