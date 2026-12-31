import { readFile } from 'node:fs/promises';

import { test } from '@playwright/test';

import {
  importConstraintsFile,
  importSchemas,
  replaceConstraintsFileText,
} from '../support/backend.js';
import { CGMES, CGMES_SHACL } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

// A smaller window keeps the Turtle readable on a docs page.
test.use({ viewport: { width: 1400, height: 600 } });

test('constraints-line-diff', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  const file = await importConstraintsFile(
    page.request,
    'CGMES 3.0',
    CGMES_SHACL.EquipmentSimple,
  );
  const text = await readFile(CGMES_SHACL.EquipmentSimple, 'utf8');
  await replaceConstraintsFileText(
    page.request,
    'CGMES 3.0',
    file,
    text.replace('sh:Violation', 'sh:Warning'),
  );

  await page.goto('/changelog?scope=workspace');
  await page.locator('.nav-entry', { hasText: 'CGMES 3.0' }).click();
  const change = page.locator('tr', { hasText: `Changed ${file.name}` });
  await change.getByTitle('Toggle details').click();
  await page.getByRole('button', { name: 'Show changes' }).click();
  await page.getByText('+1 −1 lines').waitFor();

  await saveElementScreenshot(page, page.getByRole('dialog'), 'constraints-line-diff');
});
