---
name: lamsa-media-engine
description: Maintain safe direct-file downloads and in-chat playback from local/direct media URLs. Platform-page extraction and media downloads are not supported.
metadata:
  version: "1.0"
  project: atro779/Lamsa
  type: implementation
---

# Lamsa Media Engine

## Goal
A media request must either complete or fail once with a truthful, actionable error. Never extract or download media from social/video pages.

## Architecture
- Direct HTTP is only for actual file URLs. HTML pages and HLS playlists are not saved as completed media.
- YouTube public text metadata/captions and social public text use only their official public APIs, with no login and no video/audio requests.
- Use Media3 ExoPlayer in chat for local attachment URIs, album content URIs, and direct HTTP(S) media URLs.

## Runtime freedom
The on-device player may use a local attachment, album URI, or direct media HTTP(S) URL. Page links are not extracted into streams.

Each route must log the selected route and verify the resulting media. Do not bypass DRM, authentication, or access controls.

## Required tests
- HTTP 200 direct media, redirect chain, 404, 500, and HTML-not-media.
- Page URL and HLS playlist are not reported as completed media downloads.
- Player seek, pause, repeat, and lifecycle cleanup.
- Share URL from Android browser reaches chat as text.

## Storage
- User-visible downloads go to the app's Lamsa Downloads directory or MediaStore.
- Chat attachments remain private and are not silently deleted while referenced by a conversation.
- Clean only orphaned temporary files and expose storage usage.
