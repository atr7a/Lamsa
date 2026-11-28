# Lamsa Threat Model & OpenPhoneUse 0.0.8 Security Review

## 1. Security Philosophy
Lamsa is a **local-first** Android AI coding and phone agent. It requires **no paid hosting, no managed backend database, and no Lamsa cloud account**. All workspaces, task queues, audit logs, and encrypted API keys remain on the user's device.

## 2. Evaluation of Upstream OpenPhoneUse (0.0.8) Capabilities
Based on the OpenPhoneUse source tree (`OpenPhoneUse-main.zip`) and inspection of `OpenPhoneUse.apk` metadata (which is upstream OpenPhoneUse, not Lamsa):

| Capability | Risk in Upstream / Stock Agent | Lamsa Mitigation |
| :--- | :--- | :--- |
| **Accessibility Service (`BIND_ACCESSIBILITY_SERVICE`)** | Can read on-screen text and dispatch taps/typing across apps. | Respects `FLAG_SECURE` (never bypasses banking/auth screens). Enforces 10-layer policy & `RiskGuard` + `ConfirmPolicyGate` before `MONEY`, `SECURITY`, `DELETE`, or `SEND` actions. |
| **Screenshots (`takeScreenshot`)** | Could leak passwords, OTPs, or sensitive files to remote LLMs. | Optional `TEXT_ONLY` screen mode in Settings; `SecretRedactor` scrubs API keys/tokens; `PromptInjectionGuard` isolates untrusted screen text. |
| **Camera / Microphone (`RECORD_AUDIO`)** | Risk of silent background recording or unapproved media capture. | `RECORD_AUDIO` only activates during explicit user-initiated voice input; no background camera/mic streaming. |
| **SMS / Call Log / Contacts Permissions** | High-risk permissions trigger Play Protect / OEM phishing blocks and expand data leakage surface. | Omitted from `AndroidManifest.xml` (`READ_SMS`, `READ_CALL_LOG`, `READ_CONTACTS` are not requested). |
| **External Storage (`MANAGE_EXTERNAL_STORAGE`)** | Broad file access if unconstrained. | Coding workspace defaults to app-scoped `filesDir/workspaces`; `WorkspaceManager` enforces canonical path confinement, blocks symlinks, and blocks Zip-Slip on archive import. |
| **Cleartext HTTP (`network_security_config.xml`)** | Man-in-the-middle interception of API keys or code. | `cleartextTrafficPermitted="false"` globally; plaintext HTTP allowed **only** for `localhost`, `127.0.0.1`, and `10.0.2.2` (local Ollama / LM Studio / llama.cpp servers). |

## 3. Coding Agent Security Controls
1. **Command Sandboxing (`SandboxTerminal`)**:
   - Two modes: `STRICT_ALLOWLIST` (default) and `ASK_ALWAYS`.
   - Hard-blocks destructive patterns (`rm -rf /`, `su`/`sudo`, `chmod 777 /`, `curl ... | sh`, fork bombs, block device writes).
   - Strips sensitive environment variables (`*KEY*`, `*SECRET*`, `*TOKEN*`, `*PASSWORD*`, `RELEASE_*`) before spawning child processes.
   - Enforces execution timeouts (default 30s, max 120s) and output byte caps (64 KB).
2. **Secret Redaction (`SecretRedactor`)**:
   - Automatically scrubs OpenAI, Anthropic, Google, xAI, Groq, GitHub PATs, Bearer tokens, URL credentials, and PEM private keys from terminal output, search hits, model-bound reads, and audit logs.
3. **Prompt-Injection Defenses (`PromptInjectionGuard`)**:
   - Wraps untrusted file contents and external data in `<untrusted_data source="...">...</untrusted_data>` delimiters.
   - Detects instruction-override and secret-exfiltration patterns (English and Arabic) and propagates taint to force user confirmation cards back ON.
4. **Network Allowlist (`NetworkAllowlist`)**:
   - Permits HTTPS only to allowlisted model providers, Git hosts, and user-approved endpoints; blocks cloud metadata IPs (`169.254.169.254`) and raw IPv4 literals (except loopback).
5. **Key Storage (`KeystoreSecretBox`)**:
   - API keys and tokens are encrypted with AES-256-GCM using non-exportable keys in `AndroidKeyStore`.
6. **Immutable Local Audit Log (`AuditLog`)**:
   - Records tool, terminal, file, Git, network, approval, and security events to `lamsa_audit.jsonl` with automatic secret redaction.
