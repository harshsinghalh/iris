use std::{env, path::PathBuf};
fn main() {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("../..")
        .canonicalize()
        .unwrap();
    let deps = env::var_os("IRIS_DEPS")
        .map(PathBuf::from)
        .unwrap_or_else(|| root.join("target/deps"));
    let path = deps.join("llama");
    let abi = match env::var("TARGET").unwrap().as_str() {
        "aarch64-linux-android" => "arm64-v8a",
        "x86_64-linux-android" => "x86_64",
        _ => "host",
    };
    let libs = root.join("target/llama").join(abi).join("bin");
    println!("cargo:rerun-if-changed=bridge.cpp");
    println!("cargo:rerun-if-env-changed=IRIS_DEPS");
    println!(
        "cargo:rerun-if-changed={}",
        root.join("../scripts/llama/PIN").display()
    );
    cc::Build::new()
        .cpp(true)
        .std("c++17")
        .warnings_into_errors(true)
        .include(path.join("include"))
        .include(path.join("ggml/include"))
        .file("bridge.cpp")
        .compile("iris_bridge");
    println!("cargo:rustc-link-search=native={}", libs.display());
    for lib in ["llama", "ggml", "ggml-base"] {
        println!("cargo:rustc-link-lib=dylib={lib}");
    }
}
