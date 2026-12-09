# IMPLEMENTATION TRACEABILITY — WP-1 … WP-10

Each work package maps to its commit on `main` and its test files.

| WP | Scope | Commit | Unit tests |
|---|---|---|---|
| WP-1 | Agent core foundations (loop, screen tools, gates) | `972130c` | `AgentLoopResilienceTest`, `RiskJudge`/confirm-gate tests |
| WP-3 | Permission modes (three-tier), ConfirmPolicyGate | `6edd1a2` | `PermissionNoteTest`, confirm-gate tests |
| WP-4 | Memory + skills runtime | `aac2150` | `MultiAgentCoreTest`, memory tests |
| WP-5 | MCP bridge (client, tools/list, runtime calls) | `b8398f7` | connector/MCP tests |
| WP-6 | Model profiles & fallback chain | `3c76c3e` | `OpenCodeResilienceTest` |
| WP-7 | Projects & workspaces | `e544bde` | workspace tests |
| WP-8 | Sovereign runtime (coding, git engine, sandbox) | `5f5fb5e` | `CodingModuleTest`, `SovereignLoopTest` |
| WP-9 | Document/converter tools | `4eee530` | conversion/document tests |
| WP-10 | VPN (DoH DNS engine), app inspector, web automation, Shizuku recover | `ebfb280` | `VpnConfigStoreTest` (8), `DnsProxyEngineTest` (6), `WebAutomationBridgeTest` (5), `ShizukuBackendRecoverTest` (4) |
| —  | README product-page rewrite | `8097abf`, `0f4c365` | — |
| Stage 1 | CapabilityResolver gate + docs + root cleanup | this commit | `CapabilityResolverTest`, `CapabilityResolverGateTest` |

Gate at each WP: `testDebugUnitTest lintDebug assembleDebug`, 0 failures, APK within
the 60–99 MB target. Baseline gate: 265 tests, 0 failures, 91 MiB APK.

Tag history: `pre-stage-1` → `0f4c365` (stage-1 start).
