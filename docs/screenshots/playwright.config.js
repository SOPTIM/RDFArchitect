import { defineConfig } from '@playwright/test';

import { BACKEND_URL, FRONTEND_PORT, FRONTEND_URL } from './support/servers.js';

export default defineConfig({
  testDir: './scenes',
  // Runs after the servers have started or been reused.
  globalSetup: './support/global-setup.js',
  // Scenes share one backend; running them one after another keeps the imports fast and stable.
  workers: 1,
  // Leaves room for two imports and a comparison, so that a slow import fails with its own message.
  timeout: 300_000,
  reporter: 'list',
  use: {
    baseURL: FRONTEND_URL,
    // A 2560x1440 screen at 120 % browser zoom: a full-page image is 2560x1440 pixels.
    viewport: { width: 2133, height: 1200 },
    deviceScaleFactor: 1.2,
    colorScheme: 'light',
    locale: 'en-US',
  },
  webServer: [
    {
      command: 'mvn -q spring-boot:run',
      cwd: '../../backend',
      env: { DATABASE_ENABLED: 'false' },
      url: `${BACKEND_URL}/v3/api-docs`,
      timeout: 300_000,
      reuseExistingServer: true,
    },
    {
      // A build instead of the dev server: the dev server reloads the page while it prepares its
      // dependencies. The API client is regenerated so a stale one cannot break the build. The
      // port stays 1407, the only frontend origin the backend allows.
      command:
        'npm run api:generate && npm run build && ' +
        `npm run preview -- --port ${FRONTEND_PORT} --strictPort`,
      cwd: '../../frontend',
      url: FRONTEND_URL,
      timeout: 300_000,
      reuseExistingServer: true,
    },
  ],
});
