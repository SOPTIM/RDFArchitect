---
title: Overview
---

# Administration

Run RDFArchitect as a server for a team, and configure the desktop app.

## Components

| Component | What it is | Port |
| --- | --- | --- |
| Frontend | Static user interface, served by nginx in the frontend image | 80 in the container |
| Backend | Spring Boot REST service; holds the workspaces of every session in memory | 8080 |
| Gateway | nginx in front of both: `/api` to the backend, everything else to the frontend | 3000 in the Docker Compose setup |
| Apache Jena Fuseki | Optional snapshot store | 3030 |

The desktop app is the backend with the user interface built in, running on the user's computer. It needs no gateway and no Fuseki ([Configuration](/admin-guide/configuration#desktop-app)).

## Where data lives

- A backend restart clears all workspaces.
- Only Fuseki holds data that must be backed up ([Fuseki](/admin-guide/fuseki#backups)).

Details: [Concepts](/concepts#where-your-data-lives).

## Before a team uses it

- RDFArchitect has no login. Read [Security](/admin-guide/security) before you make an instance available.
- Apply the [production notes](/admin-guide/installation#production-notes).
