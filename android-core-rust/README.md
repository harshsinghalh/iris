# Iris native Android engine

The eight crates share the desktop reference fixtures. Keep this directory in the Iris monorepo. The rewriter uses the desktop language classifier directly. The system prompts and catalog come from the audited JSON under parity-fixtures. Updating these files changes the engine.

## Linux build

Use Rust 1.91.1 with Clippy and rustfmt, cargo-ndk 4.1.2, a C++17 compiler, Perl, Make, Python 3, Ninja, CMake 3.31 and Android NDK r29. Set ANDROID_NDK_HOME to the NDK directory. The first build fetches the pinned llama.cpp commit, the Khronos headers, KleidiAI and the locked Cargo dependencies. Keep several GB of free disk space. Do not use a system-wide OpenSSL for the Android build.

```sh
cd android-core-rust
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
./build-llama.sh host arm64-v8a x86_64
./verify.sh
./android.sh
```

The output directories are target/android/kotlin and target/android/jniLibs. Gradle uses those directories directly. The build rejects missing native dependencies and 4 KiB or 8 KiB load alignment. The Vulkan backend is an optional dynamically loaded ARM library. Initial GPU load failure retries CPU. Decode failure triggers a fresh CPU context. The baseline ARM library requires no dot-product or i8mm extension. The other three libraries load based on hardware flags. Keep the llama.cpp and KleidiAI notices with any distribution.

## Live host verification

The example needs the Tiny model listed in parity-fixtures/models.json. It verifies the entire file before mapping it, warms the system prefix and checks the returned edits through the same interface as Android. Model weights are separate downloads.

```sh
export LD_LIBRARY_PATH="$PWD/target/llama/host/bin:${LD_LIBRARY_PATH:-}"
cargo run --locked -p iris-uniffi --example live --features cli -- /path/to/tiny.gguf
```

## Data handling

An untrusted generation is never a commit. Only a completed answer that has passed decoding, restoration and edit checks can reach the selection guard. Never insert a streaming delta. Use the Android focus check immediately before a write even if the engine recommended replacement. The history table is disabled by default. The vault takes a 32-byte key that the caller protects with Android Keystore. Only the explicit LAN route accepts draft text over a network, with numeric private or loopback addresses. Plain HTTP on a LAN is unencrypted.
