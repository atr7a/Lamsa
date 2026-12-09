# Decision — Browser Use

- **License:** MIT.
- **Adopted (concept):** DOM → structured element list with stable indices the
  model acts on (click by index, not coordinates), and scripted browser actions as
  reviewable strings — mirrors `control/WebAutomationBridge.kt` and the marked
  screen layout.
- **Rejected:** Playwright/desktop browser dependency; cloud browser relay.
