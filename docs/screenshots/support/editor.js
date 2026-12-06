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
 * Switches a diagram filter on or off, as in **Filters** above the diagram.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} label label of the filter, e.g. `Enum Entries`
 * @returns {Promise<import('@playwright/test').Locator>} the diagram
 */
export async function toggleFilter(page, label) {
  await page.locator('[data-dropdown-menu-trigger]', { hasText: 'Filters' }).click();
  await page.getByRole('menuitem').filter({ hasText: label }).click();
  await page.keyboard.press('Escape');
  return waitForDiagram(page);
}

/**
 * Lays the diagram out anew and fits it into the window (**Reset Layout**, **Reset View**).
 * @param {import('@playwright/test').Page} page the page
 * @returns {Promise<import('@playwright/test').Locator>} the diagram
 */
export async function rearrangeDiagram(page) {
  await page.getByTitle('Reset Layout').click();
  await waitForDiagram(page);
  await page.getByTitle('Reset View').click();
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
 * Returns the edge of an association between two classes of the diagram.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} fromLabel label of the class the edge starts at
 * @param {string} toLabel label of the class the edge ends at
 * @returns {Promise<import('@playwright/test').Locator>} the edge
 */
export async function associationEdge(page, fromLabel, toLabel) {
  const fromId = await classNode(page, fromLabel).getAttribute('data-id');
  const toId = await classNode(page, toLabel).getAttribute('data-id');
  return page.locator(`.svelte-flow__edge[aria-label="Edge from ${fromId} to ${toId}"]`);
}

/**
 * Clicks a point on the line of an edge, which selects the edge.
 * @param {import('@playwright/test').Page} page the page
 * @param {import('@playwright/test').Locator} edge the edge
 * @param {number} fraction where to click, as a fraction of the line length from its start
 * @returns {Promise<void>}
 */
export async function clickEdge(page, edge, fraction) {
  const point = await edge.evaluate((element, share) => {
    const line = element.querySelector('path');
    const { x, y } = line.getPointAtLength(line.getTotalLength() * share);
    const toScreen = line.getScreenCTM();
    return { x: x * toScreen.a + toScreen.e, y: y * toScreen.d + toScreen.f };
  }, fraction);
  await page.mouse.click(point.x, point.y);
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
