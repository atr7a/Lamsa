# Decision — mobile-mcp

- **License:** MIT.
- **Adopted (concept):** exposing device actions (tap, swipe, launch app, read
  screen) as MCP-style tools with stable names and JSON schemas — the shape Lamsa's
  tool specs already follow; deny-by-default capability gating around device tools.
- **Rejected:** ADB-over-network dependency (Lamsa acts on-device via Accessibility).
