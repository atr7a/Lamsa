# Changelog

## 0.7.0

- Refined chat, composer, thoughts, and Settings presentation with neutral light surfaces and reserved purple accents.
- Added deterministic turn intents, intent-scoped tools, alternating-read loop detection, and bounded research execution.
- Kept raw request/response logs opt-in and closed unfinished running events with explicit failures.
- Compacted model history and separated resource errors from capability-wide failures.

## 0.6.0

- One failed tool call (such as a 404) no longer blocks the rest of its tool group for the run.
- New run view: the agent's sentences with each step under them; finished runs fold into one line.
- The agent is told to try another route after a failure, to search in parallel and to always answer.
- Default reasoning effort is "Max" and the output limit is 64,000 tokens; cut-off replies are reported.
- Downloads screen, simpler settings page.
- Video-site inspection, the embedded player and the floating button are removed.

## 0.5.1

- Stabilized agent execution, provider failures, repeated-tool protection, and timeline event merging.
- Added local SQLite/FTS5 decision memory with progressive retrieval and session summaries.
- Added keyless last-30-days public-source search with ranked, deduplicated results and explicit source errors.
- Improved the existing execution timeline with request/response details and safe local image previews.

## 0.4.0

- Lamsa writes first (opt-in): an hourly check of new notifications and the next day's calendar, sent as a notification and to your Telegram bot.
- Plan mode now researches without changing anything, and "execute" switches back and runs the plan.
- The Telegram bot chats back; tasks run only when you press Run or send /do. WhatsApp remote through a second number.
- Send a skill or MCP link in chat and approve to add it. Installed skills are now actually loaded, and can be switched off.
- One-tap MCP grid with official service marks; provider cards in settings.
- New home screen, new side list that follows your finger, and a plainer activity panel.

## 0.3.0

- Fix the crash when opening Telegram storage in release builds (R8 was removing TDLib's native bindings).
- Redesigned live execution panel: a collapsed row that opens into an icon timeline of thoughts and actions.
- Redesigned sidebar with stat tiles and shortcuts; choose which sections it shows.
- Control Lamsa from your own Telegram bot, paired to one chat; confirmations stay on the phone.
- New status-bar icon.

## 0.2.9 (check-only candidate)

- Keep Telegram storage capabilities represented in the same Settings group as cloud backup.
- Add local, user-selected chat imports for ChatGPT, Claude, DeepSeek, Meta Messenger/Instagram, Telegram Desktop, WhatsApp TXT, and Lamsa JSON/ZIP exports.
- Keep imported conversation data on-device; reject unknown formats and preserve existing chats instead of overwriting them.
- Verify device actions against a freshly read accessibility snapshot; report unconfirmed actions rather than claiming success when no visible effect is detected.
- Remove the duplicate legacy Live Thinking trace renderer.
- Preserve MCP read-only and destructive annotations through the local stdio-to-HTTP bridge.
- Show configured MCP connections rather than decorative connector catalogue entries.
- Consolidate skill storage in the internal vault, migrate eligible legacy skills without deleting unrelated files, and support bounded ZIP imports with path-traversal rejection.
- Remove skill management shortcuts from Settings and the drawer so management stays in the Skills tab.
- Record agent run preparation time alongside the existing step timing metrics.

Official signed builds and full release notes are published on [GitHub Releases](https://github.com/atr7a/Lamsa/releases).

## 0.2.x

- Signed public release line for `com.lamsa.mobile` (`arm64-v8a`, Android 11 / API 30+).
- Native Arabic RTL and English interfaces built with Kotlin and Jetpack Compose.
- Plan and Build modes, BYOK multi-model provider support, and verified MCP connector lifecycle.
- Optional Android Accessibility and Shizuku automation behind explicit user confirmation.
- Bilingual website, technical guides, documentation, structured SEO/GEO metadata, and dedicated contact channels.
