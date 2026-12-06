---
title: FAQ
---

# FAQ

General questions about RDFArchitect. Questions about a single function are answered on its page in the [User Guide](/user-guide/editor), problems with running a server in [Troubleshooting](/admin-guide/troubleshooting).

## How does it relate to CIMTool, Enterprise Architect or other UML tools?

Those tools maintain the CIM UML model and export profiles as RDFS. RDFArchitect works on the RDFS itself, the same artefacts those tools produce.

- **Keep the UML tool:** if your profiles are maintained in a UML tool and exported from there as RDFS, open the exported RDFS in RDFArchitect to browse and review it, generate SHACL, compare versions and plan migrations. This needs no licence for the UML tool. Changes are still made in the UML tool, because RDFArchitect does not write back to it.
- **Move to RDFArchitect:** [import the Enterprise Architect model from XMI](/user-guide/importing#xmi-import) once and maintain the profiles in RDFArchitect from then on. The UML tool is then no longer needed. What the import does not carry over: [Limitations](/user-guide/importing#limitations).
- **Start in RDFArchitect:** without a UML model, RDFArchitect can be the primary editor from the start. A profile created in it is plain RDFS that any RDFS-aware tool can read.

## Is it free to use?

Yes. RDFArchitect is released under the Apache License 2.0. Commercial support is available: [Support](/#support).

## Is there a public hosted version?

Not from the project. Use the [desktop app](/getting-started) or run your own [server](/admin-guide/installation).

## Where is my data stored?

On your own computer (desktop app) or on your own server. Details: [Where your data lives](/concepts#where-your-data-lives).

## Does RDFArchitect collect data?

No. RDFArchitect has no telemetry, no analytics and no tracking. It sends nothing to the project or to third parties.

## Can RDFArchitect validate instance data?

No. See [Validating instance data](/user-guide/shacl#validating-instance-data).

## Where do I get help?

See [Support](/#support).
