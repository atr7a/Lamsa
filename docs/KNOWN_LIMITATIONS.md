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
   runtime archives (ffmpeg 35.6MB, python 14.3MB uncompressed) dominate. The Release workflow
   now gates signed/R8 APKs under the 115MB limit after validating the external release key.
   `v0.2.1` is 62,350,008 bytes (59.5 MiB) and passed the signed-release, signature, package, and
   version checks end to end.

8. **`testServer` retained** alongside `verifyServer` for compatibility; it reports discovery only
   and is no longer used by the UI.
