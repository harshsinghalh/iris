# Iris Android parity

Reference is imaxisXD/iris c7bd197cee89ae1315690ed8188262e576d2806c, also the base of harshsinghalh/iris. The desktop sources, MIT notice and font licenses remain authoritative. Run `bash parity-fixtures/regenerate.sh` from the root with Swift 6 and Python 3. An empty `git diff -- parity-fixtures` confirms reproducibility. The table distinguishes executable reference data from Android work.

| Source | Contract | Verification |
|---|---|---|
| Sources/IrisCore/Protector.swift | Escape literal decimal double braces first. Then fenced and inline code, Slack angle tokens, HTTP(S) except trailing punctuation, email, @handle, #channel, :shortcode:, longest whole glossary matches and optional ✓/✔/✅/§. Enclosing passes expand originals. Each visible one-based marker must return once. | parity-fixtures/main.swift and protector.json |
| Sources/IrisCore/WordDiff.swift and FixGuard.swift | Unicode words with medial apostrophes, whitespace runs, atomic markers and graphemes. Group deletes before inserts, absorb intervening spaces. Sum maximum words on either side of each edit. Heavy above 40% for six or more words. | diff.json including equality at 40% |
| Sources/IrisCore/Prompts.swift and LlamaChatTemplate.swift | Plain and hybrid Fix, marked sentences, Hindi translation with demonstration, Professional, Friendly, Shorter (concise), Clearer, Funny, custom tone. Only tones include style rules. Qwen closes thinking, Gemma uses model role. | prompts.json contains both complete wire strings and turns. templates.json holds the exact system text and mode instructions. |
| Sources/IrisCore/EditFix.swift and LlamaGenerationDriver.swift | Stop on vocab EOG or first ✓ for hybrid. Strict increasing § indices. Reconstruct omitted sentences. | Tests/Fixtures/chunker_vectors.json and parser_parity_vectors.json |
| gpui/src/flow.rs finish_quick_fix | Panel takeover aborts, clean stays, heavy, translated or read-only opens review. A known field must still hold the selection. Desktop unknown fallback expires at four seconds. Android requires positive focus proof. | catalog.py checks source branch order, quick.json enumerates combinations using Swift verdicts |
| Sources/IrisLlama/LlamaEngine.swift | Tiny Qwen 0.8B 471482240 bytes, Fast Qwen 2B 1212055424, Best Gemma E4B 4608623680, legacy Lighter Gemma E2B 2810565568. Use pinned sizes over approximate budgets. Only legacy uses plain Fix. | models.json pins repository, revision, file, protocol and SHA-256 |
| gpui/brain/Sources/IrisBrain/main.swift | One JSON per line. hello, configure, load, unload, delete, check, cancel, prewarm, selftest. check carries id, text, mode, retry, background, glossary, styleRules, looksForeign and partialIntervalMs. partial_delta uses a UTF-8 offset, stream or patch. finished returns mode, original, text, segments, translated, latencyMs, changedWords, keep and verdict. failed is terminal. | Android will use in-process bindings for state, events and cancellation. |
| gpui/src and Sources/Iris/Resources/Fonts | Desktop paper #FFFCF9, ink #2A1A16, plate #F086B0, pinkText #8E2453, 1 pt strike, 24% black 18 pt blur, 96 pt grain tile at 62%, lifted offset (0.8 + 0.5 active) × lift. | fonts.json checks six fonts plus notices. Android uses the specified mobile color and press values. |
| GPUI setup, review, Words, Tones, Apps, model and memory, shortcuts, updates | Three onboarding steps, floating and standalone reviews, selection guard, protected vocabulary, per-app defaults and exclusions, models, shortcuts and release channel | Android phase gates 2–5 pending |

## Rust implementation

All paths below are under android-core-rust/crates. Tests are colocated with the implementation unless specified.

| Mapping | Code | Evidence |
|---|---|---|
| All desktop masking passes plus u/ names, www, bare paths, emoji, per-term case | iris-protector/src/lib.rs | swift_masks, mobile_extensions, roundtrip |
| Word diff, changed words, per-hunk acceptance, learned revert | iris-diff/src/lib.rs | swift, selective |
| All reference prompts, policy and timing | iris-rewriter/src/lib.rs, src/edit.rs | src/tests.rs, edit::tests and GPUI language tests. Android estimates unknown tokens using Hindi-only word membership and a Spanish vocabulary. |
| Vault for words, learned terms, tones, style, apps, blocked, prefs and opt-in history | iris-storage/src/lib.rs | encrypted_reopen_wrong_key_and_history_policy, corruption_does_not_reset_store |
| Four model pins and disk, HTTP resume and integrity policy | iris-models/src/lib.rs | tiers_and_metadata, invalid_bytes_cannot_replace |
| Explicit private endpoint | iris-openai-local/src/lib.rs | opt_in |
| Local CPU and Vulkan, prefix caching and stream decoding | iris-inference/bridge.cpp and src/lib.rs | split_utf8. Live measurements pending. |

| Native boundary | Implementation in android-core-rust/crates/iris-uniffi/src/lib.rs | Verification |
|---|---|---|
| hello, configure, load, unload, delete | catalog, tones, recommend, Runtime.state, thermal, idle, load, unload and delete | external_data_is_fallible, unload_is_idempotent |
| check, cancel, prewarm, selftest | Runtime.check, cancel, prewarm, selftest and stats | examples/live.rs checks real Tiny through Runtime |
| partial_delta and terminal events | Listener.token and reset carry provisional UTF-8 updates. A complete Answer or typed IrisError terminates the request. | split_utf8 and live host test |
| Private state | Store.open, put and list | vault_crosses_binding_boundary |

## Android foundation

| Area | Implementation under android | Verification |
|---|---|---|
| FOSS and standard, Hilt, native loading | app/build.gradle, app/src/main/kotlin/app/iris/IrisApplication.kt, core/engine-bridge/build.gradle | verify-package.py checks both archives and compares the linked files, all fonts and license digests |
| Paper, Ink Dark, OLED, six type families | core/designsystem/src/main/kotlin/app/iris/designsystem/Paper.kt | PaperTest checks primary text contrast and pure black OLED |
| Grain, misregistration, press and bloom | Printing.kt and Stamps.kt in the same package | stabilityCheck inspects all Compose projects. Device motion and screenshots remain open. |
| ComponentCallbacks2, thermal observer, flow coalescing and idle unload | core/engine-bridge/src/main/kotlin/app/iris/enginebridge/DeviceMonitor.kt and IrisEngine.kt | DevicePolicyTest |
| Keystore-wrapped SQLCipher key | PrivateStore.kt in the engine bridge | Rust encryption tests and binding tests. Hardware key behavior requires device verification. |
| Pinned model downloads, foreground service controls and battery constraints | Models.kt and core/work/src/main/kotlin/app/iris/work/ModelWorker.kt, Transfers.kt | TransfersTest checks progress and per-model action isolation |

## Android system editing

| Path | Implementation under android | Verification |
|---|---|---|
| Iris Fix and Iris Tone selection actions, sharing | app SelectionActivity and core/textbridge Access. Only a PROCESS_TEXT request explicitly marked editable can return replacement text. | IncomingTest covers both flags, absent flag, shares, wrong types, blank and oversized text. verify-package.py checks the packaged manifests. |
| Optional input focus observer | app IrisAccessibilityService and core/overlay BridgeController. The service subscribes to focus and window changes. The handle checks field metadata. Text is requested on a gesture. | ShieldTest and FocusRaceTest exercise password variations, app exclusions, sensitive fields, stale focus and refreshed editor actions. |
| Bounded read and checked write | core/textbridge Deadline, FocusedField and Selection. A revision, package, window, node, resource ID, text and selection must match before replacement or undo. | FocusTest times a stalled call and checks individual mutations. FocusRaceTest interrupts an in-flight read and verifies the absence of actions. |
| Paste fallback | ClipboardLease scopes a sensitive, tagged clip to selected text only. If Android prevents access to the previous clip, fallback declines the paste. | ClipboardLeaseTest covers failed paste, cancellation, user copying during the lease and an unreadable clipboard. |
| Draggable flower, tone rail, guarded double-tap, instant undo | core/designsystem Petal and Review, core/overlay WindowHost, ReviewSession and BridgeController. Quick changes use the native Focus.android decision and a second live check. | PositionTest checks edge snapping and available bounds. Cross-OEM keyboard and gesture tests still require Android devices. |
| Quick Settings | app IrisTile opens Iris when idle and releases a loaded model. | verify-package.py checks the tile binding permission and the accessibility service binding. |

## Android writing and settings

| Feature | Implementation | Checks and limitations |
|---|---|---|
| Interactive review | core/designsystem Changes, Review and core/overlay Answer, ReviewSession. Changes can be toggled individually. The native selected text is checked against the visible choices before copy or replace. | AnswerTest uses all 20 desktop examples and rejects mismatched input. Auto-learn records single-word reversions only after a completed action. |
| Standalone editor and setup | feature/panel Writing, feature/onboarding Setup, feature/settings Home, app PlaygroundSession and MainActivity | Adaptive input and review, guided practice with protected mention and link, device menu and service status. Physical keyboard and folding tests pending. |
| Words and personal rules | feature/words, feature/tones, app Personalization | DictionaryTest covers exact-case UTF-8 round trips and invalid inputs. RulesTest covers editing and duplicate names. Import merges new entries and leaves existing terms unchanged. |
| App preferences | feature/apps, app Personalization, core/textbridge Shield | Uses the launcher package query plus locked and previously configured apps. No broad package visibility permission. ProfileTest checks label and package search. |
| Models and memory | feature/models, app ModelController, ModelImport, GpuCanary, core/engine-bridge CpuPolicy | Model download and RAM status, guarded GGUF import, 1 or 4 CPU threads, device-specific Vulkan check in a private process. Real GPUs and storage providers still need device tests. |
| Privacy | feature/settings Preferences and app Privacy | Explicit local IP opt-in applies only to standalone Playground. System integration uses the on-device writer. Airplane-mode test measures app UID traffic, including concurrent downloads, and checks a real model answer. |

Android feature verification uses `android/verify.sh` and `android/verify-tests.py`. NotebookTest runs six Compose cases under SDK 35 Robolectric. ImportTest checks malformed model headers and the numeric private-endpoint policy in both variants. CpuPolicyTest covers thermal and power preference interaction. SetupTest enforces the installed-model requirement before practice. These local checks are separate from the release measurement matrix.

## Android release verification

| Requirement | Implementation and evidence | Remaining work |
|---|---|---|
| Visual regression | VisualMatrixTest and verify-snapshots.py cover six screens in Paper, dark, OLED, Arabic RTL at 200%, 840 dp fold and 1280 dp desktop. Each of 36 pixel comparisons must report zero differences. | Local comparison passed. Physical display and TalkBack checks are separate. |
| Focus and privacy | FocusStressTest, PrivacyFlowTest and the Android node tests run under JUnit Platform with Jupiter and Vintage. Verify every declared test in the XML reports. | Passed all four Android node race cases, including cancellation during a blocked operation. Real OEM editor and IME behavior still needs device checks. |
| On-device inference and endurance | LiveModelTest, DeviceTraversalTest, device.sh and device_results.py require hash-verified Tiny, streaming, eviction, RSS reduction, reload, 1,000 rewrites, no descriptor growth, StrictMode, leaks and accessibility checks. | Both signed test runners built and passed package and entry-point checks. No physical-device results yet. |
| Profiles and latency | ProfileGenerator, PerformanceTest, benchmark.sh, collect_profiles.py and measure.py exercise cold launch, streaming and two lists with 1,000 seeded entries. Require TTID and full display below 350 ms, P95 below 6.5 ms, P99 below 8.33 ms and zero frozen frames. | Both the profile-collection and minified benchmark builds passed locally. Collect profiles and measure on a dedicated phone. |
| APK distribution | release_check.py verifies both flavors and three splits, including R8, original native bytes, assets, alignment, actual merged profiles, v2/v3 signatures and the certificate pin. android-ci-release.yml separates building, device checks, signing and publication. | All six unsigned packages passed local inspection. App profiles, signing and connector publication remain open. |
