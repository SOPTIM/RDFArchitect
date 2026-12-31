---
slug: /
title: Introduction
---

# RDFArchitect

RDFArchitect is an open-source editor for RDFS schemas with CIM extensions, as used in CGMES and the ENTSO-E Network Code Profiles, together with their SHACL constraints.

![The RDFArchitect editor with the CGMES 3.0 Geographical Location profile: navigation tree, package diagram and the class editor showing PositionPoint](/img/screenshots/editor.png)

It runs in two ways:

- **Desktop app:** on your own computer, without a server. [Getting Started](/getting-started) has the download.
- **Server:** one installation that a team reaches in the browser. See [Installation](/admin-guide/installation).

The terms used throughout this documentation are explained in [Concepts](/concepts). To contribute or run from source: [Setup](/developer-guide/setup).

## What you can do {#what-you-can-do}

- [Import](/user-guide/importing) profiles from RDF/XML, Turtle or N-Triples, or a model from an Enterprise Architect XMI export.
- [Structure schemas](/user-guide/structuring-schemas) into packages and [edit classes](/user-guide/editing-classes), attributes, associations and enum entries.
- Maintain [namespaces](/user-guide/namespaces) and the [profile header](/user-guide/profile-header).
- Use classes from [several schemas](/user-guide/working-across-schemas) of a workspace together.
- Arrange [diagrams](/user-guide/diagrams) per package or in diagrams of your own. The layout is stored in the CGMES Diagram Layout profile.
- Generate [SHACL](/user-guide/shacl) from the schema and keep SHACL files, such as the official ones, in the workspace.
- [Validate](/user-guide/validation) whether the schemas of a workspace fit together.
- Undo, redo and restore earlier states from the [history](/user-guide/history).
- [Compare](/user-guide/comparing-schemas) two versions of a schema and generate a SPARQL [migration](/user-guide/migration) script with a migration report.
- [Export](/user-guide/exporting) schemas, SHACL and HTML or AsciiDoc documentation.
- [Share](/user-guide/sharing) a read-only snapshot of a workspace by link (server) or send the workspace file.

A server's backend offers a REST API, documented with Swagger UI: [REST API](/developer-guide/architecture/overview#rest-api).

## Support {#support}

- Bugs and feature requests: [GitHub Issues](https://github.com/SOPTIM/RDFArchitect/issues)
- Questions and discussion: [GitHub Discussions](https://github.com/SOPTIM/RDFArchitect/discussions)
- Security reports: [`SECURITY.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/SECURITY.md)
- Contributing: [`CONTRIBUTING.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/CONTRIBUTING.md)
- Commercial support (consulting, custom features, deployment, CIM/CGMES advice): [SOPTIM AG](https://www.soptim.de/), [opencgmes@soptim.de](mailto:opencgmes@soptim.de)

RDFArchitect is developed and maintained by SOPTIM AG. Release history: [Changelog](/reference/changelog).

## License

RDFArchitect is free to use under the [Apache License 2.0](https://github.com/SOPTIM/RDFArchitect/blob/main/LICENSE).
