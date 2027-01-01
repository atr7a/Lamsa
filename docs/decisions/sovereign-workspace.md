# Decision — Sovereign workspace events, subagents, and MCP

## Context

The current repository guidance predates the requested mobile workspace redesign. It describes a single primary agent and one unified inline execution card, while the owner explicitly requested bounded Plan/Build subagents and grouped timeline pills with a Bottom Sheet.

## Decision

- The owner’s explicit request for real subagents and the grouped Bottom Sheet timeline is the authorization for those two architecture changes. `SovereignLoop` children are bounded, inherit the parent Plan/Build mode, and cannot recursively delegate.
- Structured `RunEvent` values are the engine’s source of truth for tool, search, browse, file, command, memory, MCP, media, download, and task updates. Completed rows require real output.
- MCP uses the existing connector registry. Read-only LSP diagnostic, definition, reference, hover, and symbol tools may be exposed through MCP; no language-server runtime is downloaded or bundled.
- ACP/Zed integration is deferred because it is not appropriate for the phone-first architecture.
- Light and Dark color tokens remain unchanged. Layout, navigation, and presentation may change.

## Verification status

JVM unit tests cover event ordering, blank-output failure handling, bounded subagent mode inheritance, multi-file patch/rewind, official media boundaries, provider error probes, and interrupted-download resume. Device playback, physical WorkManager process-death behavior, signed APK installation, and GitHub Actions release execution remain device/CI checks.
