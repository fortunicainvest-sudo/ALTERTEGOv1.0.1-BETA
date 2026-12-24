# Publishing a release

The release workflow (`.github/workflows/release.yml`) builds a signed APK and creates a **draft** GitHub release. Nothing is public until you publish the draft yourself.

## One-time setup

1. Create a signing key. Keep it, and its passwords, somewhere safe: losing it means users cannot update the app.
   ```
   keytool -genkeypair -v -keystore alterego-release.jks -alias alterego -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Never commit the `.jks`. `.gitignore` and the CI both refuse it.
3. In the GitHub repository, Settings → Secrets and variables → Actions, add these **secrets**:
   - `RELEASE_KEYSTORE_BASE64`: `base64 -w0 alterego-release.jks` (on macOS: `base64 -i alterego-release.jks`)
   - `RELEASE_STORE_PASSWORD`
   - `RELEASE_KEY_ALIAS` (here `alterego`)
   - `RELEASE_KEY_PASSWORD`
4. Before the first release, check the two action versions flagged in `TEST_STATUS.md`.

## Each release

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add a `## [x.y.z] — date` section to `CHANGELOG.md`. Its text becomes the release notes. The workflow fails without it.
3. Merge to `main` with CI green.
4. Run the **Release** workflow once with `check_only` ticked: it builds, signs and verifies everything but creates nothing.
5. Run it again with `check_only` unticked. It creates the draft `vX.Y.Z` with `AlteregoHH.apk` and `AlteregoHH.apk.sha256`.
6. Read the draft, install the APK on a real device, then publish.

## Pinning the signing certificate

The first run prints the certificate SHA-256 in the job summary. Store it as the repository variable `EXPECTED_CERT`; later builds then fail if they are signed with any other key.

## Local signed build

Put the same four values in `~/.alteregohh/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), then run `./gradlew assembleRelease`. Without them the release build stays unsigned.

## Before publishing: manual device checks

These cannot be automated here and are listed in `TEST_STATUS.md`: database migration from a 0.3.0 install, cold-start time, search after migration, the tapjacking guard, and that the **release (R8-minified)** build starts and opens the chat database.
