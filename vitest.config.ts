import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    projects: [
      { test: { name: 'desktop', environment: 'node', include: ['desktop/src/**/*.test.ts'] } },
      './frontend/vite.config.ts',
    ],
  },
});
