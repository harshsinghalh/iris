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
