import { waitUntilStable } from './screenshot.js';

const DIAGRAM_TIMEOUT_MS = 60_000;

/** Keyboard shortcuts of dialogs, as listed on the Keyboard Shortcuts page. */
export const SHORTCUTS = {
  compareSchemas: 'Control+Shift+C',
  editNamespaces: 'Control+Shift+A',
  editProfileHeader: 'Control+Alt+P',
  importSchema: 'Control+I',
  shareSnapshot: 'Control+Shift+S',
};

/**
 * Opens a workspace with a deep link, without a diagram, and waits for its tab.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} workspace name of the workspace
 * @returns {Promise<void>}
 */
export async function openWorkspace(page, workspace) {
  await page.goto(`/mainpage?${new URLSearchParams({ workspace })}`);
  await page.getByRole('tab', { name: workspace }).waitFor();
}

/**
 * Opens the diagram of a package with a deep link and waits until it is drawn.
 * @param {import('@playwright/test').Page} page the page
 * @param {{workspace: string, schema: string, packageIri: string}} target package to open
 * @returns {Promise<import('@playwright/test').Locator>} the diagram
 */
export async function openPackage(page, { workspace, schema, packageIri }) {
  const query = new URLSearchParams({ workspace, schema, package: packageIri });
  await page.goto(`/mainpage?${query}`);
  return waitForDiagram(page);
}

/**
 * Waits until the diagram has drawn its classes, is no longer loading or laid out, and its classes
 * have stopped moving. Throws if that does not happen in time.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} [classLabel] label of a class the diagram must show, so that a diagram of the
 *   previous view does not count
 * @returns {Promise<import('@playwright/test').Locator>} the diagram
 */
export async function waitForDiagram(page, classLabel) {
  const diagram = page.locator('.svelte-flow');
  const nodes = diagram.locator('.svelte-flow__node');
  await (classLabel ? classNode(page, classLabel) : nodes.first()).waitFor({
    timeout: DIAGRAM_TIMEOUT_MS,
  });
  // The spinner is not up all the time: the nodes are drawn before the layout starts.
  await waitUntilStable(page, nodes, {
    busy: page.getByLabel('Loading diagram'),
    timeout: DIAGRAM_TIMEOUT_MS,
  });
  return diagram;
}

/**
 * Returns the node of a class in the diagram, found by the label in its header. Labels of
 * associations and the superclass lines inside other classes do not match.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} label label of the class
 * @returns {import('@playwright/test').Locator} the class node
 */
export function classNode(page, label) {
  // The header is the part above the divider; superclass lines below it show class labels too.
  const header = page.locator('.class-node-shell > div:has(+ .class-node-divider)');
  return page
    .locator('.svelte-flow__node-class')
    .filter({ has: header.getByText(label, { exact: true }) });
}

/**
 * Hides classes of the diagram in the browser only; the workspace is not changed. Meant for
 * classes without edges, such as data types, that would only take up space in a screenshot.
 * @param {import('@playwright/test').Page} page the page
 * @param {string[]} labels labels of the classes to hide
 * @returns {Promise<void>}
 */
export async function hideClasses(page, labels) {
  for (const label of labels) {
    await classNode(page, label).evaluateAll(nodes =>
      nodes.forEach(node => (node.style.display = 'none')),
    );
  }
}

/**
 * Opens a dialog with its keyboard shortcut.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} keys Playwright key combination, one of {@link SHORTCUTS}
 * @returns {Promise<import('@playwright/test').Locator>} the dialog
 */
export async function openDialogByShortcut(page, keys) {
  await page.keyboard.press(keys);
  const dialog = page.getByRole('dialog');
  await dialog.waitFor();
  return dialog;
}

/**
 * Hides the page below the menu bar in the browser only, e.g. so that it does not show in the
 * margin around a dialog.
 * @param {import('@playwright/test').Page} page the page
 * @returns {Promise<void>}
 */
export async function hidePageContent(page) {
  // The page content is the sibling of the menu bar; dialogs are rendered outside of both.
  await page.locator('nav + div').evaluate(content => (content.style.visibility = 'hidden'));
}
