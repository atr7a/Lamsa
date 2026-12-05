# Third-Party Notices & License Attribution

Lamsa is licensed under the **MIT License** (see `LICENSE`).

## 1. Upstream Project Attribution
- **OpenPhoneUse** — MIT License (see `UPSTREAM.md` for full lineage and preserved notices).

## 2. Planned Separate Binary Dependencies (v1.0 Offline Runtime)
When Lamsa v1.0 introduces the optional, on-demand downloadable Alpine Linux offline runtime (`rootfs`), the following binaries are distributed as **separate, unmodified executables** (not linked into the MIT-licensed Android/Rust codebase):

- **PRoot** — Licensed under **GNU General Public License v2.0 (GPLv2)**.
- **Git** — Licensed under **GNU General Public License v2.0 (GPLv2)**.
- **Alpine Linux / Musl / Core packages** — MIT / BSD / respective open-source licenses.

In compliance with GPLv2, every `rootfs` release published via GitHub Releases / Cloudflare R2 will include:
1. Exact `SHA-256` verification checksums.
2. Complete corresponding source code links and build scripts for all GPLv2 binaries included in the archive.
