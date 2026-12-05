# Lamsa Security Architecture & Threat Model

> **Status:** Living specification initialized in Sprint 0. Each section is expanded and verified with automated tests as the corresponding Sprint ships.

## 1. Threat Model & Trust Boundaries
- **Untrusted Inputs:** Text and media extracted from device screens, notifications, web pages, PDFs, external repositories, and third-party MCP tool responses are strictly treated as **data**, never as privileged system instructions.
- **Asset Protection:** Protect user API keys, OAuth tokens, SSH keys, private files outside the bound workspace, financial/messaging actions, and OS-level Shizuku/Accessibility privileges.

## 2. Prompt Injection Defense
- Strict separation between `System Policy`, `User Intent`, and `Tool/Screen Observations`.
- High-risk state transitions triggered from untrusted web/screen content require explicit human confirmation regardless of `Flow` mode.
- External MCP servers are sandboxed by declared capability scopes and cannot invoke local Android device tools without user-approved routing.

## 3. Secrets Management
- All provider API keys, OAuth refresh tokens, and MCP credentials must be stored exclusively via **Android Keystore-backed encryption** (never plain `SharedPreferences`, logs, `LAMSA.md`, or Git commits).
- Workspace `.lamsaignore` and pre-commit guards block accidental staging of `.env`, `*.pem`, `*.key`, and `~/.ssh` paths.

## 4. Permission Boundaries & Autonomy Modes
- **`Ask` Mode:** Explicit confirmation required before any mutating filesystem, shell, MCP write, or device action.
- **`Flow` Mode (Default):** Auto-executes read, search, edit, build, and test loops inside the bound workspace with automatic **Git Shadow Checkpoints** before each turn. Pauses for mandatory confirmation on:
  1. Destructive deletion outside reversible Git history.
  2. Financial, payment, or purchase flows.
  3. Sending external messages, emails, or public posts.
  4. Privilege escalation or system-settings changes.
- **`Sandbox` Mode:** Autonomous execution strictly confined to an ephemeral Cloud Sandbox or isolated PRoot container.
