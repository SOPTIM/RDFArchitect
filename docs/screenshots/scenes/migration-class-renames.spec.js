import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { compareWorkspaceSchemas } from '../support/compare.js';
import { CGMES, CGMES_2_4_15 } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';

// The wizard takes most of the window width, so a crop cannot make its text larger. A smaller
// window keeps the table readable on a docs page.
test.use({ viewport: { width: 1100, height: 800 } });

test('migration-class-renames', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 2.4.15', { Equipment: CGMES_2_4_15.Equipment });
  await importSchemas(page.request, 'CGMES 3.0', { Equipment: CGMES.Equipment });
  await compareWorkspaceSchemas(page, 'CGMES 2.4.15', 'CGMES 3.0');
  await page.getByRole('button', { name: 'Start Migration' }).click();

  // Step 1: Select Schemas, filled in from the comparison
  await page.locator('#cgmesVersionA').selectOption({ label: '2.4.15' });
  // Hides the renames that only change the namespace, so the real renames show. The label is not
  // linked to its checkbox.
  await page.getByText('Ignore prefixes').locator('..').getByRole('checkbox').check();
  const continueButton = page.getByRole('button', { name: 'Continue' });
  await continueButton.click();

  // Step 2: Validate Schemas
  await currentStep(page, 'Step 2').waitFor();
  await continueButton.click();

  // Step 3: Review Class Renames. Equipment has no renames apart from the prefix, so one is linked
  // by hand: LimitTypeKind is replaced by LimitKind in CGMES 3.0.
  await currentStep(page, 'Step 3').waitFor();
  const limitType = page.getByRole('row').filter({ hasText: 'LimitTypeKind' });
  await limitType.getByRole('button', { name: '+ Link' }).click();
  await limitType.locator('label').getByText('LimitKind', { exact: true }).click();
  await limitType.getByRole('button', { name: 'Close' }).click();
  await limitType.getByText('Renamed', { exact: true }).waitFor();

  const wizard = page.locator('.rounded-lg.bg-white.shadow-md', {
    has: currentStep(page, 'Step 3'),
  });
  await saveElementScreenshot(page, wizard, 'migration-class-renames');
});

/**
 * Returns the title of a step if it is the current step of the wizard. The wizard marks the current
 * step only by its bold font.
 */
function currentStep(page, title) {
  return page.locator('span.font-bold', { hasText: title });
}
