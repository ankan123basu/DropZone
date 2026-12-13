import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    strictPort: true,
    // Same origin as in production, where Nginx forwards /api. The backend then sees no cross-origin requests.
    proxy: { '/api': 'http://localhost:8081' },
  },
});
