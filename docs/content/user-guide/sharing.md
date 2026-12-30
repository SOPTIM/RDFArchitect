---
title: Sharing
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Sharing

Give others a workspace, or link straight to a class.

A workspace is shared by sending its [workspace file](/user-guide/saving-workspaces#workspace-files) (`.rdfa`). For a workspace imported from Git, the file contains the repository URL, which can reveal an internal host name. On a server, a snapshot link works too. Deep links open a specific diagram or class in the editor.

## Share a workspace {#share-a-workspace}

<Tabs groupId="platform" queryString>
<TabItem value="desktop" label="Desktop app" default>

Save the workspace and send the `.rdfa` file. The recipient opens it in the desktop app or imports it on a server ([Saving Workspaces](/user-guide/saving-workspaces#save-and-open)).

Snapshots are not available in the desktop app.

</TabItem>
<TabItem value="server" label="Server">

**Share Snapshot** is in the **File** menu and in the context menu of the workspace. It creates a read-only copy of the workspace and a link of the form `<address of RDFArchitect>/?snapshot=<token>`. If the entry is missing, snapshots are switched off on this server ([Configuration](/admin-guide/configuration#switching-off-share-snapshot)).

![Share Snapshot dialog with the selected workspace and the created snapshot link](/img/screenshots/share-snapshot.png)

- Anyone who opens the link gets the schemas, namespaces and constraints files as they were when the snapshot was taken, in their own session.
- The link is the only access control: anyone who has it can open the snapshot.
- The recipient needs network access to the same RDFArchitect instance. The snapshot is a link, not a file.
- The snapshot opens read-only. **Enable Editing** makes the opened copy editable; the stored snapshot does not change ([Read-only workspaces](/user-guide/structuring-schemas#read-only)).
- The link opens the snapshot, also when the session holds other workspaces.
- Opening the same link again in the same session overwrites edits to the snapshot's schemas, namespaces and constraints files in the opened copy.
- Snapshots are kept in the server's snapshot store. If it is not available, they are kept in memory and stop working when the server restarts ([Snapshot Store](/admin-guide/fuseki)).

A workspace file can also be exported and sent, as in the desktop app.

</TabItem>
</Tabs>

## Link to a class or diagram {#deep-links}

:::note Server only

Deep links are supported on a server, not in the desktop app.

:::

The editor accepts URL parameters that open a diagram or a class. External tools use them to link into RDFArchitect, for example the [CIMNotebook](https://opencgmes.soptim.de/cimnotebook/overview) IDE extensions.

```
https://<host>/mainpage?workspace=<name>&schema=<name>&package=<uuid|iri|default>&class=<iri|uuid>
```

- `workspace`, `schema`, `package`: open a package diagram. `package` is a package UUID, a package IRI, or `default` for the default package. **Copy Link to Package** in the package's context menu creates such a link.
- `class`: a full IRI or a class UUID. Opens the package diagram that contains the term. `workspace` and `schema` narrow the search; without them every schema in the session is searched.
- Encode IRIs in the URL (`#` as `%23`), otherwise everything after `#` is lost.

`class` accepts any term, not only classes:

- A class opens selected in its package diagram.
- An attribute, association or enum entry opens the class that declares it, with that row highlighted. `?class=http%3A%2F%2Fiec.ch%2FTC57%2FCIM100%23ACLineSegment.r` opens `ACLineSegment` and points at its attribute `r`. An inherited attribute opens the superclass that declares it.
- A CIM term is often declared in several schemas. Without `schema` the first match opens.
- A term that no schema in the session contains shows **Not found**.

Deep links work on the workspaces of your own browser session. Combined with a snapshot link, the snapshot is loaded first and then the term is opened in it: `/?snapshot=<token>&class=<iri>`.

## Limitations

- Snapshots cannot be deleted from the user interface. An administrator can delete them in the snapshot store ([Snapshot Store](/admin-guide/fuseki#delete-a-snapshot)).
- Snapshots cannot be updated. To share a newer state, create a new snapshot.
- A snapshot contains the schemas, the namespaces and the [constraints files](/user-guide/shacl). Custom diagrams and saved diagram layout are not included; send the workspace file when they matter.
