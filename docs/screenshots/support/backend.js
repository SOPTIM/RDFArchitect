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
 * Imports a SHACL file as a constraints file of a workspace.
 * @param {import('@playwright/test').APIRequestContext} request `page.request`, so the import
 *   lands in the session of the page
 * @param {string} workspace name of an existing workspace
 * @param {string} file path of the SHACL file
 * @returns {Promise<{id: string, name: string}>} the stored file
 */
export async function importConstraintsFile(request, workspace, file) {
  const form = new FormData();
  form.append('file', new Blob([await readFile(file)]), path.basename(file));
  const response = await ensureOk(
    request.post(`${workspaceUrl(workspace)}/shacl/files/import`, { multipart: form }),
    'Constraints file not imported',
  );
  return response.json();
}

/**
 * Replaces the text of a constraints file.
 * @param {import('@playwright/test').APIRequestContext} request `page.request`, so the change
 *   lands in the session of the page
 * @param {string} workspace name of the workspace
 * @param {{id: string}} file the stored file
 * @param {string} text the new text
 * @returns {Promise<void>}
 */
export async function replaceConstraintsFileText(request, workspace, file, text) {
  await ensureOk(
    request.put(`${workspaceUrl(workspace)}/shacl/files/${file.id}`, {
      headers: { 'If-Match': '*', 'Content-Type': 'text/turtle' },
      data: text,
    }),
    'Constraints file not replaced',
  );
}

/**
 * Creates an empty schema in a workspace, as **Edit > New > Schema** does.
 * @param {import('@playwright/test').APIRequestContext} request `page.request`, so the schema
 *   lands in the session of the page
 * @param {string} workspace name of the workspace
 * @param {string} schema name of the new schema
 * @returns {Promise<void>}
 */
export async function createEmptySchema(request, workspace, schema) {
  await ensureOk(
    request.put(`${workspaceUrl(workspace)}/schemas/${encodeURIComponent(schema)}/content`),
    'Schema not created',
  );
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
    request.put(`${workspaceUrl(workspace)}/colors`, {
      data: { schemaColors },
    }),
    'Schema colors not set',
  );
}

/**
 * Replaces fields of a class, e.g. its comment, and keeps the other fields.
 * @param {import('@playwright/test').APIRequestContext} request `page.request`, so the change
 *   lands in the session of the page
 * @param {{workspace: string, schema: string, label: string}} target the class
 * @param {object} changes fields of the class to replace
 * @returns {Promise<void>}
 */
export async function updateClass(request, target, changes) {
  const url = await classUrl(request, target);
  const current = await (await ensureOk(request.get(url), 'Class not loaded')).json();
  await ensureOk(request.put(url, { data: { ...current, ...changes } }), 'Class not updated');
}

/**
 * Adds an attribute to a class.
 * @param {import('@playwright/test').APIRequestContext} request `page.request`, so the change
 *   lands in the session of the page
 * @param {{workspace: string, schema: string, label: string}} target the class
 * @param {object} attribute the attribute as the REST API expects it
 * @returns {Promise<void>}
 */
export async function addAttribute(request, target, attribute) {
  const url = await classUrl(request, target);
  await ensureOk(request.post(`${url}/attributes`, { data: attribute }), 'Attribute not added');
}

async function classUrl(request, { workspace, schema, label }) {
  const schemaUrl = `${workspaceUrl(workspace)}/schemas/${encodeURIComponent(schema)}`;
  const response = await ensureOk(request.get(`${schemaUrl}/classes`), 'Classes not loaded');
  const found = (await response.json()).find(c => c.label === label);
  if (!found) {
    throw new Error(`Class ${label} not found in ${workspace}/${schema}`);
  }
  return `${schemaUrl}/classes/${found.uuid}`;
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
