---
title: Documentation Screenshots
---

# Documentation Screenshots

The screenshots of the documentation are created by Playwright scenes in `docs/screenshots/`. Each scene loads public CGMES profiles, opens one view of the editor and writes one image to `docs/static/img/screenshots/`.

## Run the scenes

Requirements: the toolchain and the `external/` submodule from [Setup](/developer-guide/setup).

```bash
cd docs/screenshots
npm ci
npm run install-browser   # once, downloads Chromium
npm run screenshots       # all scenes
npm run screenshots -- scenes/namespaces   # scenes whose file path matches
```

- The argument filters scene files by path. `scenes/<image name>` runs the scene of one image.
- On Linux without a desktop, Chromium also needs system libraries: `sudo npx playwright install-deps chromium`.
- Playwright starts the backend (`mvn spring-boot:run`, without Fuseki) and a production build of the frontend (`api:generate`, `build`, `preview` on port 1407), and stops them afterwards.
- The scenes need a production build on port 1407. If the frontend dev server (`npm run dev`) runs there, stop it: the dev server reloads the page while it prepares its dependencies.
- Servers that already run on ports 8080 and 1407 are reused. To iterate on a scene, keep them running:
  - `backend/`: `FUSEKI_ENABLED=false mvn spring-boot:run`. A reused backend must run without Fuseki.
  - `frontend/`: `npm run build && npm run preview -- --port 1407`.
  - A run then takes a few seconds per scene.
- A failed scene leaves its error and page state in `docs/screenshots/test-results/`.
- Check the changed images before committing them. Some change on every run, e.g. snapshot tokens and timestamps. The images also depend on the fonts installed on the machine, so on another machine every image changes. Commit only the images of the changed views and restore the others with `git checkout -- docs/static/img/screenshots/<name>.png`.

## When to update a screenshot

- A change to a view that a screenshot shows: run its scene and commit the new image with the change.
- A new screenshot: add a scene where possible. Take it by hand only if a scene cannot show the view well, and list it below.
- Images maintained by hand, without a scene: `diagram-layout-profile.png` (arranged by hand). Do not overwrite it with a scene.

## Add a scene

1. Add `scenes/<image name>.spec.js`. The image name is the file name under `docs/static/img/screenshots/`.
2. Load data with `importSchemas`. Use the profiles from `external/entsoe-application-profiles-library/`, registered in `support/profiles.js`. Add own sample data only if no profile shows the view.
3. Open the view with a deep link (`openPackage`, `openClass`) or a keyboard shortcut (`openDialogByShortcut`). The menus of the menu bar close right after opening in Playwright.
4. Make the view readable, e.g. with filters, layout, zoom, or by hiding parts in the browser only.
5. Write the image with a function from `support/screenshot.js`.
6. Show it on the docs page as `![<what it shows>](/img/screenshots/<name>.png)`.

- The scenes run one after another with one worker.
- Each scene has its own browser session, so data does not leak between scenes.
- Scenes run like a 2560 x 1440 screen at 120 % zoom (2133 x 1200 CSS pixels, pixel density 1.2), in the light theme and with the `en-US` locale. A scene sets its own window size only where the view stretches with the window.

## Helpers

| File | Purpose |
| --- | --- |
| `playwright.config.js` | Browser settings and the servers that Playwright starts |
| `support/servers.js` | Addresses of backend and frontend |
| `support/global-setup.js` | Check before the scenes run that port 1407 serves a build, not the dev server |
| `support/profiles.js` | Profile files that scenes can load |
| `support/backend.js` | Calls to the backend REST API |
| `support/editor.js` | Actions in the schema editor and its diagrams |
| `support/class-editor.js` | Actions in the class editor |
| `support/viewport.js` | Moving and zooming the diagram view |
| `support/search.js` | Actions in the search |
| `support/compare.js` | Actions in the schema comparison |
| `support/screenshot.js` | Writing images to `docs/static/img/screenshots/` |
