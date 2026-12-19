# Lamsa Agent Website

Static website deployed on Vercel for [lamsa-agent.cv](https://www.lamsa-agent.cv/). Set the Vercel Root Directory to `website` (no build step; files are served from `public/`).

- `/` — Arabic landing page (RTL), `/en/` — English landing page (LTR).
- `/docs/` and `/en/docs/` — Bilingual technical documentation.
- `/guides/` and `/en/guides/` — Arabic and English technical guides (AI agent, coding, permissions & privacy, BYOK, MCP).
- Styles and client behavior live in `public/assets/site-v3.css` and `public/assets/site-v3.js` (theme toggle, mobile menu, copy-to-clipboard buttons with toast, and one-time feedback widget).
- `public/llms.txt`, `public/llms-full.txt`, `public/robots.txt`, and `public/sitemap.xml` handle search and AI model indexing.
- Official contact channels: `support@lamsa-agent.cv`, `security@lamsa-agent.cv`, and `business@lamsa-agent.cv`.
