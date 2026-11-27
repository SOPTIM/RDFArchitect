<picture>
  <source media="(prefers-color-scheme: dark)" srcset="./docs/static/img/logo-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="./docs/static/img/logo.svg">
  <img alt="RDFArchitect logo" src="./docs/static/img/logo.svg" width="500">
</picture>

[![Backend CI](https://github.com/SOPTIM/RDFArchitect/actions/workflows/backend-ci.yml/badge.svg?branch=main)](https://github.com/SOPTIM/RDFArchitect/actions/workflows/backend-ci.yml)
[![Frontend CI](https://github.com/SOPTIM/RDFArchitect/actions/workflows/frontend-ci.yml/badge.svg?branch=main)](https://github.com/SOPTIM/RDFArchitect/actions/workflows/frontend-ci.yml)
[![Version](https://img.shields.io/github/v/tag/SOPTIM/RDFArchitect?sort=semver)](https://github.com/SOPTIM/RDFArchitect/releases)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![Documentation](https://img.shields.io/badge/docs-rdfarchitect.soptim.de-blue)](https://rdfarchitect.soptim.de)

RDFArchitect is a tool for visualizing, editing and sharing RDFS schemas with CIM extensions, as used in CGMES and the ENTSO-E Network Code Profiles, together with their SHACL constraints.

**Documentation: [rdfarchitect.soptim.de](https://rdfarchitect.soptim.de/)**

What it does: [Introduction](https://rdfarchitect.soptim.de/#what-you-can-do)

## Get Started

- **Desktop app:** download it for Windows, macOS or Linux from the [latest release](https://github.com/SOPTIM/RDFArchitect/releases/latest). It brings its own Java runtime and needs no server. See [Getting Started](https://rdfarchitect.soptim.de/getting-started).
- **Server:** run it with Docker Compose:

  ```bash
  cd docker
  docker compose up --build
  ```

  Without a Fuseki on port 3030, set `DATABASE_ENABLED: "false"` for the backend first. Then open `http://localhost:3000`. See [Installation](https://rdfarchitect.soptim.de/admin-guide/installation).
- **Development:** toolchain, running from source and the generated API client are described in [Setup](https://rdfarchitect.soptim.de/developer-guide/setup).

## External Data

This repository includes the [ENTSO-E application-profiles-library](https://github.com/entsoe/application-profiles-library) as a git submodule under `external/entsoe-application-profiles-library`. It provides the official RDFS / SHACL artifacts for CGMES and NC profiles, and is used by backend tests as realistic input data. The library is published by ENTSO-E under the Apache License 2.0 (see `external/entsoe-application-profiles-library/LICENSE.txt` and `NOTICE.txt`).

Clone with `git clone --recurse-submodules`, or run `git submodule update --init --recursive` in an existing clone.

## Contributing

Please see [CONTRIBUTING.md](.github/CONTRIBUTING.md) for the pull request process.

## Security

Please see [SECURITY.md](.github/SECURITY.md) for responsible vulnerability reporting.

## Support

Please see [SUPPORT.md](.github/SUPPORT.md) for usage help, issue routing, and support options.

## Changelog

See [CHANGELOG.md](CHANGELOG.md) for release history.

## License

This project is licensed under the Apache License 2.0. See [LICENSE](LICENSE).
