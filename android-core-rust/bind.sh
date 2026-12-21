#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export LD_LIBRARY_PATH="$PWD/target/llama/host/bin:${LD_LIBRARY_PATH:-}"
cargo build --locked -p iris-uniffi --features cli
target/debug/iris-bindgen generate --library target/debug/libiris_uniffi.so --language kotlin --out-dir target/android/kotlin --no-format --config crates/iris-uniffi/uniffi.toml
