import { test } from '@playwright/test';

import { createEmptySchema, importSchemas } from '../support/backend.js';
import { classNode, openPackage } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

test('core-package-dialog', async ({ page }) => {
  // The empty schema has no Core package, so extending with inheritance asks for one.
  await importSchemas(page.request, 'Extension', { Equipment: CGMES.Equipment });
  await createEmptySchema(page.request, 'Extension', 'MyExtension');
  await openPackage(page, {
    workspace: 'Extension',
    schema: 'Equipment',
    packageIri: 'http://iec.ch/TC57/ns/CIM/CoreEquipment-EU#Package_CoreEquipmentProfile',
  });

  await classNode(page, 'ACLineSegment')
    .getByText('ACLineSegment', { exact: true })
    .first()
    .click({ button: 'right' });
  await page.getByRole('menuitem', { name: 'Extend Class' }).hover();
  await page.getByRole('menuitem', { name: 'With Inheritance' }).hover();
  await page.getByRole('menuitem', { name: 'MyExtension' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByText('Target package').waitFor();
  // The closing animation of the context menu is cancelled when it unmounts; wait until it is gone.
  await page.getByRole('menu').first().waitFor({ state: 'detached' });
  await page.waitForLoadState('networkidle');

  await saveElementScreenshot(page, dialog, 'core-package-dialog');
});
