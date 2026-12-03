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

/**
 * Writes a screenshot of the area one or more elements take up, e.g. a dialog or the parts of a
 * report, with a narrow margin to docs/static/img/screenshots/<name>.png. Diagrams on the page
 * are hidden first, unless the image is meant to show them.
 * @param {import('@playwright/test').Page} page the page
 * @param {import('@playwright/test').Locator} elements locator that matches the elements
 * @param {string} name file name without extension, as used by the docs pages
 * @param {{margin?: number, hideDiagrams?: boolean}} [options] `margin` around the elements in
 *   CSS pixels, 0 for panels whose surroundings would only show parts of the app;
 *   `hideDiagrams: false` keeps diagrams visible, e.g. behind a dropdown shown in its context
 * @returns {Promise<void>}
 */
export async function saveElementScreenshot(
  page,
  elements,
  name,
  { margin = MARGIN_PX, hideDiagrams = true } = {},
) {
  await settlePage(page);
  if (hideDiagrams) {
    // A diagram behind a dialog or a dropdown would show through the margin.
    await page
      .locator('.svelte-flow')
      .evaluateAll(diagrams => diagrams.forEach(diagram => (diagram.style.opacity = '0')));
  }
  const box = await elements.evaluateAll(nodes => {
    const rects = nodes.map(node => node.getBoundingClientRect());
    const left = Math.min(...rects.map(rect => rect.left));
    const top = Math.min(...rects.map(rect => rect.top));
    const right = Math.max(...rects.map(rect => rect.right));
    const bottom = Math.max(...rects.map(rect => rect.bottom));
    return { x: left, y: top, width: right - left, height: bottom - top };
  });
  assertInWindow(page, box, name);
  // Playwright cuts the margin at the edge of the window.
  await page.screenshot({
    path: outputPath(name),
    clip: {
      x: box.x - margin,
      y: box.y - margin,
      width: box.width + 2 * margin,
      height: box.height + 2 * margin,
    },
  });
}

/**
 * Writes a screenshot of a fixed-size area around an element, e.g. a class and its neighbors in a
 * diagram, to docs/static/img/screenshots/<name>.png.
 * @param {import('@playwright/test').Page} page the page
 * @param {import('@playwright/test').Locator} element the element in the middle of the area
 * @param {{width: number, height: number}} size size of the area in CSS pixels
 * @param {string} name file name without extension, as used by the docs pages
 * @returns {Promise<void>}
 */
export async function saveAreaScreenshot(page, element, { width, height }, name) {
  await settlePage(page);
  const box = await element.boundingBox();
  if (!box) {
    throw new Error(`${element} is not visible`);
  }
  const clip = {
    x: box.x + box.width / 2 - width / 2,
    y: box.y + box.height / 2 - height / 2,
    width,
    height,
  };
  assertInWindow(page, clip, name);
  await page.screenshot({ path: outputPath(name), clip });
}

/** Playwright cuts a screenshot silently at the edge of the window, so this check fails instead. */
function assertInWindow(page, area, name) {
  const viewport = page.viewportSize();
  const fits =
    area.x >= 0 &&
    area.y >= 0 &&
    area.x + area.width <= viewport.width &&
    area.y + area.height <= viewport.height;
  if (!fits) {
    throw new Error(
      `Screenshot ${name} does not fit into the window: ${JSON.stringify(area)}, ` +
        `window ${viewport.width}x${viewport.height}`,
    );
  }
}

function outputPath(name) {
  return path.join(OUTPUT_DIR, `${name}.png`);
}
