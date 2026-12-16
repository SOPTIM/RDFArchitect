---
title: Diagram Layout
---

# Diagram Layout

How RDFArchitect stores the layout of its diagrams as RDF following the Diagram Layout profile, and the code that reads and writes it. What the layout is, in short: [Concepts](/concepts#diagram-layout).

## The profile {#the-profile}

The Diagram Layout profile (DL, IEC 61970-453) is the CGMES profile for exchanging diagrams. Every drawn object is a `DiagramObject` with one or more points. It references the object of the model it represents, its domain object: in RDFArchitect a class or an association end.

### Version {#version}

- RDFArchitect follows the Diagram Layout profile of CGMES 3.0.
- Namespace of its classes and properties: `http://iec.ch/TC57/CIM100#`.
- Vocabulary: `external/entsoe/CGMES-AP/CGMES/RDFS/61970-600-2_DiagramLayout-AP-Voc-RDFS2020.rdf`.

![The Diagram Layout profile of CGMES 3.0, drawn with RDFArchitect](/img/screenshots/diagram-layout-profile.png)

### The classes RDFArchitect uses {#the-classes-rdfarchitect-uses}

The profile defines every association in both directions but marks only one direction as used in an exchange. Only that direction is written as a triple and listed here. Multiplicities and datatypes are those of the profile.

**`Diagram`**: the diagram being exchanged, with a Cartesian coordinate system.

- `Diagram.orientation` (`OrientationKind`, 1..1): orientation of the coordinate system.

**`OrientationKind`**: enumeration with two values.

- `OrientationKind.positive`: x grows to the right, y upwards.
- `OrientationKind.negative`: x grows to the right, y downwards. RDFArchitect always writes this value.

**`DiagramObject`**: an object that defines one or more points. It can reference anything that specializes `IdentifiedObject`.

- `DiagramObject.Diagram` (`Diagram`, 1..1): the diagram it is part of.
- `DiagramObject.IdentifiedObject` (`IdentifiedObject`, 0..1): its domain object.
- `DiagramObject.DiagramObjectStyle` (`DiagramObjectStyle`, 0..1): the style it is drawn with in the originating system.

**`DiagramObjectPoint`**: a point with up to three coordinates, belonging to a diagram object. Coordinates may be negative; the origin does not have to be in a corner.

- `DiagramObjectPoint.DiagramObject` (`DiagramObject`, 1..1): the diagram object it belongs to.
- `DiagramObjectPoint.xPosition`, `yPosition` (`Float`, 1..1): x and y coordinate.
- `DiagramObjectPoint.zPosition` (`Float`, 0..1): z coordinate.
- `DiagramObjectPoint.sequenceNumber` (`Integer`, 0..1): position of the point in a polyline or polygon. The profile requires a positive value.
- `DiagramObjectPoint.DiagramObjectGluePoint` (`DiagramObjectGluePoint`, 0..1): the glue point it belongs to.

**`DiagramObjectGluePoint`**: groups points of different diagram objects that are glued together, even if their coordinates differ. It has no attributes; each grouped point references it.

**`DiagramObjectStyle`**: a reference to a style of the originating system (line thickness, shape, colours). Only the reference is exchanged.

**`IdentifiedObject`**: root class for identification and naming. `Diagram`, `DiagramObject` and `DiagramObjectStyle` specialize it.

- `IdentifiedObject.mRID` (`String`, 1..1): master resource identifier, see [Identifiers](#identifiers).
- `IdentifiedObject.name` (`String`, 1..1): free, human-readable name.

### What RDFArchitect does not use {#what-rdfarchitect-does-not-use}

Mostly because a class diagram has no need for them:

- `DiagramStyle`: the style of a whole diagram, such as schematic or geographic. All diagrams of RDFArchitect are class diagrams.
- `VisibilityLayer`: groups diagram objects to show or hide them, e.g. by zoom level. Not used.
- `TextDiagramObject`: free text or text derived from the domain object. Labels are plain `DiagramObject`s, their text comes from the schema.
- `Diagram.x1InitialView`, `x2InitialView`, `y1InitialView`, `y2InitialView`: the part shown first. The editor fits the view to the diagram instead.
- `DiagramObject.drawingOrder`: drawing order of overlapping elements. RDFArchitect uses the `zPosition` of the class point instead.
- `DiagramObject.isPolygon`: polygon or polyline. The style of a `DiagramObject` already says what it is.
- `DiagramObject.offsetX`, `offsetY`: offset of an icon from its point. Not written, see [The point of a class is its top left corner](#the-point-of-a-class-is-its-top-left-corner).
- `DiagramObject.rotation`: nothing in RDFArchitect is rotated.
- `IdentifiedObject.description`: not used.

## Namespaces

| Prefix | Namespace | Contains |
| --- | --- | --- |
| `cim` | `http://iec.ch/TC57/CIM100#` | the classes and properties of the profile, CGMES 3.0 version |
| `rdfa` | `https://rdf-architect.soptim.de#` | `rdfa:DiagramObject.otherClass`, the one property RDFArchitect adds (see [Deviations from the profile](#rdfadiagramobjectotherclass)) |
| `rdf` | `http://www.w3.org/1999/02/22-rdf-syntax-ns#` | `rdf:type` |

## Identifiers

Every resource of the layout is identified by its mRID, which RDFArchitect sets to a UUID, as the profile recommends. The IRI of the resource is that UUID with a leading underscore, e.g. `_0c5f2b8e-3c1d-4b8a-9f43-2d6e1a7b9c10`.

References from the layout to a schema take the same form. `DiagramObject.IdentifiedObject` points to `_<uuid>`, where `<uuid>` is the UUID RDFArchitect gives every resource of a schema (`http://example.org#uuid`), not the IRI of the class. A class therefore keeps its layout when its IRI changes, e.g. on a rename. Exception: workspace diagrams and the cross-profile diagram, see [Diagram types](#diagram-types).

:::note Abbreviations in the code
The code and the placeholders under [Triples per element](#triples-per-element) abbreviate the classes of the profile:

| Abbreviation | Class | Example in the code |
| --- | --- | --- |
| DO | `DiagramObject` | `edgeDO` |
| DOP | `DiagramObjectPoint` | `fetchDOPsForDO` |
| IO | `IdentifiedObject` | `ioMRID` |
:::

## Elements of a diagram

Classes, edges and the labels at the ends of an association can be placed by hand, so each gets a `DiagramObject` of its own. Attributes and enum entries are drawn inside their class box and have no layout. Texts, such as class names or multiplicities, are never stored in the layout; they come from the schema.

### Overview

The style of a `DiagramObject` tells whether it is a class, an edge or a label.

| Element in RDFArchitect | Layout resources | Style |
| --- | --- | --- |
| Diagram | `Diagram` | none |
| Class | `DiagramObject`, one `DiagramObjectPoint`, one `DiagramObjectGluePoint` | `class` |
| Inheritance edge | `DiagramObject`, its edge points | `inheritance` |
| Association edge | `DiagramObject`, its edge points | `association` |
| Association label | `DiagramObject`, one `DiagramObjectPoint` | `associationLabel` |
| Multiplicity label | `DiagramObject`, one `DiagramObjectPoint` | `multiplicity` |

### Diagram types

Every diagram has a `Diagram` of its own. A class shown in several diagrams has a `DiagramObject` in each, so its layout is kept per diagram.

- **Package diagrams** show the classes of one package. The mRID of the `Diagram` is the UUID of the package. Classes without a package are in the diagram of the default package, whose `Diagram` has a UUID of its own. Stored with the schema.
- **Schema diagrams** show classes of one schema that the user picked. The mRID of the `Diagram` is the UUID of the schema diagram. Stored with the schema.
- **Workspace diagrams** and the **cross-profile diagram** (the merged view in the editor) show classes of several schemas and are stored with the workspace. One class can be defined in several schemas, so these diagrams reference classes and association ends by a name-based UUID of their IRI, which is the same in every schema. The `Diagram` of the cross-profile diagram is named `CrossProfileDiagram`.
- **Imported diagrams** from Enterprise Architect are schema diagrams, or workspace diagrams when they show classes of several schemas. The `Diagram` is named after the Enterprise Architect diagram.

### Bend points and docking points

[Diagrams](/user-guide/diagrams) calls the points of an edge its **edge points**: **bend points** are the corners between the two ends, **docking points** pin an end to the border of its class. In the layout, every edge point is a `DiagramObjectPoint` of the edge's `DiagramObject`. A docking point references the glue point of its class; a bend point references no glue point.

## Triples per element

The templates below show the triples RDFArchitect writes for each element. Values in braces are placeholders: `{...MRID}` stands for the mRID of a resource of the layout, and `{...UUID}` for the UUID of a resource of the schema. Triples marked `# required` are always written, triples marked `# optional` only in some cases.

### Diagram

```turtle
<_{diagramMRID}>  rdf:type                   cim:Diagram ;                    # required
                  cim:IdentifiedObject.name  "{diagramName}" ;                # required
                  cim:Diagram.orientation    cim:OrientationKind.negative .   # required
```

- `{diagramMRID}` depends on the type of the diagram, see [Diagram types](#diagram-types).
- `{diagramName}` is the package label when the package layout is created as a whole, the Enterprise Architect diagram name for imported diagrams, `CrossProfileDiagram` for the cross-profile diagram, and empty otherwise.
- The orientation is always `negative`, so x grows to the right and y downwards, just like the coordinates of the editor.

### Diagram object styles

```turtle
<_{styleMRID}>  rdf:type                   cim:DiagramObjectStyle ;   # required
                cim:IdentifiedObject.name  "{styleName}" .            # required
```

- There are five styles: `class`, `inheritance`, `association`, `associationLabel` and `multiplicity`.
- The mRID of a style is derived from its name (a name-based UUID of the name), so it is the same in every layout. Each style is written once per layout and shared by all `DiagramObject`s of its kind.

### Class

```turtle
<_{classDOMRID}>     rdf:type                                      cim:DiagramObject ;            # required
                     cim:IdentifiedObject.name                     "{classLabel}" ;               # required
                     cim:DiagramObject.Diagram                     <_{diagramMRID}> ;             # required
                     cim:DiagramObject.IdentifiedObject            <_{classUUID}> ;               # required
                     cim:DiagramObject.DiagramObjectStyle          <_{classStyleMRID}> .          # required

<_{classDOPMRID}>    rdf:type                                      cim:DiagramObjectPoint ;       # required
                     cim:DiagramObjectPoint.DiagramObject          <_{classDOMRID}> ;             # required
                     cim:DiagramObjectPoint.xPosition              "{x}" ;                        # required
                     cim:DiagramObjectPoint.yPosition              "{y}" ;                        # required
                     cim:DiagramObjectPoint.zPosition              "{z}" ;                        # required
                     cim:DiagramObjectPoint.DiagramObjectGluePoint <_{gluePointMRID}> .           # required

<_{gluePointMRID}>   rdf:type                                      cim:DiagramObjectGluePoint .   # required
```

- A class has exactly one `DiagramObject` per diagram, and that `DiagramObject` has exactly one point, which marks the top left corner of the box of the class.
- A class that is added to a diagram without a position, for example to a custom diagram, gets its point at (0, 0) until the editor places it. A point at (0, 0) therefore means that the class is not laid out yet. A class that is placed exactly there, by the user or by a layout, is stored at (1, 0) (`UpdateClassLayoutService`). Rendering (`RenderCIMFacadeCollectionSvelteFlowService.needsLayout`) is the only place that reads it so; the rendering data carry the result as `needsLayout` in the data of each class node, and the editor only looks at that flag.
- `zPosition` is the layer of the class: a class with a higher value is drawn above a class with a lower one. A class that is added to a diagram gets the highest value of the diagram plus one, and a point without `zPosition` counts as 0.
- Every class has a glue point of its own, and the docking points of its edges reference the same glue point, see [Edge points](#edge-points).

### Inheritance edge

```turtle
<_{edgeDOMRID}>  rdf:type                              cim:DiagramObject ;                     # required
                 cim:IdentifiedObject.name             "{subClassLabel} {superClassLabel}" ;  # required
                 cim:DiagramObject.Diagram             <_{diagramMRID}> ;                      # required
                 cim:DiagramObject.IdentifiedObject    <_{subClassUUID}> ;                     # required
                 rdfa:DiagramObject.otherClass         <_{superClassUUID}> ;                   # required
                 cim:DiagramObject.DiagramObjectStyle  <_{inheritanceStyleMRID}> .             # required
```

- Every edge between two classes of a diagram has one `DiagramObject`, which exists as soon as both classes have layout data in the diagram.
- The identified object is the sub class, and `rdfa:DiagramObject.otherClass` is the super class. The cross-profile diagram can show a class with several super classes; such a class then has one edge per super class, and `otherClass` tells them apart (see [Deviations from the profile](#rdfadiagramobjectotherclass)).
- The name only makes the layout easier to read, since nothing looks an edge up by its name.

### Association edge

```turtle
<_{edgeDOMRID}>  rdf:type                              cim:DiagramObject ;                       # required
                 cim:IdentifiedObject.name             "{classLabel} {otherClassLabel}" ;       # required
                 cim:DiagramObject.Diagram             <_{diagramMRID}> ;                        # required
                 cim:DiagramObject.IdentifiedObject    <_{associationEndUUID}> ;                 # required
                 rdfa:DiagramObject.otherClass         <_{inverseAssociationEndUUID}> ;          # required
                 cim:DiagramObject.DiagramObjectStyle  <_{associationStyleMRID}> .               # required
```

- An association consists of two association ends, one `rdf:Property` for each direction. Both ends share one edge and therefore one `DiagramObject`.
- The identified object and `otherClass` are the two association ends, not the classes. Which of the two ends becomes the identified object is fixed: it is the end with the smaller UUID in the order of `java.util.UUID`. That way the edge is found from either end.
- The name holds the labels of the two classes the association connects. Their order is not defined: it depends on which of the two classes RDFArchitect happens to look at first, and says nothing about the identified end or the direction of the `sequenceNumber`.

### Edge points

```turtle
<_{edgeDOPMRID}>  rdf:type                                      cim:DiagramObjectPoint ;   # required
                  cim:DiagramObjectPoint.DiagramObject          <_{edgeDOMRID}> ;          # required
                  cim:DiagramObjectPoint.xPosition              "{x}" ;                    # required
                  cim:DiagramObjectPoint.yPosition              "{y}" ;                    # required
                  cim:DiagramObjectPoint.sequenceNumber         "{n}" ;                    # required
                  cim:DiagramObjectPoint.DiagramObjectGluePoint <_{gluePointMRID}> .       # optional
```

- An edge without points is drawn as a straight line between its two classes.
- A new edge gets its `DiagramObject` without points. Until points are stored for it, the editor routes it when it opens the diagram, and the rendering data mark it with `needsLayout`. Which edges are new is kept in memory only (`EdgeLayoutSync`), not in the diagram layout, so an edge whose points were removed on purpose stays straight.
- A layout that comes in with an import, from an Enterprise Architect export or a workspace file, keeps its edges as they are: the edges it misses get their `DiagramObject` during the import, and none of its edges is marked with `needsLayout`.
- The `sequenceNumber` of a point is its position along the edge. The numbering starts at the end of the edge where the identified object of the `DiagramObject` is: for an inheritance edge that is the sub class, and for an association edge the class the identified association end belongs to. The values are sorted as numbers and not as text, so a point with `10` comes after a point with `2`.
- Only the first and the last point of an edge can be docking points. A docking point references the glue point of the class at its end, while a bend point has no glue point.
- The two docking points of a self-association reference the same glue point, because both ends of the edge belong to the same class.
- Edge points have no `zPosition`.

### Labels

```turtle
<_{labelDOMRID}>   rdf:type                              cim:DiagramObject ;          # required
                   cim:IdentifiedObject.name             "{styleName}" ;              # required
                   cim:DiagramObject.Diagram             <_{diagramMRID}> ;           # required
                   cim:DiagramObject.IdentifiedObject    <_{associationEndUUID}> ;    # required
                   cim:DiagramObject.DiagramObjectStyle  <_{labelStyleMRID}> .        # required

<_{labelDOPMRID}>  rdf:type                              cim:DiagramObjectPoint ;     # required
                   cim:DiagramObjectPoint.DiagramObject  <_{labelDOMRID}> ;           # required
                   cim:DiagramObjectPoint.xPosition      "{x}" ;                      # required
                   cim:DiagramObjectPoint.yPosition      "{y}" ;                      # required
                   cim:DiagramObjectPoint.zPosition      "{z}" .                      # required
```

- Every association end has two labels: its name, with the style `associationLabel`, and its multiplicity, with the style `multiplicity`. Both labels are drawn at the class the association end points to.
- Within a diagram, a label is identified by its association end together with its style.
- A label only gets a `DiagramObject` once it has been moved by hand. Without one, the label is drawn at its default place, and resetting a label deletes its `DiagramObject` again.
- The name of the `DiagramObject` is the name of its style. The `zPosition` is written, but it is not used for labels.

## Deviations from the profile

This chapter lists every place where RDFArchitect deviates from the Diagram Layout profile. Whenever the way RDFArchitect uses the profile changes, this list has to be updated as well.

### `rdfa:DiagramObject.otherClass`

RDFArchitect adds a property of its own to `DiagramObject`, which references the second object an edge connects. The profile has no such property, because a `DiagramObject` can reference only one identified object.

An edge connects two objects, though, and one reference is not enough to identify it. With only the sub class, the edges of a class with several super classes could not be told apart, and with only one association end, an association edge could not be found from both of its ends. Since no construct of the profile can express a second reference, RDFArchitect added `rdfa:DiagramObject.otherClass`.

### `sequenceNumber` starts at 0

RDFArchitect numbers the edge points of an edge starting at 0. The profile, however, requires `sequenceNumber` to be a positive value, and the official SHACL constraints of the profile reject 0.

### Untyped literals

RDFArchitect writes `xPosition`, `yPosition`, `zPosition` and `sequenceNumber` as plain literals without a datatype. The profile types the coordinates as `Float` and `sequenceNumber` as `Integer`, and its SHACL constraints check for `xsd:float` and `xsd:integer`.

### No `IdentifiedObject.mRID` triple

RDFArchitect writes the mRID of a resource only as its IRI and writes no `cim:IdentifiedObject.mRID` triple. The profile requires exactly one `IdentifiedObject.mRID` for every `Diagram`, `DiagramObject` and `DiagramObjectStyle`, and its SHACL constraints check for this triple.

### Glue points with a single point

RDFArchitect gives every class a glue point, even when no docking point references it yet. In that case the glue point groups only the point of the class, whereas the profile expects a glue point to group two or more points.

### The point of a class is its top left corner

The point of a class marks the top left corner of its box, and RDFArchitect writes no `offsetX` or `offsetY`. The profile, however, takes a single point as the centre of the icon, unless `offsetX` and `offsetY` say otherwise.

## Implementation {#implementation}

Package paths are relative to `backend/src/main/java/org/rdfarchitect/`. The frontend side: [Frontend](/developer-guide/architecture/frontend).

- **Code.** The vocabulary is in `dl/rdf/`, queries and updates in `dl/queries/`, the services in `services/dl/`. Renderers read DTOs from `api/dto/rendering/` (`svelteflow/`, `mermaid/`); saving uses the DTOs in `api/dto/dl/`. A change to the layout schema touches the `dl/` model and every reader and writer, and this page.
- **Edges.** The backend identifies an edge by its `dl.data.dto.relations.EdgeKey`: the style of its `DiagramObject`, the identified object and `rdfa:DiagramObject.otherClass`, with the two ends of an association always in the same order.
- **Moving classes.** `UpdateClassLayoutService.shiftGluedEdgePoints` moves the docking points glued to moved classes by the same distance, and the bend points of an edge whose two classes moved by the same distance. Edges hidden by a filter, which the frontend does not send, stay attached that way.
- **Lazy creation.** A class gets layout data when it is moved or laid out in a diagram for the first time. `EdgeLayoutSync` brings the edge diagram objects in line with the schema whenever classes get layout data. After a schema change, `SyncDiagramLayoutService` deletes the layout of classes a diagram no longer shows and syncs the edges. It runs inside the transaction of the change, so change and layout sync are one changelog entry and one undo step.
- **Saving.** The frontend saves the full, ordered edge points of one edge (`PUT .../layout/{diagramUUID}/edges`), or the classes, edges and labels changed by one action (`PUT .../layout/{diagramUUID}`). The prefix is `/api/workspaces/{workspaceName}/schemas/{schemaName}` for package and schema diagrams, and `/api/workspaces/{workspaceName}` for workspace diagrams and the cross-profile diagram. A new point is stored under the UUID the frontend created it with. Every save the user caused is one changelog entry and one undo step. The first layout of a diagram and layouts the editor sends on its own (`automatic`, e.g. the default loop of a new self-association) get no history step.
- **History names.** The changelog entry of a layout save is named after what was moved, e.g. `Moved classes in package "Core"`. A save the user started with a layout action carries `action` (`REROUTE_EDGE`, `REROUTE_ALL_EDGES`, `LAYOUT_CLASSES` or `RESET_LAYOUT`) and the classes it was started on (`actionClasses`); the entry is then named after the action, e.g. `Rerouted all edges of "Terminal" in package "Core"` or `Reset the layout of package "Core"`. An unknown `action` falls back to what was moved.
- **Performance.** Most `DLObjectFetcher` queries match IRIs with `FILTER(STR(?x) = "...")` and scan the whole layout model, which holds every diagram of the schema. A lookup that runs per edge or per class follows the model index instead (`listResourcesWithProperty`), like `fetchDOPsForDO`.

## Test data and constraints {#further-reading}

- `backend/src/test/java/org/rdfarchitect/dl/testdata/diagramLayout.ttl` is a complete layout used by the tests. Jena cannot read relative IRIs from Turtle, so its resources are written as `urn:mrid:<uuid>` and renamed on load.
- The official SHACL constraints of the profile are in `external/entsoe/CGMES-AP/CGMES/SHACL/`, in the files `*DiagramLayout-AP-Con-*`, mainly `61970-600-2_DiagramLayout-AP-Con-Simple-SHACL.ttl` and `61970-301_DiagramLayout-AP-Con-Complex-SHACL.ttl`.
