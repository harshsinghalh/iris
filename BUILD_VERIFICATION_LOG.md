# Android verification record

## 2026-12-20 · Reference audit

- Fork and upstream base c7bd197cee89ae1315690ed8188262e576d2806c. No push or published APK. The earlier temporary build tree was lost. This record describes the regenerated branch only.
- Inspected GPUI, the Swift helper, IrisCore, IrisLlama, the font resources and scripts/llama/PIN. Checked model revisions against Hugging Face metadata. Tiny SHA-256 was independently verified on the downloaded 471482240-byte GGUF.
- Ran `bash parity-fixtures/regenerate.sh && git diff --exit-code -- parity-fixtures` after staging the oracles. Swift 6.1.2 with warnings as errors and Python 3. Passed 34 round trips, 231 deliberate refusals, 20 diffs, 16 prompt variants in two formats, 288 decision rows, four model entries and twelve font/license digests. Zero differing files. Phase 0 passed.
- Native, device, Compose and release measurements are pending. Never treat host timings as Android benchmarks.
