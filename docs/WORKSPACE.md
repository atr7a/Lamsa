# Lamsa Workspace & SAF ↔ POSIX Git Sync Policy

## 1. Core Architectural Rule
Native developer tools (`Rust Core`, `Tree-sitter`, `ripgrep`, `Git`, and `PRoot`) require real POSIX filesystem paths and cannot operate reliably on Android Storage Access Framework (`content://`) URIs.

Therefore, every coding chat binds to an **Internal POSIX Workspace** inside app-private storage:
`/data/user/0/com.lamsa/files/workspaces/<workspace-id>/`

## 2. SAF ↔ POSIX Synchronization Policy
When a user binds an external folder selected via Android SAF:

1. **If the SAF folder does NOT contain a `.git` directory:**
   - Lamsa initializes a managed internal `.git` repository in the POSIX working copy.
   - Syncing between SAF and POSIX treats the internal POSIX workspace as the active working tree and SAF as the external mirror, committing snapshots before sync to enable conflict detection and one-tap **Rewind**.
2. **If the SAF folder ALREADY contains a `.git` directory (existing PC/Git project):**
   - Lamsa treats the external SAF `.git` history as **read-only** to prevent corrupting the user's desktop Git index or creating conflicting histories.
   - Lamsa maintains a **parallel internal checkpoint Git repo** (`.lamsa-checkpoints`) for agent turns and Rewind, and exports only clean file diffs back to SAF upon explicit sync or merge.
3. **Conflict Handling:**
   - Before writing back to SAF, Lamsa compares file hashes against the last synced baseline. If an external app modified the file concurrently, Lamsa surfaces a diff/merge prompt rather than silently overwriting user work.

## 3. Binary & Noise Exclusions (`.lamsaignore`)
To keep indexing fast (< 30MB RAM) and prevent Git bloat, Lamsa automatically applies a default `.lamsaignore` excluding:
- Build & dependency caches: `node_modules/`, `build/`, `.gradle/`, `target/`, `dist/`, `.venv/`, `__pycache__/`.
- Large binary files: any file exceeding **25 MB** (videos, raw datasets, archives, APKs).

## 4. Non-Code Attachments (PDF, Images, Uncompressed Folders)
- Non-code attachments are ingested in **Read-Only Copy-In** mode into the chat's attachment cache, parsed into text/visual chunks on demand, and never polluted with Git metadata.
