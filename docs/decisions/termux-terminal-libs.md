# Decision — Termux terminal libraries

- **License:** GPL-3.0 (termux-app core); terminal-emulator/terminal-view libraries same.
- **Adopted (concept):** isolated shell-session model, PTY-per-session, ANSI/VT100
  emulation feeding a screen buffer the agent can read — informs the sandbox terminal
  of the coding runtime.
- **Rejected:** direct GPL code dependency in the app; Lamsa re-implements the thin
  PTY/ANSI layer it needs under its own license.
