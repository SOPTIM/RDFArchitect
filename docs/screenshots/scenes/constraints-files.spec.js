import { readFile } from 'node:fs/promises';

import { test } from '@playwright/test';

import { importConstraintsFile, importSchemas } from '../support/backend.js';
import { CGMES, CGMES_SHACL } from '../support/profiles.js';
import { savePageScreenshot } from '../support/screenshot.js';

const SHAPE = 'eq:ACLineSegment.r-datatype';

// The editor fills the window; a smaller window keeps the Turtle readable on a docs page.
test.use({ viewport: { width: 1400, height: 800 } });

test('constraints-files', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', {
    Equipment: CGMES.Equipment,
    Topology: CGMES.Topology,
  });
  for (const file of [CGMES_SHACL.EquipmentComplex, CGMES_SHACL.TopologySimple]) {
    await importConstraintsFile(page.request, 'CGMES 3.0', file);
  }
  const shown = await importConstraintsFile(
    page.request,
    'CGMES 3.0',
    CGMES_SHACL.EquipmentSimple,
  );
  const lines = (await readFile(CGMES_SHACL.EquipmentSimple, 'utf8')).split('\n');
  const line = lines.findIndex(text => text.startsWith(SHAPE)) + 1;

  await page.goto(`/shacl?${new URLSearchParams({ file: shown.id, line })}`);
  await page.getByRole('heading', { name: shown.name }).waitFor();
  await page.locator('.monaco-editor .view-lines').getByText(SHAPE).waitFor();
  await page.getByRole('region', { name: 'Problems' }).getByText('No problems found.').waitFor();

  // The list then shows the errors of the Equipment Complex file.
  await page.getByRole('button', { name: 'Check all files' }).click();
  await page.getByText('Checked all files').waitFor();
  await page.getByText('Checked all files').waitFor({ state: 'hidden' });

  await savePageScreenshot(page, 'constraints-files');
});
