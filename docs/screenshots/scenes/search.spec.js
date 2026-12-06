import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import { openPackage } from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveElementScreenshot } from '../support/screenshot.js';
import { hideRepeatedResults, search, searchArea } from '../support/search.js';

const RESULT_ROWS = 10;

test('search', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', {
    Equipment: CGMES.Equipment,
    Topology: CGMES.Topology,
  });
  await openPackage(page, {
    workspace: 'CGMES 3.0',
    schema: 'Topology',
    packageIri: 'http://iec.ch/TC57/ns/CIM/Topology-EU#Package_TopologyProfile',
  });

  const results = await search(page, 'Terminal');
  await hideRepeatedResults(results);
  // Shows more results than the list does by default and ends the list on a full row.
  await results.evaluate((list, rowCount) => {
    list.style.maxHeight = 'none';
    const rows = [...list.querySelectorAll('button, [role="button"]')].filter(
      row => row.offsetParent,
    );
    const lastRow = rows[Math.min(rows.length, rowCount) - 1];
    const height = lastRow.getBoundingClientRect().bottom - list.getBoundingClientRect().top;
    list.style.maxHeight = `${height}px`;
  }, RESULT_ROWS);

  // From the left edge of the window to the results, with the editor behind them, so readers see
  // where the search is.
  const workspaceTabs = page.getByRole('tablist', { name: 'Workspaces' });
  await saveElementScreenshot(page, workspaceTabs.or(searchArea(page)), 'search', {
    hideDiagrams: false,
  });
});
