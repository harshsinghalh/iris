//! Run with a real, hash-checked Tiny GGUF. Emits aggregate metrics, never drafts.
use iris_uniffi::{Listener, Runtime};
use serde_json::{Value, json};
use std::{
    sync::{Arc, Mutex},
    time::Instant,
};
struct Capture(Arc<Mutex<String>>);
impl Listener for Capture {
    fn token(&self, s: String) {
        self.0.lock().unwrap().push_str(&s);
    }
    fn reset(&self) {
        self.0.lock().unwrap().clear()
    }
}
fn main() {
    let path = std::env::args().nth(1).expect("path to Tiny GGUF");
    let rt = Runtime::new();
    let start = Instant::now();
    rt.load(path, "tiny".into(), 2048, false).unwrap();
    println!("verify and mmap {} ms", start.elapsed().as_millis());
    rt.prewarm("fix".into(), vec![]).unwrap();
    for (input, expected) in [
        (
            "She go to school every day with @Iris.",
            "She goes to school every day with @Iris.",
        ),
        ("This sentence is correct.", "This sentence is correct."),
    ] {
        let capture = Arc::new(Mutex::new(String::new()));
        let result = rt
            .check(
                json!({"text":input,"mode":"fix"}).to_string(),
                None,
                Box::new(Capture(capture.clone())),
            )
            .unwrap();
        let stats = rt.stats().unwrap();
        let value: Value = serde_json::from_str(&result).unwrap();
        println!(
            "{} tokens, first {} ms, total {} ms, {:.2} tokens/s including prompt, cached {}",
            stats.tokens,
            stats.first_ms,
            stats.elapsed_ms,
            (stats.tokens as f64 * 1000.) / stats.elapsed_ms.max(1) as f64,
            stats.reused
        );
        assert!(stats.reused);
        assert!(!capture.lock().unwrap().is_empty());
        assert_eq!(value["verdict"]["text"], expected);
    }
    rt.unload();
    assert!(rt.state().is_empty());
}
