---
name: lamsa-media-engine
description: Fix and extend Lamsa media download and in-chat playback. Use for yt-dlp init and update, honest engine status, download_url redirects, MediaStore saves, and Media3 ExoPlayer playback from attachments, album, or extracted stream URLs.
metadata:
  version: "1.0"
  project: atro779/Lamsa
  type: implementation
---

# Lamsa Media Engine

## Goal
A media request must either complete or fail once with a truthful, actionable error. Never loop on "update yt-dlp" and never report a plugin ready before a successful runtime probe.

## Architecture
- Prefer the bundled youtubedl-android 0.18.1 integration for supported site extraction.
- Initialize YoutubeDL and FFmpeg once per process where practical.
- Update using the runtime API `updateYoutubeDL(Context, UpdateChannel.STABLE)`; resolve reflection signatures defensively and unwrap InvocationTargetException.
- Direct HTTP is only for actual file URLs. It is not a substitute for site extractors.
- Use Media3 ExoPlayer in chat for local attachment URIs, album content URIs, and validated HTTP(S) media streams.

## Runtime freedom
The on-device agent may choose:
1. Local attachment or album URI.
2. Direct media HTTP(S).
3. Extract stream then play.
4. Extract then download.

Each route must log the selected route and verify the resulting media. Do not bypass DRM, authentication, or access controls.

## Required tests
- Update API resolution with UpdateChannel.STABLE.
- Missing library and update exception report honest states.
- HTTP 200 direct media, redirect chain, 404, 500, and HTML-not-media.
- HLS playlist is not reported as a completed downloadable video unless segments are actually downloaded/merged.
- Player seek, pause, repeat, and lifecycle cleanup.
- Share URL from Android browser reaches chat as text.

## Storage
- User-visible downloads go to MediaStore or SAF.
- Chat attachments remain private and are not silently deleted while referenced by a conversation.
- Clean only orphaned temporary files and expose storage usage.
