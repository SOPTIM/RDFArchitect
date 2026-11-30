import { test } from '@playwright/test';

import { importSchemas, setSchemaColors } from '../support/backend.js';
import { openWorkspace, waitForDiagram } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveAreaScreenshot } from '../support/screenshot.js';
import { centerClass } from '../support/viewport.js';

test('merged-view', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', {
    Equipment: CGMES.Equipment,
    Topology: CGMES.Topology,
    SteadyStateHypothesis: CGMES.SteadyStateHypothesis,
  });
  await setSchemaColors(page.request, 'CGMES 3.0', {
    Equipment: '#1F6FB2',
    SteadyStateHypothesis: '#C2410C',
    Topology: '#15803D',
  });
  // Opened without a package: switching from a package diagram to the merged view crashes the
  // editor.
  await openWorkspace(page, 'CGMES 3.0');
  await page.getByText('Merged View', { exact: true }).click();
  // Defined by all three schemas.
  await waitForDiagram(page, 'IdentifiedObject');

  // The many inheritance edges into the class would cover half of the image.
  await page
    .locator('.svelte-flow__edges')
    .evaluateAll(edges => edges.forEach(edge => (edge.style.display = 'none')));

  const identifiedObject = await centerClass(page, 'IdentifiedObject', 1.2);
  await saveAreaScreenshot(page, identifiedObject, { width: 300, height: 490 }, 'merged-view');
});
