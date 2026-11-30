import { readFile } from 'node:fs/promises';
import path from 'node:path';

import { BACKEND_URL } from './servers.js';

const IMPORT_TIMEOUT_MS = 120_000;
const POLL_INTERVAL_MS = 500;
const END_STATES = ['COMPLETED', 'FAILED', 'CANCELLED', 'AWAITING_PREFIX_RESOLUTION'];

/**
 * Imports schema files into a workspace and waits until the import job has finished. The backend
 * creates the workspace if it does not exist.
 * @param {import('@playwright/test').APIRequestContext} request `page.request`, so the import
 *   lands in the session of the page
 * @param {string} workspace name of the workspace
 * @param {Record<string, string>} schemas schema name -> path of the RDFS file
 * @returns {Promise<void>}
 */
export async function importSchemas(request, workspace, schemas) {
  const form = new FormData();
  for (const [schemaName, file] of Object.entries(schemas)) {
    form.append('files', new Blob([await readFile(file)]), path.basename(file));
    form.append('schemaNames', schemaName);
  }

  const response = await ensureOk(
    request.post(`${workspaceUrl(workspace)}/schemas/content/imports`, { multipart: form }),
    'Import did not start',
  );
  const { jobId } = await response.json();

  const state = await waitForJobEnd(request, `${workspaceUrl(workspace)}/imports/${jobId}`);
  if (state !== 'COMPLETED') {
    throw new Error(`Import of ${Object.keys(schemas).join(', ')} ended in state ${state}`);
  }
}

/**
 * Sets the schema colors of a workspace, so that the colors of a screenshot do not depend on the
 * random colors the editor assigns.
 * @param {import('@playwright/test').APIRequestContext} request `page.request`, so the change
 *   lands in the session of the page
 * @param {string} workspace name of the workspace
 * @param {Record<string, string>} schemaColors schema name -> color as `#RRGGBB`
 * @returns {Promise<void>}
 */
export async function setSchemaColors(request, workspace, schemaColors) {
  await ensureOk(
    request.put(`${workspaceUrl(workspace)}/crossprofilediagramColors`, {
      data: { schemaColors },
    }),
    'Schema colors not set',
  );
}

async function waitForJobEnd(request, jobUrl) {
  const deadline = Date.now() + IMPORT_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const response = await ensureOk(request.get(jobUrl), 'Import state not loaded');
    const { state } = await response.json();
    if (END_STATES.includes(state)) {
      return state;
    }
    await new Promise(resolve => setTimeout(resolve, POLL_INTERVAL_MS));
  }
  throw new Error(`Import did not finish within ${IMPORT_TIMEOUT_MS / 1000} s`);
}

async function ensureOk(responsePromise, failure) {
  const response = await responsePromise;
  if (!response.ok()) {
    throw new Error(`${failure}: ${response.status()} ${await response.text()}`);
  }
  return response;
}

function workspaceUrl(workspace) {
  return `${BACKEND_URL}/api/workspaces/${encodeURIComponent(workspace)}`;
}
