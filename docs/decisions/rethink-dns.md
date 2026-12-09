# Decision — Rethink DNS

- **License:** MPL-2.0 (plus its bundled components).
- **Adopted (concept):** DNS-over-HTTPS resolution inside a VpnService tun with a
  blocklist layer; per-domain blocking decisions; cache-first resolution. Our
  `vpn/DnsProxyEngine.kt` follows this architecture with our own DoH client.
- **Rejected:** copying its firewall/UI layers; MPL code copied verbatim (we wrote
  our own implementation of the concept).
