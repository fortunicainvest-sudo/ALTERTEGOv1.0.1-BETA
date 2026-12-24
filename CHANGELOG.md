# Changelog

## [0.3.1] — 2026-12-24

### Security
- `chat.db` is encrypted with SQLCipher 4.6.1; the passphrase is a random key sealed with Android Keystore (`DbPassphrase`). If the sealed key cannot be opened the app fails explicitly instead of generating a new key.
- An existing unencrypted `chat.db` is migrated on first start (`sqlcipher_export`); the plaintext file is kept as a backup until the swap succeeds. The duration is logged under the `ChatDb` tag.
- Allow / Deny buttons of confirmation cards reject taps while another window covers them (tapjacking guard).
- R8 keep rules for SQLCipher, whose native code calls Java classes by name.

### Added
- `localintent` module: strict parser, validator and gate for action proposals produced by an on-device model (the model proposes, the gate decides, the user confirms). Sensitive tools only accept proposals the user wrote directly; recipients must be known contacts; taps must target elements currently on screen.
- Contract files bundled as assets (`assets/localintent`): JSON schema v2 and GBNF grammar for constrained generation.
- `ModelFileVerifier` (SHA-256) and a `LocalModelRuntime` seam. No inference runtime and no model weights are bundled in this build.
- `tools/openphoneuse`: reference gate, evaluation set (32 cases, FR/EN/KO) and scorer.
- GitHub Actions: CI (unit tests, lint, debug build, reference tools) and a signed release workflow that creates a draft release; Dependabot.
- `.gitignore`, `docs/RELEASE.md`, `docs/LOCAL_MODEL.md`.

### Added (on-device inference and API bootstrap)
- llama.cpp runtime, pinned to tag `b6000` (non-deprecated `llama_decode`): JNI bridge `app/src/main/cpp/llama_bridge.cpp`, CMake build, arm64-v8a only. `LlamaCppRuntime` applies the GBNF grammar at every token.
- `ModelDownloader`: https only, writes to `.part`, keeps the file only if its SHA-256 matches, size-capped.
- `BootstrapValidator` (cahier §2.1 / §3): strict JSON contract, every field checked, https endpoint required, key format checked, connectivity check injected by the app, key never shown in errors or `toString()`.

### Removed
- `history/` archives from the working tree.

## 0.3.0 — Enhanced branch

- Added encrypted per-application screen read/control policies (`ALLOW`, `ASK`, `BLOCK`).
- Applied per-application checks to direct screen actions, screenshots, screen reads, system-key actions and individual screen operations within batches.
- Added encrypted, metadata-only action audit records, bounded to 2,000 records.
- Added encrypted mission metadata journal, action-step checkpoints and interrupted mission marking without automatic replay.
- Added in-session per-tool performance summaries (calls, failures, average, p95 and max duration).
- Added a settings page for application access and diagnostics.
- Added audit and mission-history cleanup to the existing delete-all-data flow.
- Added unit tests for policy, action gating, persistence/clear behaviour and performance summaries.
- Left the existing model/provider integration unchanged; no GGUF weights or model runtime were added.
