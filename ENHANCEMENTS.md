# Alterego HH Enhanced — 0.3.0

## Baseline systems retained from 0.2.0

The following capabilities were already in the baseline and were not recreated unnecessarily:

- Agent loop, tool planning/delegation and risk/confirmation handling.
- Structured memory storage, memory ranking and contextual retrieval.
- Routine scheduling, deferred runs and recovery notices for interrupted conversations.
- File tools for listing, searching, copying, moving, renaming and reading supported text/PDF content.
- Conversation history, attachment retention, notifications and existing connector/provider flows.

## New additions in 0.3.0

### 1. Application-specific screen access

`AppAccessPolicy` and `EncryptedAppAccessPolicyStore` allow the user to set separate rules per Android package for:

- Screen reading (`get_screen`, `screenshot`).
- Screen control (taps, long press, typing, scrolling, gestures, system key actions and steps inside a batch).

Each capability can be `ALLOW`, `ASK` or `BLOCK`. Unconfigured applications default to `ALLOW`, preserving the previous behaviour until the user changes a rule. `ASK` uses the existing security confirmation flow. Batch actions re-check the package for each screen operation so a batch that switches applications cannot carry the first application's permission into the next one.

The rules are stored under the app's private files directory and encrypted with a dedicated Android Keystore AES-GCM key. These rules supplement Android's own permissions; they do not replace them.

### 2. Encrypted action audit

`EncryptedActionAudit` stores a bounded history of tool metadata only:

- timestamp;
- tool name;
- foreground application package, when available;
- outcome;
- duration.

It deliberately does not store prompts, conversation text, tool arguments, screenshots or screen contents. Each record is separately encrypted with Android Keystore AES-GCM. The settings page displays the latest records. The app's "delete all data" flow clears this history.

### 3. Mission journal and safe interruption checkpoints

`EncryptedMissionJournal` stores only mission metadata: identifier, conversation identifier, source, timestamps, state and checkpoint count. It does not persist the task prompt, model response, tool arguments or screen information.

On process start, missions that were left in `RUNNING` become `INTERRUPTED`. The journal never replays an interrupted action automatically; the user must review and restart a task. The journal is visible in settings and is cleared by the app's "delete all data" flow.

### 4. Tool performance diagnostics

`ToolPerformanceTracker` keeps a bounded in-memory sample buffer (up to 2,000 tool calls) and shows calls, failures, average duration, p95 duration and maximum duration. It stores no user content and is session-only; the "delete all data" flow clears it.

### 5. Settings and diagnostics UI

A new settings page, **Application-specific access**, exposes per-app read/control policies, recent action records, per-tool timing statistics and mission recovery history.

### 6. Additional tests

New tests cover policy evaluation, blocking of touch and system-key actions, confirmation for ASK, bounded performance metrics, encryption boundaries for metadata stores, persistence across instances, interrupted mission marking and clearing.

## Model integration deliberately not changed

The model/GGUF integration was not modified and no model file or model runtime was added. The external provider and connector behaviour already present in the 0.2.0 baseline remains unchanged. Connecting the user's separate local model is a future integration task and is not required for the security/diagnostic additions in this branch.

## Validation status

Static checks were run on the project structure, XML resources, manifest component declarations, Kotlin package paths and residual product identifiers. A full Gradle build and unit-test execution were attempted but could not start because the Gradle 9.9.3 distribution host (`services.gradle.org`) was unreachable by DNS in the preparation environment; no Android SDK was installed there. Therefore the source archive is **not yet build-certified**, and the new tests have not been executed here.

## Ported from the HH Android base (chat.db encryption, tapjacking guard)

- **chat.db is encrypted with SQLCipher** (`net.zetetic:android-database-sqlcipher` 4.6.1). The key is a random 32-byte passphrase generated once per install, sealed with Keystore AES-GCM (`DbPassphrase`). If the sealed passphrase exists but cannot be unsealed, the app fails explicitly instead of creating a new key that would make the database unreadable.
- **Existing plaintext databases are migrated** on first start: `sqlcipher_export` writes an encrypted copy, `user_version` is preserved, and the file is swapped in with the plaintext kept as a backup until the swap succeeds.
- The stores that share `chat.db` (`SqliteChatRepository`, `SqliteMemoryStore`, `NotificationStore`, `SqlPort`) now import SQLCipher's `SQLiteDatabase`. `usage.db` stays on the framework SQLite (separate file, unchanged).
- **Tapjacking guard**: `Modifier.rejectTouchesWhenObscured()` rejects taps on the Confirm card's Allow and Deny buttons when another window covers them.
- Not build-certified in this environment (no Android SDK / Gradle). Migration and Keystore behaviour need an on-device test.
