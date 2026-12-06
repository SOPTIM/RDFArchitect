import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { classEditor, openClass, widenClassEditor } from '../support/class-editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

test('class-editor', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  await openClass(page, {
    workspace: 'CGMES 3.0',
    schema: 'Equipment',
    classIri: 'http://iec.ch/TC57/CIM100#ACLineSegment',
  });
  await widenClassEditor(page, 150);

  // Moves the border above the comment up to the associations, so that no empty space is left.
  const border = await classEditor(page).locator('.splitpanes__splitter').boundingBox();
  await page.mouse.move(border.x + border.width / 2, border.y + border.height / 2);
  await page.mouse.down();
  await page.mouse.move(border.x + border.width / 2, border.y - 130, { steps: 10 });
  await page.mouse.up();

  await saveElementScreenshot(page, classEditor(page), 'class-editor', { margin: 0 });
});
