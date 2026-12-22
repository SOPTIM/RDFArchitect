import { test } from '@playwright/test';

import { importConstraintsFile, importSchemas } from '../support/backend.js';
import { CGMES, CGMES_PROF, CGMES_SHACL } from '../support/profiles.js';
import { savePageScreenshot } from '../support/screenshot.js';

// The editor fills the window; a smaller window keeps the file list readable on a docs page.
test.use({ viewport: { width: 1400, height: 800 } });

test('constraints-profiles', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', {
    Equipment: CGMES.Equipment,
    Topology: CGMES.Topology,
  });
  for (const file of [...Object.values(CGMES_SHACL), ...Object.values(CGMES_PROF)]) {
    await importConstraintsFile(page.request, 'CGMES 3.0', file);
  }

  await page.goto('/shacl');
  await page.getByLabel('Applies to').selectOption('Topology');
  await page.getByRole('list', { name: 'Files' }).getByText('missing').first().waitFor();

  await savePageScreenshot(page, 'constraints-profiles');
});
