# Lamsa Sovereign Migration State

## Completed Sprints (Sprints 0–6 Implemented on `codex/sovereign-sprint-0`)

### Sprint 0 — Sovereign Identity, Languages & Policy Foundation
- Kotlin namespace: `com.lamsa.agent` (`com.lamsa.agent.core` for core agent modules, `com.lamsa.agent.policy` for policy)
- Application ID: `com.lamsa.mobile`
- Languages: English (primary/default) + Arabic (optional RTL); Korean and French removed from UI/resources
- Policy & Takeover: `policy/UserAutonomyPolicy.kt`, `policy/UntrustedDataEnvelope.kt`, `overlay/HumanTakeoverController.kt`
- Focused Sprint 0 unit tests (`UserAutonomyPolicyTest`, `UntrustedDataEnvelopeTest`, `HumanTakeoverControllerTest`, `LangTest`): PASS

### Sprint 1 — Core Built-in Native Tools & Live Context
- Added `org.jsoup:jsoup:1.19.1` to `gradle/libs.versions.toml` and `app/build.gradle.kts`
- `tools/LanHttpTool.kt` + `LanHttpToolTest.kt`
- `tools/WifiScannerTool.kt` + `WifiScannerToolTest.kt`
- `tools/ClipboardMemoryTool.kt` + `ClipboardMemoryToolTest.kt`
- `files/FileWorkbenchExtensions.kt` + `FileWorkbenchExtensionsTest.kt` (Zip-Slip-safe `extractZip`, `searchRegex`, SHA-256 `findDuplicates`)
- `context/OpenMeteoWeatherProvider.kt` + `context/LiveContextProvider.kt` + `OpenMeteoWeatherProviderTest.kt`
- `core/ExecutionDecisionRouter.kt` + `ExecutionDecisionRouterTest.kt`

### Sprint 2 — Remaining Built-in Tools (Direct Intents, Notifications, Routines, Device Control)
- `tools/DirectIntentTool.kt` + `DirectIntentToolTest.kt`
- `tools/NotificationBrainTool.kt` + `NotificationBrainToolTest.kt`
- `tools/RoutineEngineTool.kt` + `RoutineEngineToolTest.kt`
- `tools/DeviceAndContextTool.kt` + `DeviceAndContextToolTest.kt`

### Sprint 3 — Multi-Agent Cognitive Core
- `core/TaskLedger.kt` (Zero-Loss Numeric Preservation)
- `core/PlannerAgent.kt`
- `core/VerifierCritic.kt`
- `core/MultiAgentCoreTest.kt`

### Sprint 4 — Pixel-Accurate Perception, Game Input, Shizuku & Floating Vision
- `perception/MlKitOcrEngine.kt`
- `perception/PixelGridOverlay.kt` (`0..1000` grid)
- `perception/RegionZoomCropper.kt` (`2x` zoom & remapping)
- `perception/VisualDiffDetector.kt`
- `control/GameInputEngine.kt`
- `control/ShizukuBackend.kt` + `tools/ShizukuPowerTool.kt` + `HybridDeviceController`
- `tools/FloatingVisionTool.kt`
- `perception/VisionAndShizukuTest.kt`

### Sprint 5 — ModelHub, Role Routing & Cross-Chat Episodic Memory
- `models/ProviderCatalog.kt` (13 presets including OpenAI, Claude, Gemini, DeepSeek, Grok, OpenRouter, Groq, DashScope GUI-Owl-1.5, Zhipu AutoGLM-Phone-9B, HuggingFace, Ollama LAN, LM Studio LAN, On-Device GGUF)
- `models/RoleBasedModelRouter.kt` (Planner/Coder, Vision/Grounding, Critic/Memory + Auto-Failover)
- `models/LocalLlmEngine.kt`
- `memory/CrossChatEpisodicStore.kt` (Top-3 Auto-Recall, JSON Export, Bulk Delete, Audit JSONL Export)
- `skills/AppCardStore.kt` (`AppCardStore` + `SkillRouter`)
- `models/ModelHubAndMemoryTest.kt`

### Sprint 6 — Transparency HUD, Trajectory Viewer & Final State
- `overlay/FloatingAgentHud.kt` (Pause/Resume + Direct 1-Step vs. Visual Screen badges) + `FloatingAgentHudTest.kt`
- `ui/TrajectoryViewerScreen.kt` (Jetpack Compose step trajectory viewer)
