#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
deps=${IRIS_DEPS:-$PWD/target/deps}
mkdir -p "$deps"
pin=$(sed -n 's/^LLAMA_COMMIT=//p' ../scripts/llama/PIN)
if [ ! -f "$deps/llama/CMakeLists.txt" ]; then
    git init -q "$deps/llama"
    git -C "$deps/llama" fetch --depth=1 https://github.com/ggml-org/llama.cpp.git "$pin"
    git -C "$deps/llama" checkout --detach FETCH_HEAD
fi
test "$(git -C "$deps/llama" rev-parse HEAD)" = "$pin"
for abi in "${@:-host}"; do
    dir="$PWD/target/llama/$abi"
    options=(-DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=ON -DLLAMA_BUILD_COMMON=OFF -DLLAMA_BUILD_APP=OFF -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_TOOLS=OFF -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_SERVER=OFF -DGGML_CCACHE=OFF -DGGML_OPENMP=OFF)
    if [[ "$abi" == host ]]; then
        options+=(-DGGML_NATIVE=ON)
    else
        options+=(-DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_shared -DGGML_NATIVE=OFF -DGGML_BACKEND_DL=ON -DGGML_LLAMAFILE=OFF)
        case "$abi" in
        x86_64) options+=(-DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_FMA=OFF -DGGML_F16C=OFF -DGGML_BMI2=OFF);;
        arm64-v8a)
            for name in SPIRV-Headers Vulkan-Headers; do
                test -d "$deps/$name" || git clone --depth=1 --branch vulkan-sdk-1.4.328.1 "https://github.com/KhronosGroup/$name.git" "$deps/$name"
            done
            cmake -G Ninja -S "$deps/SPIRV-Headers" -B "$deps/spv" -DCMAKE_INSTALL_PREFIX="$deps/headers" -DSPIRV_HEADERS_ENABLE_TESTS=OFF
            cmake --install "$deps/spv"
            cp -R "$deps/Vulkan-Headers/include/." "$deps/headers/include/"
            options+=(-DGGML_CPU_ALL_VARIANTS=ON -DGGML_CPU_KLEIDIAI=ON -DGGML_VULKAN=ON -DVulkan_GLSLC_EXECUTABLE="$ANDROID_NDK_HOME/shader-tools/linux-x86_64/glslc" -DVulkan_INCLUDE_DIR="$deps/headers/include" -DSPIRV-Headers_DIR="$deps/headers/share/cmake/SPIRV-Headers");;
        *) exit 2;;
        esac
    fi
    cmake -G Ninja -S "$deps/llama" -B "$dir" "${options[@]}"
    if [[ "$abi" == arm64-v8a ]]; then python3 kleidi-precision.py "$dir"; fi
    cmake --build "$dir" --target llama -j "${JOBS:-4}"
done
