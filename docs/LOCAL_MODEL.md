# On-device model

## What this build contains
- llama.cpp `b6000` through CMake (`app/src/main/cpp/`), arm64-v8a only. The JNI names are bound exactly; R8 keeps `LlamaNative`.
- `LlamaCppRuntime`: loads a GGUF file, wraps the prompt in ChatML, applies the grammar `assets/localintent/proposal.gbnf` during sampling, and returns text. The output still goes through `StrictJson` and `ProposalGate`.
- `ModelDownloader`: downloads over https into app storage and keeps the file only if its SHA-256 matches.
- `BootstrapValidator`: the first-run JSON configuration (cahier §3). It checks every field and calls the connectivity check you pass in.

## What is NOT in the repository
- The model weights (`model_q4_k_m.gguf`, LFM2-700M Q4_K_M, about 447 MB). Git refuses files over 100 MB, and the APK would be unusable. Publish it as a GitHub release asset or on any https host.
  SHA-256: `c344d99a37527826befa442fa2f08c4c55db12f7ea438ddb259ef0f0798b6e38`
- The licence of the weights (`lfm1.0`). Read it before redistributing.

## Flow at runtime
1. Settings → model: the app calls `ModelDownloader.download(url, filesDir/models/..., sha)`.
2. `LlamaCppRuntime.load(file)` once, off the main thread. The first load takes seconds and uses RAM.
3. `LocalIntentPipeline(runtime, grammar).propose(text, language, ctx)`. Act only on `NeedsConfirmation`.
4. Call `close()` when the app no longer needs the model.

## Not yet done
- No screen calls the downloader, the bootstrap validator, or the pipeline. Those screens are the next step; they need Compose code that has not been compiled here.
- No measurements on a phone: speed, RAM, and accuracy of Q4_K_M on the 32 evaluation cases.
- `tools/openphoneuse/eval/score.py` must be fed real outputs from the device before trusting the model.

## Build
```
./gradlew assembleDebug    # compiles llama.cpp for arm64; needs NDK and CMake 3.22.1 installed in Android Studio
```
The first build downloads llama.cpp from GitHub (about 100 MB of source) and takes several minutes.
