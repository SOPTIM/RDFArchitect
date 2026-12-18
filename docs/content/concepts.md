---
title: Concepts
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Concepts

Terms used throughout RDFArchitect and this documentation, and where your data is kept.

## What RDFArchitect edits {#what-rdfarchitect-edits}

RDFArchitect edits **schemas**: RDFS profiles with CIM extensions and the SHACL that belongs to them. It does not edit instance data.

- It does not create or edit CGMES/CIMXML instance files. For instance-level tooling see [SOPTIM/OpenCGMES](https://github.com/SOPTIM/OpenCGMES).
- It does not validate instance data: [Validating instance data](/user-guide/shacl#validating-instance-data).
- It is not a UML tool. It can [import an Enterprise Architect model](/user-guide/importing#xmi-import) (XMI), but works on the RDFS from then on and does not maintain a UML model.

## The data model {#data-model}

```mermaid
classDiagram
    direction LR
    Workspace "1" *-- "*" Schema
    Workspace "1" *-- "*" Namespace : shared by its schemas
    Workspace "1" *-- "*" WorkspaceDiagram : classes of several schemas
    Workspace "1" *-- "*" SchemaColor : one per schema
    Workspace "1" *-- "*" ConstraintsFile : SHACL as written
    Workspace : readOnly
    Schema "1" *-- "0..1" ProfileHeader
    Schema "1" *-- "*" Package
    Schema "1" *-- "*" SchemaDiagram
    Package "1" o-- "*" Class
    Class "1" *-- "*" Attribute
    Class "1" *-- "*" Association
    Class "1" *-- "*" EnumEntry : enumerations only
    Association --> Class : points to
    Package "1" -- "1" PackageDiagram
    PackageDiagram "1" *-- "0..1" Layout : DL
    SchemaDiagram "1" *-- "0..1" Layout : DL
    WorkspaceDiagram "1" *-- "0..1" Layout : DL
    note for Package "internal, external or default"
    note for ConstraintsFile "generated SHACL is not stored"
```

The navigation tree in the editor shows the same hierarchy.

### Workspace

- The outermost container, shown as a tab in the editor.
- Holds any number of schemas and the namespaces they share.
- Holds the constraints files: SHACL files such as the official ones of a release, kept as written ([SHACL](/user-guide/shacl)).
- Undo, redo and the changelog cover a whole workspace, across all of its schemas ([History](/user-guide/history)).
- Diagrams of your own can span all schemas of a workspace ([Diagrams](/user-guide/diagrams#custom-diagrams)).
- Can be read-only ([Read-only workspaces](/user-guide/structuring-schemas#read-only)).

### Schema

One profile, for example the Equipment profile (EQ) of CGMES. A schema has:

- a **profile header**, the ontology metadata such as title, version and keyword ([Profile Header](/user-guide/profile-header))
- **generated SHACL**, derived from the schema ([SHACL](/user-guide/shacl))

The navigation tree shows a schema under the title from its profile header, or its keyword if it has no title, otherwise under the schema name.

### Package

Groups the classes of a schema, like a UML package (for example `Core` or `Wires`). Each package has its own diagram.

- **Internal packages** are defined in the schema and can be edited.
- **External packages** are referenced by the schema but defined elsewhere. The navigation tree marks them **External**; they can be created in this schema from the package editor ([Packages](/user-guide/structuring-schemas#packages)).
- The **default** package holds the classes without a package. It cannot be renamed or deleted.

### Class, attribute, association, enum entry

- **Class:** an RDFS class.
- **Attribute:** a property of a class whose value is a literal (primitive, CIM datatype or XSD type) or an enum entry of an enumeration.
- **Association:** a property of a class that points to another class. Associations have two ends, each with a role name and a multiplicity.
- **Enum entry:** a value of a class with the stereotype `enumeration`.

Stereotypes (for example `enumeration`, `CIMDatatype`, `Primitive`) mark what kind of class a class is, as in the CIM UML. Attributes and enum entries can carry stereotypes too. Details: [Editing Classes](/user-guide/editing-classes).

### Diagram layout

Where the classes of a diagram sit, the course of the edges and the position of their labels are stored with the schema, or with the workspace for diagrams that span several schemas, as triples of the CGMES Diagram Layout profile (DL, IEC 61970-453).

- The profile stores positions only, not appearance.
- The drawn objects are the classes and association ends of a schema.

Details: [Diagram Layout](/developer-guide/mappings/diagram-layout).

## Where your data lives {#where-your-data-lives}

<Tabs groupId="platform" queryString>
<TabItem value="desktop" label="Desktop app" default>

- Workspaces are kept in memory while the app runs.
- To keep a workspace, save it as a workspace file (`.rdfa`). See [Saving Workspaces](/user-guide/saving-workspaces).
- Copies of unsaved workspaces are kept in the app's data directory, to restore after a crash.
- The app listens on `127.0.0.1` only; other computers cannot reach it.
- There are no snapshots. To share a workspace, send the workspace file.

</TabItem>
<TabItem value="server" label="Server">

- Workspaces are kept in the backend's memory, separately for each browser session. They are lost when the backend restarts or the session ends (other browser, cleared cookies).
- To keep a workspace, export it as a workspace file. See [Saving Workspaces](/user-guide/saving-workspaces).
- If the backend is connected to a triple store (`fuseki.enabled`), every new session starts with all workspaces stored there, read-only. See [Configuration](/admin-guide/configuration).
- A **snapshot** is a read-only copy of a workspace that others open by link. Snapshots are stored in Apache Jena Fuseki; without a reachable Fuseki they are kept in the backend's memory and are lost on restart. See [Sharing](/user-guide/sharing) and [Fuseki](/admin-guide/fuseki).

</TabItem>
</Tabs>

## CIM and CGMES {#cim-and-cgmes}

| RDFArchitect | CIM / CGMES |
| --- | --- |
| Workspace | A working context, often one CGMES release |
| Schema | One profile, for example `EquipmentProfile` or `TopologyProfile` |
| Package | A UML package of the profile, for example `Core`, `Wires` |
| Class | An RDFS class: an `IdentifiedObject` subtype, a `CIMDatatype`, `Compound`, `Primitive` or `enumeration` |
| Attribute | An `rdf:Property` with stereotype `attribute` and a datatype (`cims:dataType`), or an enumeration as `rdfs:range` |
| Association | An `rdf:Property` whose `rdfs:range` is a class, one per association end, linked by `cims:inverseRoleName` |
| Enum entry | A value of an `enumeration` class |
| Stereotype | A CIM UML stereotype of a class, attribute or enum entry, for example `enumeration`, `CIMDatatype`, `Primitive` |
| Profile header | The ontology resource at the top of a profile file: title, version, keyword, license, ... (CGMES 2.4.15 has none; its keyword and version sit on a class) |
| Namespace | A prefix and IRI, for example `cim:` for `http://iec.ch/TC57/CIM100#` |

### Typical setup {#typical-setup}

- **A CGMES release:** one workspace for the release, one schema per profile (EQ, TP, SSH, SV, ...). The official SHACL files of the release are imported as constraints files of the workspace.
- **A Network Code Profile:** the profile is an extension of a CGMES version. The CGMES packages it uses appear as external packages: their classes are visible and can be referenced, but not edited.
