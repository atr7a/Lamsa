# Decision — NetGuard

- **License:** GPL-3.0.
- **Adopted (concept):** the idea that a VpnService can do traffic-level control
  without root, and that the tun must forward only what it can safely resolve —
  hence our IPv4/UDP-first scope with IPv6/TCP fallback planned for stage 6.
- **Rejected:** GPL source reuse; per-app filtering UI (out of scope for an agent tool).
