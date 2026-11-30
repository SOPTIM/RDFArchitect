import { expect } from '@playwright/test';

import { openDialogByShortcut, SHORTCUTS } from './editor.js';

/**
 * Compares two stored schemas with the Compare Schemas dialog and waits for the result page.
 * Starts on the result page: leaving the editor for it crashes the app.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} beforeWorkspace workspace of the "before" schema, its only schema is used
 * @param {string} afterWorkspace workspace of the "after" schema, its only schema is used
 * @returns {Promise<import('@playwright/test').Locator>} the package list of the result
 */
export async function compareWorkspaceSchemas(page, beforeWorkspace, afterWorkspace) {
  await page.goto('/compare');
  await page.waitForLoadState('networkidle');

  const dialog = await openDialogByShortcut(page, SHORTCUTS.compareSchemas);
  // Comparison type, then workspace and schema of each side.
  const selects = dialog.locator('select');
  await selectOnlySchema(selects.nth(1), selects.nth(2), beforeWorkspace);
  await selectOnlySchema(selects.nth(3), selects.nth(4), afterWorkspace);
  await dialog.getByRole('button', { name: 'Compare', exact: true }).click();

  const packages = page.locator('.splitpanes__pane').first();
  await packages.getByRole('button').first().waitFor();
  return packages;
}

async function selectOnlySchema(workspaceSelect, schemaSelect, workspace) {
  await workspaceSelect.selectOption(workspace);
  // The first option is the placeholder.
  await expect(schemaSelect.locator('option')).toHaveCount(2);
  await schemaSelect.selectOption({ index: 1 });
}
