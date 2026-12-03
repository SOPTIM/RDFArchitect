import { test } from '@playwright/test';

import { hidePageContent, openDialogByShortcut, SHORTCUTS } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

test('import-schema', async ({ page }) => {
  await page.goto('/mainpage');
  await page.waitForLoadState('networkidle');

  const dialog = await openDialogByShortcut(page, SHORTCUTS.importSchema);
  await dialog.getByLabel('Workspace').fill('CGMES 3.0');
  await dialog
    .locator('input[type="file"]')
    .first()
    .setInputFiles([CGMES.Equipment, CGMES.Topology, CGMES.SteadyStateHypothesis]);
  await dialog.getByRole('button', { name: 'Import', exact: true }).click();
  await dialog.getByRole('button', { name: 'Close', exact: true }).waitFor();
  await hidePageContent(page);

  await saveElementScreenshot(page, dialog, 'import-schema');
});
