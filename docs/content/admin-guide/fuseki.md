---
title: Snapshot Store (Fuseki)
---

# Snapshot Store: Apache Jena Fuseki

Set up Apache Jena Fuseki as the snapshot store of a server.

## What RDFArchitect uses Fuseki for

- **Snapshots:** each snapshot is a Fuseki dataset named `SNAPSHOT_<workspace>_<token>`, where `<token>` is the value of `?snapshot=` in the link.
- **Workspaces at session start**, with `fuseki.enabled=true`: every dataset whose name does not start with `SNAPSHOT_` is loaded as a workspace into each new session ([Configuration](/admin-guide/configuration#backend-settings)).
- **Reserved graph:** the named graph `urn:rdfarchitect:shacl-files` of a snapshot or of a dataset loaded at session start becomes the workspace's constraints files, not a schema ([Constraints files in a dataset](/developer-guide/internals/snapshots#constraints-files)).

Fuseki is optional. Without it, set `FUSEKI_ENABLED=false`; snapshots are then kept in the backend's memory and lost on restart, or switched off ([Configuration](/admin-guide/configuration#switching-off-share-snapshot)).

What the backend calls:

| Endpoint | Used for |
| --- | --- |
| `/$/ping` | checking that Fuseki is reachable |
| `/$/datasets` (GET, POST) | listing datasets; creating a snapshot dataset (`dbType=tdb2`) |
| `/$/datasets/<name>` (DELETE) | removing a snapshot dataset whose upload failed |
| `/<dataset>` (SPARQL query, Graph Store Protocol) | reading datasets; writing snapshot data |
| `/<dataset>/prefixes` | reading the namespaces of a dataset when it is loaded |
| `/$/datasets` (POST), `/<dataset>` (Graph Store Protocol) | writing a schema with `POST /api/workspaces/<workspace>/schemas/<schema>/writeToDatabase` (API only, not in the user interface); creates the dataset `<workspace>` if missing |

## Recommended deployment

- Apache Jena Fuseki 5.1 or later, the full server (`fuseki-server`) with the admin API.
- TDB2 storage on a persistent volume, with room for the snapshots you expect.
- On a private network that only the backend can reach ([Security](/admin-guide/security)).

Quickstart for evaluation: [Installation](/admin-guide/installation#fuseki-quickstart).

## Prefixes service {#prefixes-service}

RDFArchitect reads the namespaces of every dataset it loads from `<dataset>/prefixes` ([Fuseki prefixes service](https://jena.apache.org/documentation/fuseki2/prefixes-service.html), Fuseki 5.1 or later): snapshots, and with `fuseki.enabled` all other datasets.

Add these endpoints to the service description of a dataset:

```turtle
fuseki:endpoint [ fuseki:operation fuseki:prefixes-r ;  fuseki:name "prefixes" ] ;
fuseki:endpoint [ fuseki:operation fuseki:prefixes-rw ; fuseki:name "prefixes-rw" ] ;
```

- **New snapshot datasets:** Fuseki builds them from the template `templates/config-tdb2` in its base directory (`run/` for the standalone server). The shipped template has no prefixes endpoint. Add the two lines to its `fuseki:Service` and restart Fuseki.
- **Existing datasets:** add the lines to their files in `configuration/` in the base directory and restart Fuseki.

The backend only reads prefixes; it does not call `prefixes-rw`.

## Admin endpoints {#admin-endpoints}

The backend creates, lists and deletes datasets through Fuseki's admin API under `/$/`. Fuseki's default `shiro.ini` allows `/$/ping`, `/$/status`, `/$/server` and `/$/metrics` for everyone, but the rest of `/$/**` only from localhost:

```ini
/$/** = localhostFilter
```

A backend on another host, or in a Docker container, gets `403 Forbidden`:

- Snapshots fall back to the backend's memory without telling the user, and are lost when the backend restarts ([Troubleshooting](/admin-guide/troubleshooting#server-problems)).
- With `fuseki.enabled`, listing the datasets for a new session fails.

To allow the backend, change that line in `shiro.ini` in Fuseki's base directory and restart Fuseki. For example, allow the admin API without login and rely on the network to keep everyone but the backend out:

```ini
/$/** = anon
```

RDFArchitect sends no credentials, so a rule that requires a login does not work for it.

## Read-only snapshots {#read-only-snapshots}

Snapshots and workspaces loaded from Fuseki open read-only. The backend enforces this, Fuseki does not: anyone with direct access to Fuseki can change or delete snapshot datasets.

## Delete a snapshot {#delete-a-snapshot}

Snapshots cannot be deleted from the user interface. Delete the dataset in Fuseki:

```bash
curl 'http://<fuseki-host>:3030/$/datasets'            # find SNAPSHOT_<workspace>_<token>
curl -X DELETE 'http://<fuseki-host>:3030/$/datasets/SNAPSHOT_<workspace>_<token>'
```

The link stops working at once.
