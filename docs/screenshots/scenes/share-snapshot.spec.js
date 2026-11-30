import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { openDialogByShortcut, openWorkspace, SHORTCUTS } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

test('share-snapshot', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  await openWorkspace(page, 'CGMES 3.0');

  const dialog = await openDialogByShortcut(page, SHORTCUTS.shareSnapshot);
  await dialog.getByRole('button', { name: 'Share Snapshot' }).click();
  await dialog.getByTitle('Copy to clipboard').waitFor();

  await saveElementScreenshot(page, dialog, 'share-snapshot');
});
