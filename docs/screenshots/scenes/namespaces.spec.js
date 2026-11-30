import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { openDialogByShortcut, openPackage, SHORTCUTS } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

test('namespaces', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', {
    Equipment: CGMES.Equipment,
    DiagramLayout: CGMES.DiagramLayout,
  });
  await openPackage(page, {
    workspace: 'CGMES 3.0',
    schema: 'DiagramLayout',
    packageIri: 'http://iec.ch/TC57/ns/CIM/DiagramLayout-EU#Package_DiagramLayoutProfile',
  });

  const dialog = await openDialogByShortcut(page, SHORTCUTS.editNamespaces);

  await saveElementScreenshot(page, dialog, 'namespaces');
});
