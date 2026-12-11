# Lamsa public website

This directory contains the public-facing project website for [Lamsa](https://github.com/atr7a/Lamsa). It is deliberately separate from the Android application source at the repository root.

## Vercel deployment

Set the Vercel project's **Root Directory** to `website`. This is a static HTML site; no build command or framework preset is required. The public files are served from `website/public`.

## Search discovery

- `/robots.txt`
- `/sitemap.xml`
- `/llms.txt`
- `/llms-full.txt`

The homepage includes server-delivered metadata, canonical URL, Open Graph and Twitter metadata, JSON-LD for WebSite and SoftwareApplication, and visible FAQ content with FAQPage structured data.
