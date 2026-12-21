#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
source tooling.env
export CARGO_TARGET_DIR=${IRIS_CROSS_DIR:-$PWD/target/ndk}
out="$PWD/target/android/jniLibs"
cargo ndk -P 28 --link-libcxx-shared -t arm64-v8a -t x86_64 -o "$out" build --release --locked -p iris-uniffi
for abi in arm64-v8a x86_64; do
  src="target/llama/$abi/bin"
  dest="$out/$abi"
  cp -L "$src"/{libllama,libggml,libggml-base}.so "$dest/"
  if [[ $abi == arm64-v8a ]]; then
    triple=aarch64-linux-android
    cp "$src"/libggml-cpu-android_armv8*.so "$src/libggml-vulkan.so" "$dest/"
  else
    triple=x86_64-linux-android
    cp "$src/libggml-cpu.so" "$dest/"
  fi
  cp "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/$triple/libc++_shared.so" "$dest/"
  llvm-strip --strip-unneeded "$dest"/*.so
  for so in "$dest"/*.so; do
    llvm-readelf -l "$so" | awk '$1=="LOAD" && ($NF=="0x1000" || $NF=="0x2000"){exit 1}'
    while read -r dep; do
      case "$dep" in libc.so|liblog.so|libm.so|libdl.so|libandroid.so|libvulkan.so|libz.so) continue;; esac
      test -f "$dest/$dep" || { echo "Missing $dep for $so"; exit 1; }
    done < <(llvm-readelf -d "$so" | sed -n 's/.*Shared library: \[\(.*\)\]/\1/p')
  done
done
