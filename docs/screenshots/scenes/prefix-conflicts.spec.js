import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { openDialogByShortcut, SHORTCUTS } from '../support/editor.js';
import { CGMES, CGMES_2_4_15 } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

test('prefix-conflicts', async ({ page }) => {
  await importSchemas(page.request, 'CGMES', { Equipment: CGMES.Equipment });
  await page.goto('/mainpage');
  await page.waitForLoadState('networkidle');

  const dialog = await openDialogByShortcut(page, SHORTCUTS.importSchema);
  await dialog.getByLabel('Workspace').fill('CGMES');
  await dialog.locator('input[type="file"]').first().setInputFiles(CGMES_2_4_15.Equipment);
  await dialog.locator('input[type="text"]').last().fill('Equipment 2.4.15');
  await dialog.getByRole('button', { name: 'Import', exact: true }).click();
  await dialog.getByRole('button', { name: 'Continue import' }).waitFor();
  await page.waitForLoadState('networkidle');

  await saveElementScreenshot(page, dialog, 'prefix-conflicts');
});
