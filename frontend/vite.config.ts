import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => ({
  plugins: [vue()],
  server: {
    proxy: {
      '/api/files/': mode === 'docker' ? 'http://files:80' : 'http://127.0.0.1:8080',
      '/api': mode === 'docker' ? 'http://backend:8080' : 'http://127.0.0.1:8080',
    },
  },
}))
