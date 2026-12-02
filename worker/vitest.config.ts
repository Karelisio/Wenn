import { defineConfig } from 'vitest/config';

// Config propre au Worker (sinon vitest remonte à ../vite.config.ts de l'app).
export default defineConfig({
  test: {
    include: ['test/**/*.test.ts'],
  },
});
