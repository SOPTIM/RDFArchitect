import { classNode, waitForDiagram } from './editor.js';

const ZOOM_STEP_PX = 100;
const MAX_ZOOM_STEPS = 40;

/**
 * Opens a class with a deep link: the diagram of its package with the class selected and the
 * class editor on the right. Waits until the diagram is laid out.
 * @param {import('@playwright/test').Page} page the page
 * @param {{workspace: string, schema: string, classIri: string}} target class to open
 * @returns {Promise<import('@playwright/test').Locator>} the diagram
 */
export async function openClass(page, { workspace, schema, classIri }) {
  const query = new URLSearchParams({ workspace, schema, class: classIri });
  await page.goto(`/mainpage?${query}`);
  await classEditor(page).waitFor();
  return waitForDiagram(page, classIri.split('#').pop());
}

/**
 * Returns the class editor panel on the right of the diagram. The panel has no landmark, so it is
 * found as the pane that shows `Derived from` and no diagram.
 * @param {import('@playwright/test').Page} page the page
 * @returns {import('@playwright/test').Locator} the class editor
 */
export function classEditor(page) {
  return page
    .locator('.splitpanes__pane')
    .filter({ hasText: 'Derived from', hasNot: page.locator('.svelte-flow') })
    .first();
}

/**
 * Zooms the diagram in on a class until it has the given width and moves it to the middle of the
 * diagram, as with the mouse wheel and dragging with the middle mouse button.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} label label of the class
 * @param {number} width width of the class in CSS pixels after zooming
 * @returns {Promise<import('@playwright/test').Locator>} the diagram
 */
export async function zoomToClass(page, label, width) {
  const node = classNode(page, label);
  for (let step = 0; (await visibleBox(node)).width < width; step++) {
    if (step === MAX_ZOOM_STEPS) {
      throw new Error(`${label} did not reach a width of ${width} px`);
    }
    const box = await visibleBox(node);
    await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
    await page.mouse.wheel(0, -ZOOM_STEP_PX);
    await waitForDiagram(page);
  }

  // Dragging with the middle mouse button pans the diagram; the left button draws a selection box.
  const pane = await visibleBox(page.locator('.svelte-flow'));
  const box = await visibleBox(node);
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await page.mouse.down({ button: 'middle' });
  await page.mouse.move(pane.x + pane.width / 2, pane.y + pane.height / 2, { steps: 10 });
  await page.mouse.up({ button: 'middle' });
  return waitForDiagram(page);
}

/**
 * Widens the class editor by dragging its border to the diagram, e.g. so that attribute types are
 * shown in full.
 * @param {import('@playwright/test').Page} page the page
 * @param {number} pixels how far the border moves to the left, in CSS pixels
 * @returns {Promise<void>}
 */
export async function widenClassEditor(page, pixels) {
  const border = await visibleBox(
    classEditor(page).locator(
      'xpath=preceding-sibling::*[contains(@class, "splitpanes__splitter")][1]',
    ),
  );
  const y = border.y + border.height / 2;
  await page.mouse.move(border.x + border.width / 2, y);
  await page.mouse.down();
  await page.mouse.move(border.x + border.width / 2 - pixels, y, { steps: 10 });
  await page.mouse.up();
}

async function visibleBox(element) {
  const box = await element.boundingBox();
  if (!box) {
    throw new Error(`${element} is not visible`);
  }
  return box;
}
