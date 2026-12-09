# Decision — PCAPdroid

- **License:** BSD-3-Clause.
- **Adopted (concept):** non-root packet capture via VpnService; strict
  UDP/DNS-first parsing before generic forwarding; graceful degradation when the
  tun is unavailable. Informs `DnsProxyEngine` robustness.
- **Rejected:** full packet-capture export features (not needed by the agent).
