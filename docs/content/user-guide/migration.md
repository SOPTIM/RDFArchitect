---
title: Schema Migration
---

# Schema Migration

Generate a SPARQL script that migrates instance data from one schema version to the next, and a report that documents it.

The migration wizard compares a source ("before") and a target ("after") schema, lets you confirm renames and supply missing values, and produces:

- a **migration package**: a SPARQL UPDATE script that makes data of the source schema conform to the target schema, plus the generated SHACL of the target schema to check the result
- a **migration report**: a Markdown protocol of every change, your decisions and your comments

Open it from the **View** menu ([Keyboard Shortcuts](/user-guide/keyboard-shortcuts)) or with **Start Migration** after a [comparison](/user-guide/comparing-schemas). How changes are detected and turned into SPARQL: [Schema Comparison](/developer-guide/internals/schema-comparison), [Migration](/developer-guide/internals/migration).

## Run the wizard

The wizard has seven steps, described below. You can move back and forth between them.

- Leaving the wizard discards the migration. Finish it and download the artefacts in one sitting.
- Until a download has succeeded, the wizard asks before you leave.

## Step 1: Select Schemas

- Either side can be a schema in a workspace or an uploaded file.
- **CGMES Version** of each side (default 3.0) drives the validation in step 2 and in the report. It does not change the script.
- **Ignore prefixes:** tick it when the two schemas differ only in their namespace, for example a new release IRI. Prefix-only renames are then still migrated, but not shown in steps 3 and 4 and shown as *changed* instead of *renamed* in step 6 and the report.

## Step 2: Validate Schemas

Both schemas are [validated](/user-guide/validation) against the rules of their CGMES version.

- Informational only, it never blocks the migration.
- An inconsistent source schema usually leads to a migration that needs manual work.
- Both validation reports are included in the migration report.

## Step 3: Review Class Renames

The wizard pairs deleted classes with added ones it considers renames, with a confidence based on name and structure. Check every proposal: link the right added class or remove the link.

![Review class renames](/img/screenshots/migration-class-renames.png)

- Every confirmed rename changes the RDF type of all affected instances.
- A deleted class without a link stays deleted.
- A class maps to at most one added class. Splitting or merging classes is not supported.

## Step 4: Review Property Mappings

The same for attributes, associations and enum entries. Properties can also move to another class, be split into several, or be merged:

| Status | Meaning |
| --- | --- |
| **Renamed** | paired with a property on the same class |
| **Moved** | paired with a property on a different class |
| **Split** | linked to several added properties, e.g. pushed down from a superclass onto several subclasses |
| **Merged** | several deleted properties linked to the same added one, e.g. consolidated onto a common superclass |
| **Unmapped** | nothing linked, the property stays deleted |
| **Conflicting** | links more than one property on both sides, which cannot be represented |

The wizard proposes splits and merges for properties with the same name in one inheritance chain. You can also build them by hand.

Check:

- A split gives each instance the target that belongs to its class. If two targets apply to the same instance, only the first gets the value. The wizard warns when both targets are on one class, but not when one is on a class and the other on its subclass.
- A split is only proposed when a single property of that name is lost. If a superclass and a subclass each lose their own property of that name, the wizard proposes one rename per class.
- **Conflicting** rows are skipped with a warning. Their properties stay a plain deletion and a plain addition.
- A property can only be mapped to a class above or below its own in the hierarchy. A property that moved to an unrelated class cannot be mapped.
- Renames of associations that cannot be instantiated (`AssociationUsed = No`) are accepted without asking.

## Step 5: Review Default Values

Some changes need a value for existing instances: a new or newly required attribute, a changed datatype, a deleted enum entry, or a property moved or merged onto a class that already has instances.

**Attributes.** Every open attribute needs a default or **Don't Init**. A default is set on all existing instances of the class and its subclasses.

- **Equivalent** (datatype changed): old and new datatype are interchangeable. Values are kept and no conversion is generated.
- **Don't Init**: the attribute stays without a value.
- **Init Optional**: gives an optional attribute a default too, so that existing instances get a value.

**Associations.** The default is a SPARQL graph pattern that binds `?target`. It is inserted into the `WHERE` clause of the update, so the target can be derived from the data. Empty means no default.

**Enum Entries.** Every deleted enum entry needs a replacement from the remaining entries. All instances that use it get the replacement.

## Step 6: Review Changes

An overview of everything the migration does, per class.

- Every change has an optional **Comment**. Use it for why a change looks the way it does.
- Comments end up as `#` lines above the matching block in the script and as notes in the report.

## Step 7: Generate Artifacts

| Artefact | File | Content |
| --- | --- | --- |
| **Migration Script** | `migration-package.zip` | `migration.sparql` with all update blocks in execution order, `shacl.ttl` with the SHACL of the target schema |
| **Summary Report** | `migration_report.md` | only the classes that changed directly; affected subclasses are named |
| **Detailed Report** | `migration_report.md` | every affected concrete class, with the changes it inherits |

The script is plain SPARQL 1.1 Update and runs on any compliant endpoint, for example Apache Jena Fuseki. You can edit it before running it.

## Read the migration report {#the-migration-report}

The report reflects the wizard at the moment of the download. It contains:

1. the validation reports of both schemas
2. a summary table counting directly added, deleted and changed classes (renames count as changed)
3. one section per class, alphabetically, with your comment, the field changes as sentences, and its attributes, associations and enum entries

**Markers.** Class and property headings carry the kind of change. A property paired by a mapping (rename, move, merge, split) names both sides instead.

| Marker | Meaning |
| --- | --- |
| `[Added]` | new in the target schema |
| `[Deleted]` | gone in the target schema |
| `[Changed]` | still there, but something about it changed |
| `[Renamed]` | matched to a resource with a different IRI; both IRIs are listed |
| `[Moved]` | matched to a resource on another class |
| `[Merged]` | several deleted properties were mapped onto this one; all are listed |
| `[Split]` | this deleted property was mapped to more than one target; each gets its own entry |
| `[Removed via mapping]` | a mapping took this property to another class |
| `[Added via inheritance]` | the property arrived through a changed superclass |
| `[Deleted via inheritance]` | the property disappeared through a changed superclass |
| `Moved from ... to ...` | the property moved between classes; both classes show this heading |
| `[Inherits changes]` | the class itself is unchanged, but it inherits changes |
| `[Indirectly changed]` | nothing in the class changed, but a change elsewhere affects it |

**Summary or detailed.** Both describe the same migration:

- **Summary** lists only the classes that changed directly. Affected concrete subclasses are named at the end of a section under *Affected concrete classes*.
- **Detailed** lists every affected concrete class and repeats the inherited changes under each one.

Notes to look out for:

- *"Instances that are not also instances of a receiving class lose the property."* A move, merge or split took the property to another class. Moved up the hierarchy, all instances keep their values. Moved down or sideways, instances outside the receiving class's hierarchy lose them.
- *"The datatypes were marked equivalent, so existing values are kept."* An **Equivalent** tick in step 5: the datatype change is deliberately not migrated.
- *"Potentially invalid targets due to superclass changes"*: a class lost a superclass that an association points to. Instances of the listed classes may no longer be valid targets. Check this against your data.

## Apply the migration

1. Validate the source data against the SHACL of the source schema ([export it](/user-guide/exporting#shacl)), so that later failures are not caused by data that was already invalid.
2. Apply the script to a copy of the data first.
3. Validate the result with `shacl.ttl` from the package and fix what it reports by hand. RDFArchitect does not validate instance data; use a SHACL engine such as Apache Jena's `shacl` command or pySHACL.
4. Keep the report with the migrated data. It is the only record of the decisions behind the script.

## Limitations

- Multiplicity changes on associations, for example from `0..1` to `1..*`, are not migrated and need a follow-up script. The wizard says so before you download.
- Class splits and merges are not supported.
- A property that moved to a class outside its inheritance chain cannot be mapped and is migrated as a deletion and an addition.
