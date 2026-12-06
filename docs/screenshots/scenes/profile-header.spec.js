import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import {
  hidePageContent,
  openDialogByShortcut,
  openPackage,
  SHORTCUTS,
} from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

// The dialog takes two thirds of the window width and three quarters of its height. This window
// keeps the dialog narrow enough to read on a docs page and tall enough to show all entries.
test.use({ viewport: { width: 1600, height: 1600 } });

test('profile-header', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  await openPackage(page, {
    workspace: 'CGMES 3.0',
    schema: 'Equipment',
    packageIri: 'http://iec.ch/TC57/ns/CIM/CoreEquipment-EU#Package_CoreEquipmentProfile',
  });

  const dialog = await openDialogByShortcut(page, SHORTCUTS.editProfileHeader);
  await hidePageContent(page);

  await saveElementScreenshot(page, dialog, 'profile-header');
});
