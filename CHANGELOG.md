# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2.0.0] - 2026-12-03

### Breaking Changes

- RDFA-828: Define the public API and remove the deprecated import job routes ([1d47d6cc](https://github.com/SOPTIM/RDFArchitect/commit/1d47d6cc), [#356](https://github.com/SOPTIM/RDFArchitect/pull/356))
- RDFA-807: Rename graph URI, dataset and graph to schema name, workspace and schema ([cb232399](https://github.com/SOPTIM/RDFArchitect/commit/cb232399), [#313](https://github.com/SOPTIM/RDFArchitect/pull/313))

### Added

- RDFA-822: Add a desktop app for Windows, macOS and Linux ([bcc1030d](https://github.com/SOPTIM/RDFArchitect/commit/bcc1030d), [#316](https://github.com/SOPTIM/RDFArchitect/pull/316))
- RDFA-834: Replace CodeMirror with the Monaco editor in the SHACL dialogs ([5f88a178](https://github.com/SOPTIM/RDFArchitect/commit/5f88a178), [#346](https://github.com/SOPTIM/RDFArchitect/pull/346))
- RDFA-729: Migration of complex N:N property changes ([780b9bb0](https://github.com/SOPTIM/RDFArchitect/commit/780b9bb0), [#288](https://github.com/SOPTIM/RDFArchitect/pull/288))
- RDFA-633: Enterprise Architect XMI import ([9dd92d31](https://github.com/SOPTIM/RDFArchitect/commit/9dd92d31), [#295](https://github.com/SOPTIM/RDFArchitect/pull/295))
- RDFA-550: Diagram Layout (DL) mapping page ([821a7b00](https://github.com/SOPTIM/RDFArchitect/commit/821a7b00), [#312](https://github.com/SOPTIM/RDFArchitect/pull/312))
- RDFA-808: Workspace export import () ([4570e976](https://github.com/SOPTIM/RDFArchitect/commit/4570e976), [#308](https://github.com/SOPTIM/RDFArchitect/pull/308))

### Changed

- RDFA-748: Create the documentation screenshots with Playwright ([5a8f0e2c](https://github.com/SOPTIM/RDFArchitect/commit/5a8f0e2c), [#350](https://github.com/SOPTIM/RDFArchitect/pull/350))
- RDFA-748: Restructure and rewrite the documentation ([82ef441e](https://github.com/SOPTIM/RDFArchitect/commit/82ef441e), [#349](https://github.com/SOPTIM/RDFArchitect/pull/349))
- RDFA-822: Keep unused libraries out of the application jar ([c8d45e41](https://github.com/SOPTIM/RDFArchitect/commit/c8d45e41), [#333](https://github.com/SOPTIM/RDFArchitect/pull/333))
- RDFA-645: Read a property's sh:order from the graph instead of a query per shape ([655006ef](https://github.com/SOPTIM/RDFArchitect/commit/655006ef), [#324](https://github.com/SOPTIM/RDFArchitect/pull/324))
- RDFA-784: Add AGENTS.md with rules for coding agents ([06ac2798](https://github.com/SOPTIM/RDFArchitect/commit/06ac2798), [#327](https://github.com/SOPTIM/RDFArchitect/pull/327))

### Fixed

- RDFA-833: Copy SHACL shapes with cyclic blank-node lists ([56c4ca72](https://github.com/SOPTIM/RDFArchitect/commit/56c4ca72), [#345](https://github.com/SOPTIM/RDFArchitect/pull/345))
- RDFA-832: Map CIM primitives to existing XSD datatypes ([eaa05a38](https://github.com/SOPTIM/RDFArchitect/commit/eaa05a38), [#343](https://github.com/SOPTIM/RDFArchitect/pull/343))
- RDFA-645: Read decimal sh:order of property shapes ([fc5bfa78](https://github.com/SOPTIM/RDFArchitect/commit/fc5bfa78), [#341](https://github.com/SOPTIM/RDFArchitect/pull/341))
- RDFA-645: Send custom SHACL to the backend as plain text ([36ef8a2c](https://github.com/SOPTIM/RDFArchitect/commit/36ef8a2c), [#338](https://github.com/SOPTIM/RDFArchitect/pull/338))
- RDFA-818: Keep the diagram view on reload and fix edge point editing (, GH-336) ([11c3d6d2](https://github.com/SOPTIM/RDFArchitect/commit/11c3d6d2), [#337](https://github.com/SOPTIM/RDFArchitect/pull/337))
- RDFA-822: Keep a workspace active while the session has one ([b55f03b2](https://github.com/SOPTIM/RDFArchitect/commit/b55f03b2), [#334](https://github.com/SOPTIM/RDFArchitect/pull/334))

## [1.8.0] - 2026-11-12

### Added

- RDFA-516: Multi-segment edges with bend and docking points ([d01b90b0](https://github.com/SOPTIM/RDFArchitect/commit/d01b90b0), [#202](https://github.com/SOPTIM/RDFArchitect/pull/202))
- RDFA-672: Changelog ([bf033b61](https://github.com/SOPTIM/RDFArchitect/commit/bf033b61), [#282](https://github.com/SOPTIM/RDFArchitect/pull/282))
- RDFA-670: Workspace transactions/undo-redo refactoring ([6d4e78d8](https://github.com/SOPTIM/RDFArchitect/commit/6d4e78d8), [#281](https://github.com/SOPTIM/RDFArchitect/pull/281))

### Fixed

- RDFA-747: Migration bugfixes ([4021c7ff](https://github.com/SOPTIM/RDFArchitect/commit/4021c7ff), [#280](https://github.com/SOPTIM/RDFArchitect/pull/280))

## [1.7.0] - 2026-10-29

### Added

- RDFA-760: Drag and drop schema files into the editor ([863de33a](https://github.com/SOPTIM/RDFArchitect/commit/863de33a), [#284](https://github.com/SOPTIM/RDFArchitect/pull/284))
- RDFA-720: Name a schema by its profile, not by its graph URI ([884a3c6a](https://github.com/SOPTIM/RDFArchitect/commit/884a3c6a), [#265](https://github.com/SOPTIM/RDFArchitect/pull/265))
- RDFA-690: Deep link to classes, attributes, associations and enum entries; embeddable-session handshake ([aeaff0ea](https://github.com/SOPTIM/RDFArchitect/commit/aeaff0ea), [#252](https://github.com/SOPTIM/RDFArchitect/pull/252))
- RDFA-591: Resolve namespace-prefix conflicts on import ([ac2d4111](https://github.com/SOPTIM/RDFArchitect/commit/ac2d4111), [#277](https://github.com/SOPTIM/RDFArchitect/pull/277))
- RDFA-700: Workspace validation ([76febb63](https://github.com/SOPTIM/RDFArchitect/commit/76febb63), [#275](https://github.com/SOPTIM/RDFArchitect/pull/275))
- RDFA-471: Import in the background with progress in the dialog ([f49fa388](https://github.com/SOPTIM/RDFArchitect/commit/f49fa388), [#243](https://github.com/SOPTIM/RDFArchitect/pull/243))
- RDFA-636: Open editors from diagram elements ([bf6d0985](https://github.com/SOPTIM/RDFArchitect/commit/bf6d0985), [#272](https://github.com/SOPTIM/RDFArchitect/pull/272))

### Fixed

- Fixed association updates being shown incorrectly ([45a149c6](https://github.com/SOPTIM/RDFArchitect/commit/45a149c6), [#279](https://github.com/SOPTIM/RDFArchitect/pull/279))
- RDFA-752: Fixed profile header deletion not working correctly ([ae7119b8](https://github.com/SOPTIM/RDFArchitect/commit/ae7119b8), [#278](https://github.com/SOPTIM/RDFArchitect/pull/278))
- Refactored backend and frontend logic concerning label layout data ([00023bbf](https://github.com/SOPTIM/RDFArchitect/commit/00023bbf), [#266](https://github.com/SOPTIM/RDFArchitect/pull/266))
- RDFA-738: Apply a changed fixed value only to the attribute it belongs to ([d8097805](https://github.com/SOPTIM/RDFArchitect/commit/d8097805), [#270](https://github.com/SOPTIM/RDFArchitect/pull/270))

## [1.6.0] - 2026-09-10

### Added

- RDFA-705: Added support for attribute stereotypes ([756d5a38](https://github.com/SOPTIM/RDFArchitect/commit/756d5a38), [#251](https://github.com/SOPTIM/RDFArchitect/pull/251))
- RDFA-624: Generate change protocol during migration ([1f66539](https://github.com/SOPTIM/RDFArchitect/commit/1f66539), [#200](https://github.com/SOPTIM/RDFArchitect/pull/200))

### Fixed

- RDFA-732: Persist a new association into its named graph ([f13d04b7](https://github.com/SOPTIM/RDFArchitect/commit/f13d04b7), [#267](https://github.com/SOPTIM/RDFArchitect/pull/267))
- GH-254: Profile header datatypes overwritten with entry IRIs ([fda98707](https://github.com/SOPTIM/RDFArchitect/commit/fda98707), [#257](https://github.com/SOPTIM/RDFArchitect/pull/257))
- GH-256: Keep the diagram from freezing on an unlaid-out layout ([0b308207](https://github.com/SOPTIM/RDFArchitect/commit/0b308207), [#260](https://github.com/SOPTIM/RDFArchitect/pull/260))

## [1.5.0] - 2026-09-07

### Added

- RDFA-586: Movable multiplicity labels ([3a739ec6](https://github.com/SOPTIM/RDFArchitect/commit/3a739ec6), [#244](https://github.com/SOPTIM/RDFArchitect/pull/244))
- RDFA-674: Merged view style for custom diagrams ([c7e8c96e](https://github.com/SOPTIM/RDFArchitect/commit/c7e8c96e), [#237](https://github.com/SOPTIM/RDFArchitect/pull/237))
- RDFA-699: Multiprofile maintenance ([9050d16b](https://github.com/SOPTIM/RDFArchitect/commit/9050d16b), [#233](https://github.com/SOPTIM/RDFArchitect/pull/233))
- RDFA-483: Central frontend store ([64d25ac1](https://github.com/SOPTIM/RDFArchitect/commit/64d25ac1), [#128](https://github.com/SOPTIM/RDFArchitect/pull/128))

### Changed

- Document required npm run api:generate step ([c7841484](https://github.com/SOPTIM/RDFArchitect/commit/c7841484), [#248](https://github.com/SOPTIM/RDFArchitect/pull/248))

### Fixed

- RDFA-719: Show association labels in diagrams ([33e6fd9c](https://github.com/SOPTIM/RDFArchitect/commit/33e6fd9c), [#255](https://github.com/SOPTIM/RDFArchitect/pull/255))
- RDFA-710: Restore share snapshot ([0b0c3fa3](https://github.com/SOPTIM/RDFArchitect/commit/0b0c3fa3), [#247](https://github.com/SOPTIM/RDFArchitect/pull/247))
- RDFA-704: Package diagram scope ([77e72d73](https://github.com/SOPTIM/RDFArchitect/commit/77e72d73), [#238](https://github.com/SOPTIM/RDFArchitect/pull/238))
- Fix backend url in frontend docker container ([b2d39c34](https://github.com/SOPTIM/RDFArchitect/commit/b2d39c34), [#241](https://github.com/SOPTIM/RDFArchitect/pull/241))

## [1.4.0] - 2026-08-20

### Added

- RDFA-552: Paste options dialog ([c777ea98](https://github.com/SOPTIM/RDFArchitect/commit/c777ea98), [#218](https://github.com/SOPTIM/RDFArchitect/pull/218))
- RDFA-582: Show properties from other profiles ([1e640a98](https://github.com/SOPTIM/RDFArchitect/commit/1e640a98), [#209](https://github.com/SOPTIM/RDFArchitect/pull/209))

### Changed

- RDFA-684: Rename workspaces and graphs ([fb11b0b5](https://github.com/SOPTIM/RDFArchitect/commit/fb11b0b5), [#227](https://github.com/SOPTIM/RDFArchitect/pull/227))
- RDFA-696: Workspaces as tabs ([065d0f58](https://github.com/SOPTIM/RDFArchitect/commit/065d0f58), [#226](https://github.com/SOPTIM/RDFArchitect/pull/226))

### Fixed

- RDFA-694: Delete class bugs ([ceda2a90](https://github.com/SOPTIM/RDFArchitect/commit/ceda2a90), [#224](https://github.com/SOPTIM/RDFArchitect/pull/224))

## [1.3.0] - 2026-08-12

### Added

- RDFA-644: Export profile documentation as HTML and AsciiDoc ([43e87cb7](https://github.com/SOPTIM/RDFArchitect/commit/43e87cb7), [#211](https://github.com/SOPTIM/RDFArchitect/pull/211))
- RDFA-581: Added graph shortnames/dcat:keyword usage instead of graph name ([d0197d0d](https://github.com/SOPTIM/RDFArchitect/commit/d0197d0d), [#219](https://github.com/SOPTIM/RDFArchitect/pull/219))
- RDFA-669: Create diagram from add to dialog ([0e2b48d6](https://github.com/SOPTIM/RDFArchitect/commit/0e2b48d6), [#215](https://github.com/SOPTIM/RDFArchitect/pull/215))
- RDFA-681: Show inherited properties in class editor ([5d2f4177](https://github.com/SOPTIM/RDFArchitect/commit/5d2f4177), [#208](https://github.com/SOPTIM/RDFArchitect/pull/208))
- RDFA-682: Show inherited properties in merged view ([3f26847d](https://github.com/SOPTIM/RDFArchitect/commit/3f26847d), [#207](https://github.com/SOPTIM/RDFArchitect/pull/207))
- RDFA-650: Show inherited properties in package diagram ([26fe39b3](https://github.com/SOPTIM/RDFArchitect/commit/26fe39b3), [#204](https://github.com/SOPTIM/RDFArchitect/pull/204))
- RDFA-625: Added RDFS Validation ([abfbd806](https://github.com/SOPTIM/RDFArchitect/commit/abfbd806), [#194](https://github.com/SOPTIM/RDFArchitect/pull/194))

### Fixed

- Push third-party license updates to the Renovate PR branch ([3d368023](https://github.com/SOPTIM/RDFArchitect/commit/3d368023), [#216](https://github.com/SOPTIM/RDFArchitect/pull/216))
- RDFA-675: Unify wording for ui actions ([ea9fdd6b](https://github.com/SOPTIM/RDFArchitect/commit/ea9fdd6b), [#213](https://github.com/SOPTIM/RDFArchitect/pull/213))
- RDFA-540: Missing class editor skeleton loading animation ([de2d13a4](https://github.com/SOPTIM/RDFArchitect/commit/de2d13a4), [#201](https://github.com/SOPTIM/RDFArchitect/pull/201))
- RDFA-558: Create class bugs ([82d07f00](https://github.com/SOPTIM/RDFArchitect/commit/82d07f00), [#198](https://github.com/SOPTIM/RDFArchitect/pull/198))
- RDFA-589: Added validation checks for no spaces in IRIs ([ff3e4f59](https://github.com/SOPTIM/RDFArchitect/commit/ff3e4f59), [#199](https://github.com/SOPTIM/RDFArchitect/pull/199))

## [1.2.0] - 2026-07-07

### Added

- RDFA-546: Class multi select ([73357954](https://github.com/SOPTIM/RDFArchitect/commit/73357954), [#189](https://github.com/SOPTIM/RDFArchitect/pull/189))
- RDFA-344: Added Merge View ([324795ae](https://github.com/SOPTIM/RDFArchitect/commit/324795ae), [#176](https://github.com/SOPTIM/RDFArchitect/pull/176))
- RDFA-365: Added Keyboard Shortcuts ([087998a9](https://github.com/SOPTIM/RDFArchitect/commit/087998a9), [#181](https://github.com/SOPTIM/RDFArchitect/pull/181))
- GH-152: Add Before/After labels and swap button to compare dialog ([174914f0](https://github.com/SOPTIM/RDFArchitect/commit/174914f0), [#161](https://github.com/SOPTIM/RDFArchitect/pull/161))
- RDFA-355: Single transaction for each backend operation ([6c122fd3](https://github.com/SOPTIM/RDFArchitect/commit/6c122fd3), [#119](https://github.com/SOPTIM/RDFArchitect/pull/119))

### Changed

- RDFA-520: Updated pull request template and feature list ([7c39cbc5](https://github.com/SOPTIM/RDFArchitect/commit/7c39cbc5), [#123](https://github.com/SOPTIM/RDFArchitect/pull/123))

### Fixed

- RDFA-637: Fixed association not displayed correctly in merged view ([ad43bd1a](https://github.com/SOPTIM/RDFArchitect/commit/ad43bd1a), [#195](https://github.com/SOPTIM/RDFArchitect/pull/195))
- Fixed opening a dialog via shortcut while having a dialog open ([0c91f224](https://github.com/SOPTIM/RDFArchitect/commit/0c91f224), [#184](https://github.com/SOPTIM/RDFArchitect/pull/184))
- GH-146: Reject creating an attribute whose IRI already exists ([8d303108](https://github.com/SOPTIM/RDFArchitect/commit/8d303108), [#193](https://github.com/SOPTIM/RDFArchitect/pull/193))
- GH-157: Migration scripts now respect inheritance hierarchy ([dbc5154f](https://github.com/SOPTIM/RDFArchitect/commit/dbc5154f), [#191](https://github.com/SOPTIM/RDFArchitect/pull/191))
- RDFA-557: Custom diagrams in single transaction ([ace4cf19](https://github.com/SOPTIM/RDFArchitect/commit/ace4cf19), [#186](https://github.com/SOPTIM/RDFArchitect/pull/186))
- RDFA-514: Prefixes are not stored for custom shacl ([6c2126cc](https://github.com/SOPTIM/RDFArchitect/commit/6c2126cc), [#179](https://github.com/SOPTIM/RDFArchitect/pull/179))
- Stop rewriting all primitive attribute datatypes to xsd ([6a9714a2](https://github.com/SOPTIM/RDFArchitect/commit/6a9714a2), [#183](https://github.com/SOPTIM/RDFArchitect/pull/183))
- Fixed a bug when selecting a target for an association ([9aa40aea](https://github.com/SOPTIM/RDFArchitect/commit/9aa40aea), [#182](https://github.com/SOPTIM/RDFArchitect/pull/182))
- GH-138: Collapse button labels to icons on narrow panel ([aca99ccc](https://github.com/SOPTIM/RDFArchitect/commit/aca99ccc), [#166](https://github.com/SOPTIM/RDFArchitect/pull/166))
- RDFA-508: Naming a class rdfs:Class caused unexpected behaviour ([ecad8136](https://github.com/SOPTIM/RDFArchitect/commit/ecad8136), [#148](https://github.com/SOPTIM/RDFArchitect/pull/148))
- RDFA-510: Namespace ending in slash ([c12d2dca](https://github.com/SOPTIM/RDFArchitect/commit/c12d2dca), [#147](https://github.com/SOPTIM/RDFArchitect/pull/147))
- RDFA-499: Undo redo opens invalid class editor ([62853059](https://github.com/SOPTIM/RDFArchitect/commit/62853059), [#133](https://github.com/SOPTIM/RDFArchitect/pull/133))
- GH-144: Use consistent title case for menu labels and dialog titles ([eb4ce716](https://github.com/SOPTIM/RDFArchitect/commit/eb4ce716), [#175](https://github.com/SOPTIM/RDFArchitect/pull/175))
- GH-171: Restore comment Edit/Preview toggle button and fix asciidoc renderer ([71c794f4](https://github.com/SOPTIM/RDFArchitect/commit/71c794f4), [#178](https://github.com/SOPTIM/RDFArchitect/pull/178))
- GH-142: Show parent diagram when selecting a class with none open ([2d67ab70](https://github.com/SOPTIM/RDFArchitect/commit/2d67ab70), [#172](https://github.com/SOPTIM/RDFArchitect/pull/172))
- GH-140: Use blue focus border on inputs instead of orange ([44c39792](https://github.com/SOPTIM/RDFArchitect/commit/44c39792), [#170](https://github.com/SOPTIM/RDFArchitect/pull/170))
- GH-141: Notify when imported properties cannot be displayed ([e8ea78b6](https://github.com/SOPTIM/RDFArchitect/commit/e8ea78b6), [#169](https://github.com/SOPTIM/RDFArchitect/pull/169))
- GH-167: Make read-only toggle in Edit menu work ([4368dfb7](https://github.com/SOPTIM/RDFArchitect/commit/4368dfb7), [#168](https://github.com/SOPTIM/RDFArchitect/pull/168))
- GH-136: Give feedback when entering the concrete stereotype ([04104293](https://github.com/SOPTIM/RDFArchitect/commit/04104293), [#164](https://github.com/SOPTIM/RDFArchitect/pull/164))
- GH-162: Use lowercase xsd:string datatype for comment literals ([2537399b](https://github.com/SOPTIM/RDFArchitect/commit/2537399b), [#163](https://github.com/SOPTIM/RDFArchitect/pull/163))
- GH-137: Use neutral color for dialog close buttons ([3fb9ef89](https://github.com/SOPTIM/RDFArchitect/commit/3fb9ef89), [#165](https://github.com/SOPTIM/RDFArchitect/pull/165))
- GH-151: Support dataset names with spaces and special characters ([04392f43](https://github.com/SOPTIM/RDFArchitect/commit/04392f43), [#158](https://github.com/SOPTIM/RDFArchitect/pull/158))
- GH-159: Point Help menu and README badge to rdfarchitect.soptim.de ([26ff7932](https://github.com/SOPTIM/RDFArchitect/commit/26ff7932), [#160](https://github.com/SOPTIM/RDFArchitect/pull/160))
- GH-155: Dispatch keyboard shortcuts on event.key instead of event.code ([0ff0b22b](https://github.com/SOPTIM/RDFArchitect/commit/0ff0b22b), [#156](https://github.com/SOPTIM/RDFArchitect/pull/156))
- Don't flag user settings as unsaved after toggling a checkbox twice ([b6c2400c](https://github.com/SOPTIM/RDFArchitect/commit/b6c2400c), [#149](https://github.com/SOPTIM/RDFArchitect/pull/149))
- RDFA-543: J.*-namespace, when exporting with undefined namespace and creating class with max z index ([32d6ce9c](https://github.com/SOPTIM/RDFArchitect/commit/32d6ce9c), [#130](https://github.com/SOPTIM/RDFArchitect/pull/130))

## [1.1.0] - 2026-06-02

### Added

- RDFA-513: Added User Settings Dialog and Settings ([7a914713](https://github.com/SOPTIM/RDFArchitect/commit/7a914713), [#118](https://github.com/SOPTIM/RDFArchitect/pull/118))
- RDFA-381: Copy paste of classes ([c00558c9](https://github.com/SOPTIM/RDFArchitect/commit/c00558c9), [#93](https://github.com/SOPTIM/RDFArchitect/pull/93))
- Fixes for run with docker compose ([dcf0bc47](https://github.com/SOPTIM/RDFArchitect/commit/dcf0bc47), [#116](https://github.com/SOPTIM/RDFArchitect/pull/116))
- RDFA-243: Add toast notifications for user feedback across app ([0c3fb043](https://github.com/SOPTIM/RDFArchitect/commit/0c3fb043), [#124](https://github.com/SOPTIM/RDFArchitect/pull/124))
- RDFA-113: Automatic extension of classes ([4a2676fb](https://github.com/SOPTIM/RDFArchitect/commit/4a2676fb), [#122](https://github.com/SOPTIM/RDFArchitect/pull/122))
- RDFA-364: Add custom diagrams ([70641ec3](https://github.com/SOPTIM/RDFArchitect/commit/70641ec3), [#71](https://github.com/SOPTIM/RDFArchitect/pull/71))
- Make Enter key reliably trigger primary action in all dialogs ([ef3a9e83](https://github.com/SOPTIM/RDFArchitect/commit/ef3a9e83), [#121](https://github.com/SOPTIM/RDFArchitect/pull/121))
- RDFA-437: Use ENTSO-E application-profiles-library as submodule ([9f1eb336](https://github.com/SOPTIM/RDFArchitect/commit/9f1eb336), [#109](https://github.com/SOPTIM/RDFArchitect/pull/109))
- RDFA-419: Add workflow to automate changelog updates ([5bfdb56b](https://github.com/SOPTIM/RDFArchitect/commit/5bfdb56b), [#112](https://github.com/SOPTIM/RDFArchitect/pull/112))
- RDFA-504: Added config to set default stereotypes and namspaces ([78305671](https://github.com/SOPTIM/RDFArchitect/commit/78305671), [#106](https://github.com/SOPTIM/RDFArchitect/pull/106))
- RDFA-321: Support RDF blank nodes in attribute editor for fixed and default values ([839bd5e1](https://github.com/SOPTIM/RDFArchitect/commit/839bd5e1), [#22](https://github.com/SOPTIM/RDFArchitect/pull/22))
- RDFA-136: Show references on delete and allow selective deleting ([ef1d6ada](https://github.com/SOPTIM/RDFArchitect/commit/ef1d6ada), [#82](https://github.com/SOPTIM/RDFArchitect/pull/82))
- RDFA-434: Z-index for svelteflow Diagram ([b4bf26d4](https://github.com/SOPTIM/RDFArchitect/commit/b4bf26d4), [#83](https://github.com/SOPTIM/RDFArchitect/pull/83))

### Changed

- RDFA-410: Add Developer Certificate of Origin ([8ddfd6f2](https://github.com/SOPTIM/RDFArchitect/commit/8ddfd6f2), [#108](https://github.com/SOPTIM/RDFArchitect/pull/108))
- RDFA-501: Enhance documentation ([ef7203ff](https://github.com/SOPTIM/RDFArchitect/commit/ef7203ff), [#101](https://github.com/SOPTIM/RDFArchitect/pull/101))
- RDFA-439: Remove uuids from frontend ([770d11a6](https://github.com/SOPTIM/RDFArchitect/commit/770d11a6), [#84](https://github.com/SOPTIM/RDFArchitect/pull/84))
- Add bachelors thesis to repo ([6dd16b23](https://github.com/SOPTIM/RDFArchitect/commit/6dd16b23), [#94](https://github.com/SOPTIM/RDFArchitect/pull/94))
- Fix deploy workflow ([e15569aa](https://github.com/SOPTIM/RDFArchitect/commit/e15569aa), [#96](https://github.com/SOPTIM/RDFArchitect/pull/96))
- RDFA-497: Add documentation website ([c23ee085](https://github.com/SOPTIM/RDFArchitect/commit/c23ee085), [#95](https://github.com/SOPTIM/RDFArchitect/pull/95))
- Add GitHub PR validation workflows ([0d900d61](https://github.com/SOPTIM/RDFArchitect/commit/0d900d61), [#86](https://github.com/SOPTIM/RDFArchitect/pull/86))

### Fixed

- RDFA-576: Corrected the multiplicity rendering order ([218dea2c](https://github.com/SOPTIM/RDFArchitect/commit/218dea2c), [#131](https://github.com/SOPTIM/RDFArchitect/pull/131))
- RDFA-496: Fixed SearchableSelect valid input behaviour and state handling ([64d0ea94](https://github.com/SOPTIM/RDFArchitect/commit/64d0ea94), [#117](https://github.com/SOPTIM/RDFArchitect/pull/117))
- Remove ref specification in checkout step ([b729f06b](https://github.com/SOPTIM/RDFArchitect/commit/b729f06b), [#127](https://github.com/SOPTIM/RDFArchitect/pull/127))
- RDFA-529: Class context menu actions ([6cbdd1ef](https://github.com/SOPTIM/RDFArchitect/commit/6cbdd1ef), [#114](https://github.com/SOPTIM/RDFArchitect/pull/114))
- RDFA-507: Fixed that self associations double on class change save ([d6d1c07d](https://github.com/SOPTIM/RDFArchitect/commit/d6d1c07d), [#115](https://github.com/SOPTIM/RDFArchitect/pull/115))
- Update empty state text for schema import prompt ([873bda7e](https://github.com/SOPTIM/RDFArchitect/commit/873bda7e), [#110](https://github.com/SOPTIM/RDFArchitect/pull/110))
- RDFA-450: Render associations on the same class ([2e5b1719](https://github.com/SOPTIM/RDFArchitect/commit/2e5b1719), [#104](https://github.com/SOPTIM/RDFArchitect/pull/104))
- RDFA-502: Add custom shacl to graph context ([54c29adb](https://github.com/SOPTIM/RDFArchitect/commit/54c29adb), [#105](https://github.com/SOPTIM/RDFArchitect/pull/105))
- RDFA-481: Support packages without Package_ prefix ([e3740973](https://github.com/SOPTIM/RDFArchitect/commit/e3740973), [#78](https://github.com/SOPTIM/RDFArchitect/pull/78))
- RDFA-449: Association IRI violation checks ([353d8e42](https://github.com/SOPTIM/RDFArchitect/commit/353d8e42), [#75](https://github.com/SOPTIM/RDFArchitect/pull/75))
- Diagram reload UX and removed deprecated file database backend ([87852733](https://github.com/SOPTIM/RDFArchitect/commit/87852733), [#102](https://github.com/SOPTIM/RDFArchitect/pull/102))
- RDFA-96: Classes are now opened in the class editor on creation ([ad5e4450](https://github.com/SOPTIM/RDFArchitect/commit/ad5e4450), [#92](https://github.com/SOPTIM/RDFArchitect/pull/92))

## [1.0.0] - 2026-04-24

### Added

- RDFA-459: Added Maven-based backend linting ([10107dc2](https://github.com/SOPTIM/RDFArchitect/commit/10107dc2), [#67](https://github.com/SOPTIM/RDFArchitect/pull/67))

### Fixed

- Handle whitespace normalization for RDF comments in compare ([d4c5192e](https://github.com/SOPTIM/RDFArchitect/commit/d4c5192e), [#40](https://github.com/SOPTIM/RDFArchitect/pull/40))

## [0.16.0] - 2026-04-16

### Added

- RDFA-424: Multiple improvements to class editor: added close button, fixed file upload handling, improved import error visibility ([5e19b215](https://github.com/SOPTIM/RDFArchitect/commit/5e19b215), [#48](https://github.com/SOPTIM/RDFArchitect/pull/48))
- RDFA-408: Schema Migration ([f7d3edcf](https://github.com/SOPTIM/RDFArchitect/commit/f7d3edcf), [#57](https://github.com/SOPTIM/RDFArchitect/pull/57))
- RDFA-403: New closing buttons for dialogs ([b6009866](https://github.com/SOPTIM/RDFArchitect/commit/b6009866), [#55](https://github.com/SOPTIM/RDFArchitect/pull/55))
- RDFA-447: Enhanced Class Editor loading animation ([79436945](https://github.com/SOPTIM/RDFArchitect/commit/79436945), [#60](https://github.com/SOPTIM/RDFArchitect/pull/60))
- RDFA-343: Implement inline diff functionality for change comparison ([5c17f24e](https://github.com/SOPTIM/RDFArchitect/commit/5c17f24e), [#34](https://github.com/SOPTIM/RDFArchitect/pull/34))
- RDFA-305: Add class focus and diagram context menus ([af150a5a](https://github.com/SOPTIM/RDFArchitect/commit/af150a5a), [#36](https://github.com/SOPTIM/RDFArchitect/pull/36))

### Fixed

- RDFA-366: Refactor shared dialogs to bits-ui modal primitives ([00463562](https://github.com/SOPTIM/RDFArchitect/commit/00463562), [#56](https://github.com/SOPTIM/RDFArchitect/pull/56))
- RDFA-473: Fixed a number of issues ([805d29d3](https://github.com/SOPTIM/RDFArchitect/commit/805d29d3), [#77](https://github.com/SOPTIM/RDFArchitect/pull/77))
- RDFA-445: Added violation checks to ontology dialog ([93c59b21](https://github.com/SOPTIM/RDFArchitect/commit/93c59b21), [#68](https://github.com/SOPTIM/RDFArchitect/pull/68))
- RDFA-370: Added checks for class and attribute labels to have a unique IRI ([489a53b6](https://github.com/SOPTIM/RDFArchitect/commit/489a53b6), [#66](https://github.com/SOPTIM/RDFArchitect/pull/66))
- RDFA-433: Fixed faulty navigation API calls ([04858dd6](https://github.com/SOPTIM/RDFArchitect/commit/04858dd6), [#64](https://github.com/SOPTIM/RDFArchitect/pull/64))
- RDFA-371: Added unsaved changes adoption when saving a class property ([b1efffe2](https://github.com/SOPTIM/RDFArchitect/commit/b1efffe2), [#65](https://github.com/SOPTIM/RDFArchitect/pull/65))
- Fixed loading SPARQL templates from classpath in packaged backend ([9f6938d2](https://github.com/SOPTIM/RDFArchitect/commit/9f6938d2), [#73](https://github.com/SOPTIM/RDFArchitect/pull/73))
- Reset new item save state in class editor dialogs ([cbc2c912](https://github.com/SOPTIM/RDFArchitect/commit/cbc2c912), [#69](https://github.com/SOPTIM/RDFArchitect/pull/69))

## [0.15.1] - 2026-03-25

### Fixed

- RDFA-438: Use UUIDs for every resource ([#50](https://github.com/SOPTIM/RDFArchitect/pull/50))

## [0.15.0] - 2026-03-17

### Breaking Changes
- RDFA-318: Added SvelteFlow Rendering and Layouting ([20361482](https://github.com/SOPTIM/RDFArchitect/commit/20361482), [#27](https://github.com/SOPTIM/RDFArchitect/pull/27))

### Added

- RDFA-350: Export puts Ontology as the first resource ([830b5da7](https://github.com/SOPTIM/RDFArchitect/commit/830b5da7), [#42](https://github.com/SOPTIM/RDFArchitect/pull/42))
- RDFA-337: Clear reset for package editor ([d0cf78bd](https://github.com/SOPTIM/RDFArchitect/commit/d0cf78bd), [#11](https://github.com/SOPTIM/RDFArchitect/pull/11))
- RDFA-261: Manage Property prefixes ([2611293](https://github.com/SOPTIM/RDFArchitect/commit/2611293), [#8](https://github.com/SOPTIM/RDFArchitect/pull/8))
- RDFA-404: Added documentation and git tag based versioning ([19cd133](https://github.com/SOPTIM/RDFArchitect/commit/19cd133), [#32](https://github.com/SOPTIM/RDFArchitect/pull/32))

### Changed

- Pin GitHub Action versions to full-length commit SHAs for better replicability and security ([#28](https://github.com/SOPTIM/RDFArchitect/pull/28), [#31](https://github.com/SOPTIM/RDFArchitect/pull/31))

### Fixed

- Ignore GitHub Actions bot in Renovate pull requests ([3d958240](https://github.com/SOPTIM/RDFArchitect/commit/3d958240))
- RDFA-333: Added exception handling for failed property shape generation ([94082045](https://github.com/SOPTIM/RDFArchitect/commit/94082045), [#6](https://github.com/SOPTIM/RDFArchitect/pull/6))
- RDFA-281: Fixed SonarQube Code Quality issues ([298723a](https://github.com/SOPTIM/RDFArchitect/commit/298723a), [#35](https://github.com/SOPTIM/RDFArchitect/pull/35))

## [0.14.0] - 2026-02-24

### Added

- Initial commit - Transferred repo to GitHub ([690cba17](https://github.com/SOPTIM/RDFArchitect/commit/690cba17))
- Add `.git-blame-ignore-revs` for cleaner blame history ([97b1a280](https://github.com/SOPTIM/RDFArchitect/commit/97b1a280))
- RDFA-340: Added support for adding empty graphs ([ffb900d6](https://github.com/SOPTIM/RDFArchitect/commit/ffb900d6), [#5](https://github.com/SOPTIM/RDFArchitect/pull/5))

### Changed

- RDFA-332: Set TTL as default format for SHACL export ([e72119b4](https://github.com/SOPTIM/RDFArchitect/commit/e72119b4), [#9](https://github.com/SOPTIM/RDFArchitect/pull/9))
- RDFA-192: Navigation entries are now sorted alphabetically ([1f90af0f](https://github.com/SOPTIM/RDFArchitect/commit/1f90af0f), [#12](https://github.com/SOPTIM/RDFArchitect/pull/12))
- RDFA-267: Updated GitHub Links in Help menu bar ([e301d52f](https://github.com/SOPTIM/RDFArchitect/commit/e301d52f), [#25](https://github.com/SOPTIM/RDFArchitect/pull/25))

### Fixed

- RDFA-393: Enhance concurrency handling in `GraphRewindableTest` ([15172067](https://github.com/SOPTIM/RDFArchitect/commit/15172067), [#4](https://github.com/SOPTIM/RDFArchitect/pull/4))
- RDFA-362: Fix CIM datatypes being miscategorized ([e65602c5](https://github.com/SOPTIM/RDFArchitect/commit/e65602c5), [#10](https://github.com/SOPTIM/RDFArchitect/pull/10))
- RDFA-323: Fixed restore version in changelog ([7f5aa185](https://github.com/SOPTIM/RDFArchitect/commit/7f5aa185), [#7](https://github.com/SOPTIM/RDFArchitect/pull/7))
- RDFA-389: Fixed Mermaid deadlock ([5fe351b3](https://github.com/SOPTIM/RDFArchitect/commit/5fe351b3), [#21](https://github.com/SOPTIM/RDFArchitect/pull/21))
