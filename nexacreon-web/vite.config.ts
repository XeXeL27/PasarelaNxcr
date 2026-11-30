import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// En desarrollo (npm run dev) el panel llama a /api y /sim de la pasarela (8080; /sim lo reenvia al simulador)
// por este proxy: mismo origen, sin CORS.
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    port: 5173,
    proxy: {
      // Con barra final: sin ella '/sim' tambien capturaria la pantalla /simulador.
      '/api/': 'http://localhost:8080',
      '/sim/': 'http://localhost:8080',
    },
  },
})
