import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { openPackage } from '../support/editor.js';
import { CGMES_2_4_15 } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

const MAX_EXPAND_CLICKS = 100;

// The dialog takes a third of the window width; at the default width the class names are cut off.
test.use({ viewport: { width: 2700, height: 1600 } });

test('delete-dialog', async ({ page }) => {
  // CGMES 3.0 Equipment has a single package, so deleting it affects nothing outside of it.
  await importSchemas(page.request, 'CGMES 2.4.15', { Equipment: CGMES_2_4_15.Equipment });
  await openPackage(page, {
    workspace: 'CGMES 2.4.15',
    schema: 'Equipment',
    packageIri: 'http://iec.ch/TC57/2013/CIM-schema-cim16#Package_OperationalLimits',
  });

  await page.getByText('OperationalLimits', { exact: true }).click({ button: 'right' });
  await page.getByRole('menuitem', { name: 'Delete Package' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.waitFor();
  await page.waitForLoadState('networkidle');
  // Expanded entries can show further collapsed entries.
  const collapsed = dialog.locator('button[aria-label="Expand"]:enabled');
  // The entries become expandable only after the dialog has loaded the affected resources.
  await collapsed.first().waitFor();
  for (let clicks = 0; (await collapsed.count()) > 0; clicks++) {
    if (clicks === MAX_EXPAND_CLICKS) {
      throw new Error('The entries of the dialog do not expand');
    }
    await collapsed.first().click();
  }
  // Collapses some classes, so that the dialog stays short and still shows every kind of entry.
  for (const label of ['OperationalLimitSet', 'OperationalLimitDirectionKind']) {
    await dialog
      .locator('div.py-2', { has: page.getByText(label, { exact: true }) })
      .getByRole('button', { name: 'Collapse' })
      .click();
  }

  await saveElementScreenshot(page, dialog, 'delete-dialog');
});
