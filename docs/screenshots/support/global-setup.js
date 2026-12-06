import { FRONTEND_URL } from './servers.js';

/**
 * Stops the run if the frontend on the screenshot port is the dev server (`npm run dev`) instead
 * of the build that Playwright serves: the dev server reloads the page while it prepares its
 * dependencies and shows uncommitted code.
 * @returns {Promise<void>}
 */
export default async function checkFrontendIsBuild() {
  // Only the dev server serves its client script.
  const response = await fetch(`${FRONTEND_URL}/@vite/client`);
  if (response.ok) {
    throw new Error(
      `${FRONTEND_URL} is the frontend dev server. Stop it and run the screenshots again; ` +
        'Playwright then builds the frontend and serves the build.',
    );
  }
}
