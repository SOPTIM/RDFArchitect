import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { openClass, widenClassEditor, zoomToClass } from '../support/class-editor.js';
import { hideClasses } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { savePageScreenshot } from '../support/screenshot.js';

// The image shows the whole window. At the default size its text would be too small on a docs page.
test.use({ viewport: { width: 1280, height: 800 } });

test('editor', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', {
    GeographicalLocation: CGMES.GeographicalLocation,
  });
  await openClass(page, {
    workspace: 'CGMES 3.0',
    schema: 'GeographicalLocation',
    classIri: 'http://iec.ch/TC57/CIM100#PositionPoint',
  });
  await widenClassEditor(page, 150);
  await zoomToClass(page, 'PositionPoint', 120);
  await hideClasses(page, [
    'Boolean',
    'Date',
    'DateTime',
    'Integer',
    'Status',
    'StreetDetail',
    'StreetAddress',
    'String',
    'TownDetail',
  ]);
  await page.locator('.svelte-flow__attribution').evaluate(link => (link.style.display = 'none'));

  await savePageScreenshot(page, 'editor');
});
