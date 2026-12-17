# Google account + Google Drive setup (Lamsa)

## Native connection (what end users see)

Lamsa connects to Google with **one button**: Settings → Connectors → Google → **Connect Google**.
Authorization runs through Google Play services' `AuthorizationClient` (Google's current recommended
API for scope authorization on Android). The app's **Android OAuth client** is resolved server-side
from the package name and the signing certificate, so:

- End users never create a Google Cloud project, paste a Client ID, or see a Client Secret.
- No client secret and no access token is stored: the connection saves only the verified account
  email; every API call re-authorizes silently while the user's grant stands. If the grant is
  revoked (or Play services can't renew), Lamsa reports "needs reauthorization" — never a fake
  success.
- Disconnect removes the stored connection locally; the Google-account grant itself can be revoked
  by the user at myaccount.google.com/permissions (Lamsa cannot revoke it without a stored token).

### Scopes, and why each one exists

| Scope | Used by |
|---|---|
| `gmail.readonly`, `gmail.compose` | The existing Gmail tools (search/read; drafts; sending only after user confirmation) |
| `drive.appdata` | The private, hidden `appDataFolder` backup space (encrypted backup/restore) |
| `drive.readonly` | The existing `drive_search` / `drive_read_text` agent tools |
| `drive.file` | **Not requested at connect.** Asked separately, with an explanation, only when the user opens the visible-Drive browser (it uploads and creates folders there) |

## Google Cloud configuration (owner, already done)

- Project `summer-surfer-477012-h2`, Drive API enabled, consent screen External/Testing, owner as
  test user.
- Android OAuth client "Lamsa Android Release": package `com.lamsa.mobile`, SHA-1
  `3A:80:55:A1:93:12:35:44:EE:E9:B0:66:B2:CC:5E:5E:70:05:24:BB` (from `~/.lamsa/lamsa-release.jks`).
- **Debug builds**: signed with a different key, so device-testing the *debug* APK needs a second
  Android OAuth client with the **debug keystore's SHA-1** (`./gradlew signingReport`, package stays
  `com.lamsa.mobile`). Otherwise Play services return `DEVELOPER_ERROR` — an honest failure, not a
  bug in the app.
- While the consent screen is in *Testing*, only test users can authorize. Publishing the app or
  requesting Google verification is **not** required now and is deliberately not done.

## Backup format and location

Backups live in Drive's `appDataFolder` space (hidden from the user's normal Drive, readable only by
this app, authorized by the narrow `drive.appdata` scope). Exactly one file is kept —
`lamsa-backup-latest.enc.json` — and every new backup **updates it in place** (never duplicates).
Content is the existing Lamsa bundle (formatVersion 1: installed vault skills, conversations with
their full messages — ids, roles, texts, steps, timestamps and attachment records, under the payload's
own `schema: 2` marker — and the PIN-sealed provider-key vault) sealed by `AutoSyncManager` with
AES-256-GCM under a passphrase only the user knows. Google stores ciphertext only.

Backups made by older versions hold only the conversation index (ids/titles); they still restore —
as titled conversations without message bodies, stated plainly in the restore message. Newer-schema
payloads are refused with the exact reason, never half-applied.

Restore downloads, decrypts, and **validates** (format version, skill-name safety) *before* anything
local is touched; then conversations are imported in **one atomic transaction** that preserves each
conversation's and message's id, ordering and timestamps, skips ids that already exist on the phone
(so a restore can never delete or overwrite current chats), drops pointers to attachment files that
are not on this phone (the files themselves are not in the backup) and rolls back completely on any
failure. The success message reports counts **verified by reading them back** from the chat store.
The UI states plainly that restore replaces applied skills and provider keys.
Losing the passphrase means the backup cannot be decrypted by anyone — there is no recovery path,
and Lamsa does not pretend otherwise.

Uninstall/reinstall: appDataFolder data remains in Drive; restoring needs the **same Google account**
and the **same passphrase**.

## Release signing (persistent keystore)

The keystore `~/.lamsa/lamsa-release.jks` (alias `lamsa`) is the app's permanent identity. **If it or
its password is lost, no future update can be signed with the same app identity** — keep at least one
offline copy.

The CI workflow builds a separate Debug APK with a temporary debug key. The manual Release workflow
uses the four `LAMSA_*` Actions secrets documented in `docs/ANDROID_SIGNING.md`, fails closed if any
key validation fails, verifies the APK against the pinned official signing-certificate fingerprint,
and only then publishes the versioned GitHub Release with the two official assets:
`Lamsa.apk` and `Lamsa.apk.sha256`. GitHub's `--latest` release designation keeps the permanent
`releases/latest/download/Lamsa.apk` URL pointed at the newest official release; no legacy
`latest` tag or duplicate APK filename is needed.

Owner steps (Cloud Shell → GitHub, secrets never appear in chat or logs):

    # 1. Base64-encode the keystore binary-safely (writes a file; do not cat it to the terminal)
    base64 -w 0 "$HOME/.lamsa/lamsa-release.jks" > "$HOME/.lamsa/keystore.b64"
    wc -c "$HOME/.lamsa/keystore.b64"   # size sanity check only
    # 2. Copy the file's contents into the GitHub secret  LAMSA_KEYSTORE_BASE64
    #    (github.com/atr7a/Lamsa -> Settings -> Secrets and variables -> Actions -> New repository secret;
    #     paste from an editor, not from terminal scrollback)
    # 3. Set LAMSA_KEYSTORE_PASSWORD and LAMSA_KEY_PASSWORD from the value in $HOME/.lamsa/keystore.pass
    #    (open the file only when needed; never paste it into chat, code, or CI logs)
    # 4. Set LAMSA_KEY_ALIAS to the alias actually created in the keystore
    # 5. Verify the SHA-256 fingerprint locally and preserve this exact keystore for all updates:
    #    keytool -list -v -keystore ~/.lamsa/lamsa-release.jks

The four `LAMSA_*` names are the only Actions secrets needed for signing. The Google Android OAuth
client's SHA-1 above is a separate fingerprint and must also correspond to the Release signing
certificate.

## What is verified vs. what needs a device

Verified by automated tests (JVM): scope contracts, native connect/state handling, token retrieval
through the provider, appData create-vs-update against a fake Drive endpoint, backup validation.

**DEVICE_TEST_REQUIRED** (documented in docs/KNOWN_LIMITATIONS.md, never claimed done):
- Live `AuthorizationClient` consent + silent re-authorization on a real device with Play services.
- Real appDataFolder upload/download/restore with a real test account.
- Restore after "clear app data" / reinstall with the same account + passphrase (including the
  multi-conversation comparison, wrong-passphrase, corrupt-file and unsupported-version steps of the
  stage-1 test protocol — the corrupt/wrong-pass/unsupported-version paths are covered on the JVM,
  the full round trip is not).
- Release-signature SHA-1 matching the Google Android OAuth client (first signed release).
