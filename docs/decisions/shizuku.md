# Decision — Shizuku

- **License:** Apache-2.0.
- **Adopted:** binder-based privileged API access without root; user-started server;
  explicit user authorization; our two-step `recover()` flow (rebind → user prompt)
  is tested in `ShizukuBackendRecoverTest`.
- **Rejected:** shipping a root requirement; silent privilege escalation; bundling
  Shizuku inside the APK (the user installs the real Shizuku app).
