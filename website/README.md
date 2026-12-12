# Lamsa public website

This directory contains the public-facing project website for [Lamsa](https://github.com/atr7a/Lamsa). It is deliberately separate from the Android application source at the repository root.

## Vercel deployment

Set the Vercel project's **Root Directory** to `website`. This is a static HTML site; no build command or framework preset is required. The public files are served from `website/public`.

## Language routes

- `/` — Arabic, right-to-left.
- `/en/` — English, left-to-right.

Both pages contain complete initial HTML, route-specific metadata and reciprocal `hreflang` links. They share the responsive CSS and the small accessible mobile-navigation script.

## Search discovery

- `/robots.txt`
- `/sitemap.xml`
- `/llms.txt`
- `/llms-full.txt`

Each language page includes a canonical URL, Open Graph and Twitter metadata, JSON-LD for the project software, and crawlable page content. The visible FAQ is included in the page HTML.

The 1200×630 Open Graph image at `/social-card.png` is rendered from `social-card-template.html` and uses an original Android screenshot from `public/assets`.
