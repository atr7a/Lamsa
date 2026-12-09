# EXECUTION GRAPH — verified pathway and broken links

Status after Phase 0. ✅ = verified real in code + tests. ⚠️ = exists but has a
verified gap (see FORENSIC_FINDINGS F#). ❌ = missing.

```
User Input (chat composer / live voice / quick entry / routines)
    ↓ ✅ Conversation Context (ChatRepository, workspace bindings, memory filter)
    ↓ ✅ Task Classification (AgentLoop steering + plan classifier)
    ↓ ✅ Agent Orchestrator (AgentLoop; doom-loop + budget detection)
    ↓ ⚠️ Planning / Execution Policy (AgentMode PLAN/BUILD exists in engine +
    │     ToolExecutor.PLAN_READ_ONLY gate, tested; UI selector removed in R1 —
    │     directive §3 requires compact in-composer selector + plan-as-message)
    ↓ ✅ Model Provider (multi-provider streaming: OpenAI/Claude/Gemini/…;
    │     finish_reason w/o [DONE] handled)
    │     ❌ empty-response recovery proof (F12, Phase 1)
    ↓ ✅ Tool Selection (ToolSpecs registry per module)
    ↓ ✅ CapabilityResolver (stateful gate, outcome recording — tested)
    ↓ ✅ Policy & Risk (PolicyEngine: ZeroPlaceboCapabilityEnforcer, RiskJudge,
    │     ConfirmPolicyGate, three-tier permissionMode, FixedSend, taint)
    ↓ ✅ Tool Executor (dispatch → module; settle-verification of screen steps)
    ↓ ⚠️ Actual operations:
    │     ✅ screen/tap/type/swipe · ✅ phone/messaging/alarms · ✅ memory (BM25)
    │     ✅ document conversion · ✅ weather · ✅ media download · ✅ GitHub REST
    │     ❌ terminal toolchains (sh only — F3)
    │     ❌ archive on absolute paths / search across roots (F2)
    │     ⚠️ MCP HTTP (works; silent 20k truncation F4, unproven Connected state)
    │     ⚠️ VPN engine (real DNS; status lies — F5)
    │     ❌ skills beyond prompt-text packs (F1)
    ↓ ✅ Result Verification (settle/diff on screen steps; file ops lack
    │     post-write verification — Phase 5)
    ↓ ✅ TaskLedger Checkpoint (SqliteTaskLedgerStore, resume, idempotency scope)
    ↓ ✅ User-visible Result (cards, trace, trajectory viewer)
```

## Broken links the phases must fix

| Link | Break | Phase |
|---|---|---|
| Policy → PLAN/BUILD UI | selector removed (R1); needs compact composer entry + plan-as-message | 4 |
| Model → truthful summary | empty/empty-after-tools response | 1 |
| Executor → terminal | no real binaries | 1/4 |
| Executor → files | single-root sandbox breaks archives/search | 5 |
| Executor → MCP | truncation honesty; connected-state proof | 5 |
| Registry → skills | install/execute lifecycle is not real end-to-end | 2 |
| UI → capabilities | hardcoded "100 Skills", config-based VPN status, mixed-language settings rows | 6 |

The graph intentionally has ONE executor and ONE policy gate; the directive's
rule "the model cannot bypass ToolExecutor" is enforced by module registration +
CapabilityResolver + enforcer (tested in `CapabilityResolverGateTest`).
