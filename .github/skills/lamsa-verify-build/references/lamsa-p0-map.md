# Lamsa P0/P1/P2 implementation map

Re-verify against current main before every implementation.

## P0
1. yt-dlp update/init and truthful engine status.
2. Direct download redirect handling, MIME validation, and useful errors.
3. One live activity timeline with one Stop action cancelling active network work.
4. Empty streamed answer fallback (provider recovery merged in December 2026).

## P1
5. LAN HTTP restricted to private hosts, with redirect revalidation.
6. Shizuku lifecycle binding and distinct unbound/not-running/denied states.
7. Remove policy-only Always rows if they exist in the shipped UI; retain one informational policy.
8. SAF and Unicode-safe paths for Arabic filenames.
9. Video share intent → chat → extractor → Media3 player.
10. Skill installation on disk and slash registry use the same canonical directory.
11. MCP Connected only after initialize + tools/list; test tools/call.
12. Backup/restore includes attachment payloads and is tested on a clean install.

## P2
13. Attachment retention and orphan cleanup; never delete conversation-referenced files.
14. Semantic/repeated-plan loop guard in addition to exact text/tool-loop detection.
15. One notification source of truth.
16. Six interaction paths have real call sites and post-action verification.

## Required build gates
- ./gradlew testDebugUnitTest
- ./gradlew lintDebug
- ./gradlew assembleDebug
