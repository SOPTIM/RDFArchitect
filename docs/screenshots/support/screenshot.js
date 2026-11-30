import path from 'node:path';
import { fileURLToPath } from 'node:url';

const OUTPUT_DIR = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  '../../static/img/screenshots',
);
const MARGIN_PX = 16;
const STABLE_CHECKS = 3;
const STABLE_CHECK_INTERVAL_MS = 250;
const STABLE_TIMEOUT_MS = 10_000;

/**
 * Removes hover and focus states and waits for running animations, e.g. of a caret or a button,
 * so that the next screenshot shows the page at rest. The `save*Screenshot` functions call it.
 * @param {import('@playwright/test').Page} page the page
 * @returns {Promise<void>}
 */
export async function settlePage(page) {
  // The mouse would leave a hover state on whatever was clicked last.
  await page.mouse.move(0, 0);
  await page.evaluate(() => document.activeElement?.blur());
  // Expanding and collapsing are animated, e.g. the rotation of a caret.
  await page.evaluate(() => Promise.all(document.getAnimations().map(a => a.finished)));
}

/**
 * Waits until elements have stopped moving: their positions and sizes stay the same over several
 * checks in a row. Throws if they do not come to rest in time.
 * @param {import('@playwright/test').Page} page the page
 * @param {import('@playwright/test').Locator} elements locator that matches the elements
 * @param {{busy?: import('@playwright/test').Locator, timeout?: number}} [options] `busy`: an
 *   indicator, e.g. a spinner, that must not be visible; `timeout` in milliseconds
 * @returns {Promise<void>}
 */
export async function waitUntilStable(
  page,
  elements,
  { busy, timeout = STABLE_TIMEOUT_MS } = {},
) {
  const deadline = Date.now() + timeout;
  let previous;
  let equalChecks = 0;
  while (equalChecks < STABLE_CHECKS) {
    if (Date.now() > deadline) {
      throw new Error(`${elements} did not come to rest within ${timeout / 1000} s`);
    }
    await page.waitForTimeout(STABLE_CHECK_INTERVAL_MS);
    const current = JSON.stringify(
      await elements.evaluateAll(nodes => nodes.map(node => node.getBoundingClientRect().toJSON())),
    );
    const isBusy = busy ? (await busy.filter({ visible: true }).count()) > 0 : false;
    equalChecks = current === previous && !isBusy ? equalChecks + 1 : 0;
    previous = current;
  }
}

/**
 * Writes a screenshot of the whole window to docs/static/img/screenshots/<name>.png.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} name file name without extension, as used by the docs pages
 * @returns {Promise<void>}
 */
export async function savePageScreenshot(page, name) {
  await settlePage(page);
  await page.screenshot({ path: outputPath(name) });
}

function outputPath(name) {
  return path.join(OUTPUT_DIR, `${name}.png`);
}
