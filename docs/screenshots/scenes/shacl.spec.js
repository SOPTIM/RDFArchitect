import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { classEditor, openClass } from '../support/class-editor.js';
import { hidePageContent } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

// The dialog takes three fifths of the window width. This window keeps it narrow enough to read
// on a docs page and tall enough to show the shape list below the expanded shapes, ending on a
// full line.
test.use({ viewport: { width: 1600, height: 1166 } });

test('shacl', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  await openClass(page, {
    workspace: 'CGMES 3.0',
    schema: 'Equipment',
    classIri: 'http://iec.ch/TC57/CIM100#ACLineSegment',
  });

  await classEditor(page).getByTitle('View Constraints (SHACL)', { exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Generated Constraints' }).click();
  await dialog.getByText('ACLineSegment:', { exact: true }).click();
  await dialog.getByText('ACLineSegment.bch:', { exact: true }).click();
  await dialog.locator('.monaco-editor .view-lines').nth(1).waitFor();
  await hidePageContent(page);
  // Monaco shows its scrollbars while the mouse is over an editor and for a moment after a layout
  // change.
  await page.mouse.move(0, 0);
  await dialog
    .locator('.monaco-scrollable-element > .scrollbar.visible')
    .first()
    .waitFor({ state: 'detached' });

  await saveElementScreenshot(page, dialog, 'shacl');
});
