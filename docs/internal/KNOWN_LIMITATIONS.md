# Internal verification notes

Maintainer notes only. Do not link this file from the public README or the website.

These items are not proven on a signed device build unless a later note says otherwise:

1. Runtime-only paths covered by CI and unit tests only: document analysis on real device files, VPN tunnel behavior, terminal runtime, and connected instrumented tests.
2. Live assistant stages beyond the shipped chat and task loop are not part of the public release claims.
3. Planned UI for skills, memory, projects, and a full settings center is not the current product surface.
4. MCP stdio on device still needs a signed-device pass. JVM tests cover the bridge.
5. Google Drive backup and restore must not show a restored state until a full device round-trip has been recorded.
6. Runtime Arabic strings that include numbers keep a neutral numeral skeleton.
7. Release APK size is gated by the release workflow. Debug builds are larger because of unpacked runtime archives.
8. `testServer` remains for compatibility and is not a user-facing control.
