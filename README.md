# Alterego HH Android — Enhanced

Version **0.3.1** — adds an encrypted chat database and an on-device action gate to the 0.3.0 enhancement branch.

This branch preserves the 0.2.0 Android feature implementation and adds user-configurable per-app screen access controls, an encrypted metadata-only action audit, an encrypted mission journal with interruption checkpoints, and in-session tool performance diagnostics. It does not change or include the user's separate GGUF/model file.

- Application ID: `com.homoauctus.alterego.hh`
- Namespace: `com.homoauctus.alterego.hh`
- Android minimum: API 30 (Android 11)
- Version code/name: `3` / `0.3.1`
- Build: `./gradlew :app:assembleDebug`
- Unit tests: `./gradlew :app:testDebugUnitTest`
- Release: see `docs/RELEASE.md` (signed APK, draft GitHub release)

## Important scope notes

- The on-device runtime (llama.cpp `b6000`, arm64) is included, but the model weights are not. Publish them separately; see `docs/LOCAL_MODEL.md`. No screen calls the downloader, the bootstrap validator, or the runtime yet.
- The existing reference provider/connectors behaviour was retained; this is **not** an offline-only build and can still use configured external model providers/connectors.
- Several requested improvements (memory ranking, mission planning, routine scheduling, confirmation/risk evaluation, interrupted-conversation notices, and PDF/text attachment handling) already existed in 0.2.0. They were retained instead of duplicated or rewritten.
- `ENHANCEMENTS.md` describes the new modules and their data boundaries.
- Keep `LICENSE` and `THIRD_PARTY_NOTICES.md` when redistributing this MIT-derived source.

## Build validation

See `TEST_STATUS.md` for exactly what has and has not been run. In short: the `localintent` module compiles and its 64 JUnit tests pass outside Gradle, but the Android build, lint and device behaviour (database migration, tapjacking guard, release/R8 build) still have to be run on a machine with the Android SDK and on a physical device before publishing.
