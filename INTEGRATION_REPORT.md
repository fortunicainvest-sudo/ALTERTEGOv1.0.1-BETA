# Integration report — Alterego HH Android

## Baseline 0.2.0

Version 0.2.0 carries the Android feature implementation integrated from the supplied OpenPhoneUse 0.0.10 archive. It includes the full Android source tree, test suite, resources, manifest declarations and dependency catalogue. That baseline is preserved as the starting point for 0.3.0.

The baseline modules include agent planning and delegation, screen accessibility and interaction, voice, memory, routines, notifications, files, calendar/contacts, OAuth/connectors/MCP, widgets and responsive/foldable UI. The detailed baseline summary remains in the previous release notes and source history.

## Enhanced branch 0.3.0

The 0.3.0 branch adds only the following new systems on top of 0.2.0:

- Per-application screen-read and screen-control policy (`ALLOW`, `ASK`, `BLOCK`) with encrypted local storage.
- Policy enforcement for screen reads, screenshots, gestures, taps, typing, scrolling, system-key operations and each applicable batch step.
- Encrypted, metadata-only tool audit log with bounded retention.
- Encrypted mission journal with checkpoints and interruption marking; interrupted actions are never auto-replayed.
- Bounded in-session performance metrics for tool calls.
- Settings interface for app policies and diagnostics.
- Clearing audit/mission diagnostics as part of the existing full data wipe.

Memory ranking, task planning, confirmation/risk gates, document tools, routine scheduling and conversation interruption handling already existed in 0.2.0; they were retained rather than duplicated.

## Scope and privacy

No model weights, GGUF file or local inference runtime were added or altered. Existing model-provider and connector behaviour is unchanged; this build is not offline-only. Audit entries contain only timestamp, tool name, app package, outcome and duration. Mission entries contain only identifiers, source, timestamps, status and checkpoint count. Neither system stores prompts, tool arguments or screen content.

The upstream MIT license and attribution notices are retained in `LICENSE` and `THIRD_PARTY_NOTICES.md`.

## Validation status

Static checks passed for the 54 XML files, Kotlin package/directory correspondence, project identity and manifest component references (the single non-source component is AndroidX `FileProvider`, supplied by its dependency). A Gradle unit-test build was attempted but could not start: the wrapper could not resolve `services.gradle.org` to download Gradle 9.9.3. No Android SDK is installed in the preparation environment. Therefore 0.3.0 is a source-code delivery, not a build-certified APK; unit tests still need to be executed on a machine with the required Gradle distribution and Android SDK.
