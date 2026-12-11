# KNOWN LIMITATIONS — honest state after Phase 7

Each item: what is not proven, the precise reason, and the next action.

1. **No on-device verification of runtime-only behavior.** The recovery executed on CI/unit tests
   only. Actions that need hardware or a signed device run stay `DEVICE_TEST_REQUIRED`:
   `analyze_documents` on real device files, VPN tunnel (IPv6 leak/TCP fallback/TC replies),
   W^X/PTY terminal runtime, Live stages 9–12 (realtime socket, CameraX, TTS interruptions),
   `connectedDebugAndroidTest`. Next action: device pass with a signed build.

2. **Live Assistant stages 9–12 (Phase 8 of the directive) not started.** No claim of voice-live,
   screen-share or session-resumption capability is made in this state. Next action: Phase 8 per
   `LAMSA_LIVE_ASSISTANT_SPEC.md`.

3. **Expansion addendum features beyond the phase table** (message actions, generated-file viewers,
   skill editor UI, memory personalization UI, projects UI, settings center) are planned in
   `docs/EXPANSION_INTEGRATION.md` but not implemented. The traceability matrix marks them honestly.

4. **MCP stdio requires the loopback bridge path** and its on-device process behavior is
   `DEVICE_TEST_REQUIRED` (unit tests run the real bridge on the JVM).

5. **Google Drive backup/restore** has not executed the full destructive device test
   (install → backup → uninstall → reinstall → restore → verify per category), so "Restored" is
   never displayed without that proof (enforced by the zero-placebo policy).

6. **Arabic coverage of dynamic strings**: exact-match catalogue; strings composed at runtime with
   numbers keep their English skeleton by design (numerals are language-neutral). Full
   parameterized Arabic formatting would need a pattern-based catalogue — planned, not done.

7. **APK size**: 97.8MB debug is under the 115MB hard limit but above the 55MB preference; the two
   runtime archives (ffmpeg 35.6MB, python 14.3MB uncompressed) dominate. Release/R8 size not yet
   measured in CI (no signing config in the open repo).

8. **`testServer` retained** alongside `verifyServer` for compatibility; it reports discovery only
   and is no longer used by the UI.

9. **lamsa-agent pass (agent build verification): device validation remains `NOT TESTED`.** The
   agent sandbox has no physical device (`adb devices` empty), so install, launch, permissions,
   and end-to-end runtime behavior of the freshly built APK are unproven. Build evidence:
   `check_strings` ok; `testDebugUnitTest` 491/0; `lintDebug` 0 error-level issues (repairs
   recorded in `TEST_EVIDENCE.md`); `assembleDebug` APK debug 97,651,221 bytes, SHA-256
   `6e109fdc…65dba3`, under the 115 MiB limit.

10. **Remaining lint warnings (non-error)**: ~35 `Typos` (font_certs.xml), 90 `UseKtx`, 9
    `NewerVersionAvailable`, 11 `GradleDependency`, 6 `UseTomlInstead`, 5 `PrivateResource`,
    widget `UnusedAttribute` — style/dependency debt only, no runtime crash paths; listed for
    honesty, not scheduled in this pass.
