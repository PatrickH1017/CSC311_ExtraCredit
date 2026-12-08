import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    // During development (npm run dev) the page comes from Vite, so live data is forwarded to Java.
    proxy: { '/events': 'http://localhost:8080', '/api': 'http://localhost:8080' },
  },
})
