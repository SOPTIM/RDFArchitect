// @ts-check
import { themes as prismThemes } from 'prism-react-renderer';

/** @type {import('@docusaurus/types').Config} */
const config = {
  title: 'RDFArchitect',
  tagline: 'Web-based modeling for CIM/CGMES RDF schemas and SHACL constraints',
  favicon: 'img/favicon.svg',

  url: 'https://rdfarchitect.soptim.de',
  baseUrl: '/',

  organizationName: 'SOPTIM',
  projectName: 'RDFArchitect',
  trailingSlash: false,

  onBrokenLinks: 'throw',
  onBrokenAnchors: 'throw',

  markdown: {
    mermaid: true,
    hooks: {
      onBrokenMarkdownLinks: 'throw',
    },
  },

  i18n: {
    defaultLocale: 'en',
    locales: ['en'],
  },

  presets: [
    [
      'classic',
      /** @type {import('@docusaurus/preset-classic').Options} */
      ({
        docs: {
          path: 'content',
          routeBasePath: '/',
          sidebarPath: './sidebars.js',
          editUrl:
            'https://github.com/SOPTIM/RDFArchitect/edit/main/docs/',
        },
        blog: false,
        theme: {
          customCss: './src/css/custom.css',
        },
      }),
    ],
  ],

  themes: ['@docusaurus/theme-mermaid'],
  clientModules: ['./src/clientModules/d3Transition.js'],

  plugins: [
    [
      '@docusaurus/plugin-client-redirects',
      {
        // Old page paths.
        redirects: [
          { from: '/user-guide/overview', to: '/concepts' },
          { from: '/user-guide/organising-schemas', to: '/user-guide/structuring-schemas' },
          { from: '/user-guide/workspace-and-importing', to: '/user-guide/importing' },
          { from: '/user-guide/sharing-and-exporting', to: '/user-guide/sharing' },
          { from: '/user-guide/desktop-app', to: '/user-guide/saving-workspaces' },
          { from: '/user-guide/search-and-tips', to: '/user-guide/keyboard-shortcuts' },
          { from: '/user-guide/read-only-mode', to: '/user-guide/structuring-schemas' },
          { from: '/reference/features', to: '/' },
          { from: '/reference/cim-mapping', to: '/concepts' },
          { from: '/reference/diagram-layout', to: '/developer-guide/mappings/diagram-layout' },
          { from: '/reference/bachelor-theses', to: '/reference/theses' },
          { from: '/admin-guide/backups', to: '/admin-guide/fuseki' },
          { from: '/admin-guide/monitoring', to: '/admin-guide/troubleshooting' },
          { from: '/developer-guide/overview', to: '/developer-guide/setup' },
          { from: '/developer-guide/desktop-app', to: '/developer-guide/architecture/desktop-app' },
          { from: '/developer-guide/repository-layout', to: '/developer-guide/architecture/overview' },
          { from: '/developer-guide/backend-architecture', to: '/developer-guide/architecture/backend' },
          { from: '/developer-guide/frontend-architecture', to: '/developer-guide/architecture/frontend' },
          { from: '/developer-guide/rdf-shacl-sparql', to: '/developer-guide/architecture/backend' },
          { from: '/developer-guide/cim-evaluation', to: '/developer-guide/mappings/vocabulary' },
          { from: '/developer-guide/diagram-layout-triples', to: '/developer-guide/mappings/diagram-layout' },
          { from: '/developer-guide/xmi-import-mapping', to: '/developer-guide/mappings/xmi-import-mapping' },
          { from: '/developer-guide/adding-a-feature', to: '/developer-guide/workflow/adding-a-feature' },
          { from: '/developer-guide/contribution-scenarios', to: '/developer-guide/workflow/adding-a-feature' },
          { from: '/developer-guide/testing', to: '/developer-guide/workflow/testing' },
          { from: '/developer-guide/code-style', to: '/developer-guide/workflow/code-style' },
          { from: '/developer-guide/ci-and-releases', to: '/developer-guide/workflow/releases' },
          { from: '/developer-guide/api-stability', to: '/developer-guide/workflow/releases' },
        ],
      },
    ],
  ],

  themeConfig:
    /** @type {import('@docusaurus/preset-classic').ThemeConfig} */
    ({
      image: 'img/screenshots/editor.png',
      colorMode: {
        defaultMode: 'light',
        respectPrefersColorScheme: true,
      },
      navbar: {
        logo: {
          alt: 'RDFArchitect',
          src: 'img/logo.svg',
          srcDark: 'img/logo-dark.svg',
        },
        items: [
          {
            type: 'docSidebar',
            sidebarId: 'overviewSidebar',
            position: 'left',
            label: 'Overview',
          },
          {
            type: 'docSidebar',
            sidebarId: 'userSidebar',
            position: 'left',
            label: 'User Guide',
          },
          {
            type: 'docSidebar',
            sidebarId: 'adminSidebar',
            position: 'left',
            label: 'Administration',
          },
          {
            type: 'docSidebar',
            sidebarId: 'developerSidebar',
            position: 'left',
            label: 'Developer Guide',
          },
          {
            href: 'https://github.com/SOPTIM/RDFArchitect',
            label: 'GitHub',
            position: 'right',
          },
        ],
      },
      footer: {
        style: 'dark',
        links: [
          {
            title: 'Documentation',
            items: [
              { label: 'Introduction', to: '/' },
              { label: 'Getting Started', to: '/getting-started' },
              { label: 'Concepts', to: '/concepts' },
              { label: 'User Guide', to: '/user-guide/editor' },
              { label: 'Administration', to: '/admin-guide/overview' },
              { label: 'Developer Guide', to: '/developer-guide/setup' },
            ],
          },
          {
            title: 'Project',
            items: [
              { label: 'GitHub', href: 'https://github.com/SOPTIM/RDFArchitect' },
              { label: 'Issues', href: 'https://github.com/SOPTIM/RDFArchitect/issues' },
              { label: 'Releases', href: 'https://github.com/SOPTIM/RDFArchitect/releases' },
              { label: 'Changelog', to: '/reference/changelog' },
            ],
          },
          {
            title: 'Reference',
            items: [
              { label: 'FAQ', to: '/reference/faq' },
              { label: 'Theses', to: '/reference/theses' },
              { label: 'License', href: 'https://github.com/SOPTIM/RDFArchitect/blob/main/LICENSE' },
              { label: 'Legal Notice', href: 'https://www.soptim.de/en/legal-notice/' },
            ],
          },
        ],
        copyright: `Copyright © 2024-${new Date().getFullYear()} SOPTIM AG. Licensed under Apache 2.0.`,
      },
      prism: {
        theme: prismThemes.github,
        darkTheme: prismThemes.dracula,
        additionalLanguages: ['java', 'bash', 'yaml', 'turtle', 'sparql', 'docker', 'nginx'],
      },
      docs: {
        sidebar: {
          hideable: true,
          autoCollapseCategories: false,
        },
      },
    }),
};

export default config;
