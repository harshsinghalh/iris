# Android verification record

## 2026-12-20 · Reference audit

- Fork and upstream base c7bd197cee89ae1315690ed8188262e576d2806c. No push or published APK. The earlier temporary build tree was lost. This record describes the regenerated branch only.
- Inspected GPUI, the Swift helper, IrisCore, IrisLlama, the font resources and scripts/llama/PIN. Checked model revisions against Hugging Face metadata. Tiny SHA-256 was independently verified on the downloaded 471482240-byte GGUF.
- Ran `bash parity-fixtures/regenerate.sh && git diff --exit-code -- parity-fixtures` after staging the oracles. Swift 6.1.2 with warnings as errors and Python 3. Passed 34 round trips, 231 deliberate refusals, 20 diffs, 16 prompt variants in two formats, 288 decision rows, four model entries and twelve font/license digests. Zero differing files. Phase 0 passed.
- Native, device, Compose and release measurements are pending. Never treat host timings as Android benchmarks.

## Native checkpoint · phase 1 in progress

- `cd android-core-rust && ./build-llama.sh host x86_64` and `./build-llama.sh arm64-v8a` use the desktop b12110 pin, Android NDK r29 and API 28. ARM compilation identified 13 implicit half-to-float conversions in two third-party KleidiAI sources.
- `cargo test -p iris-protector` passed 3 tests including 10,000 generated inputs. `cargo test -p iris-diff` passed 2. `cargo test -p iris-rewriter` passed 11 including all 100 chunk vectors, 30 parser vectors and 288 Quick Fix decisions.
- `cargo test -p iris-inference -p iris-models -p iris-storage -p iris-openai-local` passed 6 tests, including encrypted reopen, corruption and opt-in network checks. A cross-build range syntax error in the tier advisor was corrected. Full workspace and binding checks remain open.

## Phase 1 · native gate passed on 2026-12-20

The initial core commit was 67c33e4. The following checks use all eight crates and the linked bridge. All paths are relative to android-core-rust.

- `./build-llama.sh host x86_64` and `./build-llama.sh arm64-v8a` linked CPU builds, four selected ARM variants, KleidiAI and Vulkan. Explicit scalar promotions removed the 13 Clang warnings. CMake 3.31 prints an upstream FetchContent policy advisory at configure time.
- `./verify.sh` ran `cargo fmt --all --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace --locked` and `cargo test --workspace --all-features --locked`. Each test configuration passed 25 tests, none failed or ignored. The protector runs 10,000 generated cases per configuration. UniFFI 0.29.4 generated target/android/kotlin/app/iris/nativecore/iris_uniffi.kt.
- `./android.sh` ran `cargo ndk -P 28 --link-libcxx-shared -t arm64-v8a -t x86_64 -o "$PWD/target/android/jniLibs" build --release --locked -p iris-uniffi`. Both targets linked. The packaging checks passed for 10 ARM and 6 x86_64 libraries, including their non-system dependencies.
- `cargo run --locked --example live -p iris-uniffi --features cli -- "$IRIS_HOME/tiny.gguf"` passed on Linux CPU. Parallel compilation was running. Verification plus mmap took 21704 ms in a debug Rust build. Both requests reused the prefix. A protected mention survived correction and a clean sentence was unchanged.

| Host input | First token ms | Total ms | Tokens | Tokens/s including prompt |
|---|---:|---:|---:|---:|
| Correction | 2260 | 6415 | 11 | 1.71 |
| Already correct | 680 | 1873 | 5 | 2.67 |

ADB listed no attached device. Hardware performance, acceleration, UI and release verification are open. No GitHub push, release or published checksum.

## Phase 2 · Android foundation in progress

- Native gate commit 0f70f86. Checked all six TTFs and six OFL notices against parity-fixtures/fonts.json before copying. Kept their exact bytes.
- Gradle 8.14.3, Kotlin 2.2.21, JDK 21 with JVM target 17, minSdk 28 and compileSdk 36. Fixed the Kotlin JVM target lookup in the shared Gradle script and updated Groovy property assignments.
- FOSS compilation reached the app after the three core modules. The first design system report shows five stable classes and three skippable composables. The app and lint gate still need verification.

## Phase 2 · foundation gate passed on 2026-12-20

- First run flagged file locations, unlabelled color values and Android host classes in the UI report. Moved each source under its package, named all palette values and separated Android lifecycle hosts from the Compose screen. The checker now also fails if any Compose module is missing its report.
- `./gradlew :app:clean :app:assembleFossDebug :app:assembleStandardDebug :core:testDebugUnitTest detekt ktlintCheck stabilityCheck --continue --warning-mode all` completed successfully in 2m 53s. 187 tasks, 94 executed, 93 up to date. Eight tests passed with zero failures and zero skipped. Four Compose reports passed the stability check. No Detekt or ktlint findings.
- `python verify-package.py` verified 20 libraries in each APK including both ABIs, plus six original TTFs and six matching license files. No GGUF or key file was packaged. `apksigner verify --verbose` showed one debug signer and v2 verification on both APKs. `zipalign -c -P 16 4` passed on both. The repeatable command is `bash android/verify.sh`.
- These are debug packaging checks. No signed production release, published artifact or device result exists. The private patch restored byte-for-byte into a separate checkout using `git am --keep-cr`.

## 2026-12-21 · Phase 3 reconstruction

Restored the saved branch at a1eb43d with git am --keep-cr --committer-date-is-author-date, then compared every archived source and generated file. Zero differences. Reconstructed the text bridge, ReviewSession and the integration tests lost after the previous checkpoint. The original frozen-read test measured 354 ms against a 250 ms ceiling. A separate deadline timer now measures from entry and reserves time for coroutine dispatch. The assertion still requires at most 250 ms. The complete phase gate has not run yet.

## 2026-12-21 · Phase 3 unit and Robolectric gate passed

- Connected both selection actions, the share receiver, tile and optional accessibility service. Rechecked the editor after focus changes and before write or undo. Fixed a missing coroutine import and two Detekt return-count findings. Rebuilt after new controller and test sources arrived during an earlier compilation.
- Ran `cd android && ./gradlew formatKotlin && bash verify.sh`. Both debug variants assembled. Final Gradle verification completed in 27 s with 254 tasks, including four Compose reports. Detekt and ktlint passed. XML totals were 26 tests, zero errors, failures or skipped cases. Eighteen tests covered the bridge and overlay, including actual AccessibilityNodeInfo calls under Robolectric. The stalled read returned in **206 ms** with the limit unchanged at 250 ms.
- Both packaged manifests passed the trigger and permission checks. Both debug APKs passed v2 signature checks, 16 KB zip alignment and verification of the packaged native libraries, fonts and licenses.
- ADB listed no device and this host exposes no KVM. OEM floating windows, real keyboards, hardware acceleration, actual device inference, visual regression, performance, soak tests, release signing and publication remain open. No GitHub changes.

## 2026-12-21 · Phase 4 feature integration in progress

Added seven feature modules, the Android activity and data controllers, selective review, learned terms, local server controls and a private GPU probe. All 20 desktop diff fixtures reconstructed both sides in the Kotlin parser. The malformed-answer, dictionary, tone and package-search tests passed. The first connected build flagged a dependency injection annotation target and a numeric literal. Both were made explicit. Integrated Compose tests and a complete verification rerun remain outstanding at this checkpoint. No release gate or GitHub action has been performed.

## 2026-12-21 · Phase 4 local feature gate passed

- `cd android && ./gradlew formatKotlin && bash verify.sh` passed after routing shared text to Playground without automatic inference and applying the saved theme to the floating review. The final Gradle run completed in 2m 8s, 510 tasks, 79 executed. Both FOSS and standard debug variants built. Detekt and ktlint reported no findings. All 28 Compose reports passed the stability gate. The UI suite now scopes the Android runner to each test, removing the unstable test-rule field.
- `python3 verify-tests.py` verified 45 passed test executions across 43 distinct tests, zero errors, failures or skips. Two app tests run in both distributions. Six Compose tests used Robolectric SDK 35 with native graphics, covering protected app controls, opt-in network mode, editing and saving a word, tone validation, pause, setup, Playground and a read-only translation on a wide screen. The blocked focus call measured 206 ms.
- The APK verifier confirmed both manifests, 20 native libraries per APK, six TTFs and license hashes. Both debug APKs verified under v2 with one signer and passed 16 KB alignment. Updated README with Android build, development install and privacy instructions.
- This gate covers the Android feature suite. No real device is attached. The separate release gate still requires device inference and memory tests, visual and accessibility evidence, startup and frame measurements, baseline profiles, a 1,000-rewrite soak, leak and strict-mode checks and signed R8 release verification. No production signing inputs were found. Neither this branch nor any APK was published.

## 2026-12-21 · Phase 5 restoration and first checks

Recovered private checkpoint 540f7fe with its original Git SHA, 16 generated Android native libraries and UniFFI sources. Byte comparison found no differences. The first R8 build had reported unreachable desktop AWT types retained by broad JNA keep rules. Narrowed them to preserve native entry points and callbacks and added a discard assertion on Native$AWT. The release build enables per-ABI and universal outputs and only reads signing inputs from the environment. No production signing inputs are configured.

Reconstructed the live Tiny model tests, the device runner and the 36-case Roborazzi suite that had been in scratch at the previous restart. These are in progress. This checkpoint contains no conclusion about R8, on-device inference or visual verification. The local ADB device list is empty. No publish actions.

## 2026-12-21 · Phase 5 packaging, instrumentation and visual references

- Both R8 release tasks completed in 5m 39s, 512 tasks. Initial unsigned output inspection passed for all six APKs. Each flavor contained 12 arm64-v8a, 8 x86_64 or 20 universal native libraries. Checked alignment, library byte hashes, DEX entry points, absence of desktop AWT references and all six font and OFL pairs. R8 eliminated Native$AWT. Gradle reported a deprecated null attribute lookup while generating an Android lint model. AndroidX dependency profiles alone do not meet the app profile gate.
- Built the self-instrumenting benchmark runner and compiled the FOSS benchmark application. Checked the runner package and instrumentation target in the generated manifest. Added device-only measurements, leak detection, StrictMode, access checks, JankStats, test data seeding and Python checks for the raw timing reports.
- The first screenshot capture showed the tone rail pushing translation content out of view on phones. Moved the result ahead of mode controls and increased the scrollable review height for large text. Captured 36 updated references with Roborazzi on SDK 35. The six translation visibility assertions and image size checks passed. Pixel comparison and the full local suite are pending.
- The initial instrumentation build could not resolve the Google accessibility framework and its Material dependency. Updated Google Maven filters and removed a forced GC from the soak so RSS is measured under natural collection. The device test suites have not run. ADB found no connected device. No APK or branch was published.

## 2026-12-21 · Phase 5 local verification, first integrated run

- Corrected the Maven filters. The device APK built with AndroidJUnitRunner targeting app.iris.android. The separate profile-collection build completed in 2m 57s with 505 tasks. Its manifest has the .benchmark suffix, shell profiling and the DUMP permission on the test-only setup activity. The self-instrumenting runner targets app.iris.benchmark.tests.
- The first integrated run of `bash android/verify.sh` passed in 1m 30s, 715 tasks. There were 54 JVM and Robolectric executions across 52 distinct tests with no skips, 44 Compose reports, 36 zero-difference Roborazzi comparisons, both debug APK checks, Detekt and ktlint. A stalled read returned in 206 ms. The worst of 1,000 overflow calls measured 8 ms with no writes. The focus stress suite rejected all 10,000 stale identities.
- Gradle reported empty unit test tasks for feature modules with only shared UI coverage. Added tests in Models and Panel, a guard against keyboard replacement of read-only text and a cancellation check before issuing editor operations. Added full-display tracing when Home is ready. The test inventory checker detected the newly declared cancellation case missing from the old XML. Rerun pending.
- Both release tasks completed again in 3m 25s, 512 tasks. All six unsigned packages passed structural inspection. This run preceded the latest keyboard, cancellation and full-display changes. Gradle still reports an attribute deprecation during release lint model generation.
- Actionlint 1.7.7 accepted the Android workflow locally. Tested rejection of a missing certificate and a tag mismatch. No package was staged. Eleven Python tests passed for measurement and profile report processing. Test data in those unit tests is isolated from real device output. No signing, GitHub job, push or publication.

## 2026-12-21 · Phase 5 instrumentation and recovery checks

- Assembled the R8-minified benchmark application and runner in 2m 9s, 492 tasks. Confirmed the compiled R8 mapping, separate test package, 20 native libraries and absence of the benchmark activity from the release manifest. Added verify-runners.py to check the signatures, instrumentation targets and test classes of both runners. Confirmed the debug signers are rejected even with matching pins and both dependency-only profile sets are rejected.
- The first rerun stopped when the Gradle daemon disappeared during a concurrent test and compilation. No result was credited to that run. Retrying the affected tests with one worker on a fresh daemon. The standalone Detekt check flagged two complex expressions. Separated cursor validity and the keyboard mode lookup. The same analysis passed without changing its configuration.
- Replayed the complete archive at 85c172c into a separate checkout. The commit SHA, Git tree and all 256 source and generated files matched. The GitHub connector confirmed push access and no remote feature branch. All operations on the remote have been read-only.

## 2026-12-21 · Phase 5 local checks passed, physical release gate open

Verified the implementation at 268890d. Only the verification documents changed after the run.

| Check | Measured result |
|---|---|
| Focused retry after the stopped daemon | One worker, fresh process, 1m 45s and 334 Gradle tasks. The text bridge suite, Models and Playground UI tests and FOSS instrumentation build passed. |
| Full Android check | `bash android/verify.sh` passed. Gradle took 1m 6s, 719 tasks, 20 executed and 699 up to date. No Kotlin compiler, ktlint, Detekt or empty test task findings. All 48 available Compose reports passed. |
| Test coverage | 60 JVM and Robolectric executions, 58 distinct tests. Two app cases run for both FOSS and standard. Zero failures, errors or skips. Declared test methods matched the XML reports. Eleven Python measurement and profile parser tests also passed. |
| UI regression | The Roborazzi verification task ran again. All 36 files matched their exact dimensions and all 36 comparisons reported zero pixel differences. ModelPickerTest passed 3 cases. PlaygroundTest passed both physical-key simulations including the read-only restriction. |
| Editor stress | All four FocusRaceTest cases passed, including an editor returning after cancellation with no write or cursor action. Frozen read 206 ms against a 250 ms maximum. All 10,000 changed identities rejected. With both workers blocked, 1,000 requests made no writes and the slowest took 20 ms. |
| Debug packaging | Each APK had 20 libraries, six original fonts and six matching OFL notices. Both passed permission, intent, v2 signature and 16 KiB alignment checks. Test-runner packages, signatures, targets and compiled classes matched the device scripts. |
| Release inspection | `./gradlew :app:assembleFossRelease :app:assembleStandardRelease --max-workers=2 --warning-mode all` succeeded in 3m 12s, 512 tasks. `python3 release_check.py --inspect --tag v1.0.0-android` verified six unsigned packages. Per distribution, ARM64 was 45,415,607 bytes with 12 libraries, x86_64 was 23,260,380 bytes with 8, and universal was 64,630,959 bytes with 20. The R8 maps include the full-display reporting path. Both distributions passed alignment, native byte, JNA, font, license and test-activity exclusion checks. |
| Workflow and delivery | Actionlint passed again. The release task reported the Android lint model's Gradle null-attribute deprecation and a Kotlin daemon session warning following the interrupted build. Final single-worker Android verification reported neither warning. There was no remote CI run. |

The Android build produced dependency profiles only. No device-generated Iris profile or release signature is attributed to these APKs. ADB listed zero devices, KVM is absent and none of the five production signing inputs was configured. The host and Robolectric results cannot establish on-device inference, idle and trim RSS behavior, the 1,000-rewrite soak, accessibility, leak counts, main-thread policy, frame timings or cold start performance. Run both physical-device scripts documented in README, verify the generated profiles, then rebuild and verify production signatures before distribution. No signed release, release checksums, remote branch, pull request, tag or GitHub release was created.
