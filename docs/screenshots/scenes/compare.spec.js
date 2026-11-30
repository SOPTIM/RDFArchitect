import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { compareWorkspaceSchemas } from '../support/compare.js';
import { CGMES, CGMES_2_4_15 } from '../support/profiles.js';
import { savePageScreenshot, waitUntilStable } from '../support/screenshot.js';

// The change tables take the full window width, so a crop cannot make their text larger. A smaller
// window keeps the changes readable on a docs page.
test.use({ viewport: { width: 1300, height: 900 } });

test('compare', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 2.4.15', { Equipment: CGMES_2_4_15.Equipment });
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  const packages = await compareWorkspaceSchemas(page, 'CGMES 2.4.15', 'CGMES 3.0');

  // The logo of the toolbar overlaps the first entry for Playwright's hit test.
  await packages.getByRole('button', { name: 'ControlArea', exact: true }).dispatchEvent('click');
  // Collapses the package changes, so that the first class card moves up.
  await page.getByRole('heading', { name: 'Package Changes' }).click();
  await waitUntilStable(page, page.getByRole('heading', { name: 'Class Changes' }).first());

  await savePageScreenshot(page, 'compare');
});
