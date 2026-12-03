import { classNode } from './editor.js';

/**
 * Moves the diagram in the browser so that one class sits in the middle of the diagram area at the
 * given zoom. Meant for large diagrams, such as the merged view, of which only a part is shown.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} label label of the class
 * @param {number} [zoom] zoom factor, 1 draws the class at its natural size
 * @returns {Promise<import('@playwright/test').Locator>} the class
 */
export async function centerClass(page, label, zoom = 1) {
  const node = classNode(page, label);
  await centerElement(node, zoom);
  return node;
}

/**
 * Moves the diagram in the browser so that an element of it, e.g. a class or an edge, sits in the
 * middle of the diagram area at the given zoom. Only the drawn view changes, not the state of
 * Svelte Flow, so any update of the diagram undoes it: call it right before the screenshot.
 * @param {import('@playwright/test').Locator} element the element inside the diagram
 * @param {number} [zoom] zoom factor, 1 draws the diagram at its natural size
 * @returns {Promise<void>}
 */
export async function centerElement(element, zoom = 1) {
  await element.evaluate((target, scale) => {
    const flow = target.closest('.svelte-flow');
    const viewport = flow.querySelector('.svelte-flow__viewport');
    const { e: offsetX, f: offsetY, a: currentScale } = new DOMMatrix(
      getComputedStyle(viewport).transform,
    );
    const flowRect = flow.getBoundingClientRect();
    const rect = target.getBoundingClientRect();
    const centerX = (rect.left + rect.width / 2 - flowRect.left - offsetX) / currentScale;
    const centerY = (rect.top + rect.height / 2 - flowRect.top - offsetY) / currentScale;
    const x = flowRect.width / 2 - centerX * scale;
    const y = flowRect.height / 2 - centerY * scale;
    viewport.style.transform = `translate(${x}px, ${y}px) scale(${scale})`;
  }, zoom);
}

