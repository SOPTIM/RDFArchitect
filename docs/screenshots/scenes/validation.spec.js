import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { openWorkspace } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

// The report takes the full window width, so a crop cannot make its text larger. A smaller window
// keeps the findings readable on a docs page.
test.use({ viewport: { width: 1200, height: 1000 } });

test('validation', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', {
    Equipment: CGMES.Equipment,
    Topology: CGMES.Topology,
    SteadyStateHypothesis: CGMES.SteadyStateHypothesis,
  });
  // Without a package: leaving an open diagram for the report crashes the app.
  await openWorkspace(page, 'CGMES 3.0');

  await page.getByRole('tab', { name: 'CGMES 3.0' }).click({ button: 'right' });
  await page.getByRole('menuitem', { name: 'Validate Workspace' }).click();
  await page.getByText('Attribute has different multiplicities in different schemas.').click();
  await page.getByRole('button', { name: 'Open Class' }).first().waitFor();

  // The report page has no landmark; its title and report are the children of its only container.
  const report = page.locator('.bg-window-background.p-6 > *');
  await saveElementScreenshot(page, report, 'validation');
});
