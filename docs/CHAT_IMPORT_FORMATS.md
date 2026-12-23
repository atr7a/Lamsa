# Chat export import formats

Lamsa imports conversation exports locally. The import screen uses Android's document picker, so the user chooses the exact JSON, ZIP, or TXT file. The importer does not scan shared storage, request all-files access, call provider APIs, or upload imported content.

## Recognized formats

| Source | Accepted input | Parser behavior |
| --- | --- | --- |
| ChatGPT / OpenAI | `conversations.json` or split JSON shards with `mapping`, `current_node`, and message nodes | Follows the active node path and imports visible user/assistant text. Alternate ChatGPT branches are not expanded. |
| Claude | `conversations.json` records containing `uuid`, `name`, and `chat_messages` | Imports human/assistant text blocks and timestamps. Tool/thinking-only blocks are omitted. |
| DeepSeek | One session JSON using the v3 `messages` / `fragments` structure | Imports the active path and preserves each alternate leaf as a separate chat. |
| Facebook Messenger | JSON thread files with `participants` and `messages` | Imports message text and timestamps; simple media references become attachment markers. |
| Instagram Direct | ZIP containing `messages/**/message_N.json` JSON files | Joins parts from the same thread folder, sorts by timestamp, and imports text plus media markers. |
| Telegram Desktop | `result.json` with `chats.list`, or a single-chat JSON object | Imports message text and uses the exported account ID / outgoing flags to identify messages sent by the account owner where available. |
| WhatsApp | Plain-text `.txt` chat export, or a ZIP containing one | Supports common Android/iOS date-time line prefixes and multiline message bodies. |
| Lamsa | Lamsa's own exported JSON with a `conversations` array | Imports the exported conversation/message text and timestamps. |

Provider export schemas change. The parser uses recognizable structural fields, not just filenames; unsupported or ambiguous JSON is rejected rather than treated as a chat. Meta exports that do not identify the account owner may use a best-effort sender heuristic, so check the role direction after import.

## Deliberate limitations

- HTML-only exports are not parsed in this version. Select the provider's JSON export where available.
- Original media binaries, uploaded files, reactions, citations, model metadata, tool traces, and provider-specific UI state are not recreated as native Lamsa attachments. Textual filenames may appear as markers.
- ChatGPT imports its active branch. DeepSeek imports alternate leaves as separate conversations.
- WhatsApp role direction is inferred from the first sender in the selected text export.
- JSON files are limited to 96 MiB. ZIP import is limited to 600 entries, 48 MiB per entry, and 160 MiB expanded data.
- All imported conversations are marked as third-party content for Lamsa's trust/safety handling. Existing local chats with matching IDs are left unchanged.

## Telegram Vault storage

Telegram Vault is a separate, optional feature. It uses the Telegram account and a private channel owned by that account; the app does not need a bot token or a Lamsa-operated storage server. Automatic encrypted app sync is off by default and can be disabled in Connectors at any time. The scheduled worker checks the user's sync grant and selected channel before uploading.

App snapshots and selected file uploads are encrypted locally with the user's recovery passphrase before upload. Telegram private channels are cloud chats, not end-to-end encrypted Secret Chats: document names, channel names, and captions remain visible to Telegram. Agent file operations are constrained to Lamsa-approved local roots and confirmation is required for cloud writes, restores, and deletion. The agent cannot silently widen file access or switch on automatic sync.

Neither chat-import fixtures nor application source changes contain user conversation data, Telegram credentials, recovery phrases, signing material, or personal account exports.
