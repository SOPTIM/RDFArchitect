import { test } from '@playwright/test';

import { addAttribute, importSchemas, updateClass } from '../support/backend.js';
import { CGMES } from '../support/profiles.js';
import { savePageScreenshot } from '../support/screenshot.js';

const CIM = 'http://iec.ch/TC57/CIM100#';
const SUBSTATION = { workspace: 'CGMES 3.0', schema: 'Equipment', label: 'Substation' };

// The tables take the full window width, so a crop cannot make their text larger. A smaller window
// keeps the triples readable on a docs page.
test.use({ viewport: { width: 1200, height: 900 } });

test('changelog', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  // Two changes of one class.
  await updateClass(page.request, SUBSTATION, {
    comment:
      'A collection of equipment through which electric energy in bulk is passed for the ' +
      'purposes of switching or modifying its characteristics.',
  });
  await addAttribute(page.request, SUBSTATION, {
    label: 'ratedVoltage',
    prefix: CIM,
    domain: `${CIM}Substation`,
    stereotypes: ['http://iec.ch/TC57/NonStandard/UML#attribute'],
    multiplicity: 'M:0..1',
    dataType: { label: 'Voltage', prefix: CIM, type: 'PRIMITIVE' },
    comment: 'Rated voltage of the substation.',
  });

  // Opened with a page load: leaving the editor for it crashes the app.
  await page.goto('/changelog?scope=workspace');
  const workspace = page.locator('.nav-entry', { hasText: 'CGMES 3.0' });
  await workspace.click();
  await workspace.locator('.nav-entry__chevron').click();

  const change = page.locator('tr', { hasText: 'Updated class "Substation"' });
  await change.getByTitle('Toggle details').click();
  await page.getByText('Additions', { exact: true }).click();
  await page.getByText('Deletions', { exact: true }).click();
  // Both tables have an Object column; the second one shows that both are expanded.
  await page.getByText('Object', { exact: true }).nth(1).waitFor();

  await savePageScreenshot(page, 'changelog');
});
