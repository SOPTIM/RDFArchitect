// @ts-check

/** @param {string} label @param {any[]} items */
const group = (label, items) => ({type: 'category', label, collapsed: false, items});

/** @type {import('@docusaurus/plugin-content-docs').SidebarsConfig} */
const sidebars = {
  overviewSidebar: [
    'intro',
    'getting-started',
    'concepts',
    'reference/changelog',
    'reference/theses',
    'reference/faq',
    'reference/public-api',
  ],

  userSidebar: [
    group('Basics', [
      'user-guide/editor',
      'user-guide/importing',
      'user-guide/saving-workspaces',
      'user-guide/keyboard-shortcuts',
    ]),
    group('Modelling', [
      'user-guide/structuring-schemas',
      'user-guide/editing-classes',
      'user-guide/namespaces',
      'user-guide/profile-header',
      'user-guide/working-across-schemas',
      'user-guide/diagrams',
      'user-guide/shacl',
      'user-guide/validation',
    ]),
    group('Versions', [
      'user-guide/history',
      'user-guide/comparing-schemas',
      'user-guide/migration',
    ]),
    group('Sharing', [
      'user-guide/exporting',
      'user-guide/sharing',
    ]),
  ],

  adminSidebar: [
    'admin-guide/overview',
    'admin-guide/installation',
    'admin-guide/configuration',
    'admin-guide/fuseki',
    'admin-guide/security',
    'admin-guide/upgrading',
    'admin-guide/troubleshooting',
  ],

  developerSidebar: [
    'developer-guide/setup',
    group('Architecture', [
      'developer-guide/architecture/overview',
      'developer-guide/architecture/backend',
      'developer-guide/architecture/frontend',
      'developer-guide/architecture/desktop-app',
    ]),
    group('Feature Internals', [
      'developer-guide/internals/change-history',
      'developer-guide/internals/validation',
      'developer-guide/internals/shacl-generation',
      'developer-guide/internals/schema-comparison',
      'developer-guide/internals/migration',
      'developer-guide/internals/workspace-file',
      'developer-guide/internals/git-import',
      'developer-guide/internals/snapshots',
      'developer-guide/internals/documentation-export',
    ]),
    group('Formats and Mappings', [
      'developer-guide/mappings/vocabulary',
      'developer-guide/mappings/diagram-layout',
      'developer-guide/mappings/xmi-import-mapping',
    ]),
    group('Workflow', [
      'developer-guide/workflow/adding-a-feature',
      'developer-guide/workflow/testing',
      'developer-guide/workflow/code-style',
      'developer-guide/workflow/continuous-integration',
      'developer-guide/workflow/releases',
      'developer-guide/workflow/screenshots',
    ]),
  ],
};

export default sidebars;
