import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    // A página é servida por app://, então o cliente precisa do endereço do Vite.
    hmr: { protocol: 'ws', host: '127.0.0.1', clientPort: 5173 },
  },
  build: { outDir: '../desktop/dist/renderer', emptyOutDir: true, assetsInlineLimit: 0 },
  test: {
    name: 'frontend',
    environment: 'jsdom',
    include: ['src/**/*.test.tsx'],
    setupFiles: ['./src/test-setup.ts'],
  },
});
