import { test } from '@playwright/test';

import { importSchemas } from '../support/backend.js';
import {
  associationEdge,
  clickEdge,
  hideClasses,
  openPackage,
  rearrangeDiagram,
  toggleFilter,
} from '../support/editor.js';
import { CGMES } from '../support/profiles.js';
import { saveAreaScreenshot } from '../support/screenshot.js';
import { centerElement } from '../support/viewport.js';

test('edge-points', async ({ page }) => {
  await importSchemas(page.request, 'CGMES 3.0', { DiagramLayout: CGMES.DiagramLayout });
  await openPackage(page, {
    workspace: 'CGMES 3.0',
    schema: 'DiagramLayout',
    packageIri: 'http://iec.ch/TC57/ns/CIM/DiagramLayout-EU#Package_DiagramLayoutProfile',
  });
  await toggleFilter(page, 'Enum Entries');
  await rearrangeDiagram(page);
  await hideClasses(page, [
    'AngleDegrees',
    'Boolean',
    'Date',
    'Float',
    'Integer',
    'String',
    'UnitMultiplier',
    'UnitSymbol',
  ]);

  // The association Diagram.DiagramStyle has a bend point and a docking point after the layout.
  const edge = await associationEdge(page, 'Diagram', 'DiagramStyle');
  await clickEdge(page, edge, 0.3);

  await centerElement(edge, 1.2);
  await saveAreaScreenshot(page, edge, { width: 1020, height: 330 }, 'edge-points');
});
