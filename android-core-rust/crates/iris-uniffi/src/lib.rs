//! In-process counterpart to the desktop helper. No network listener or subprocess.
use iris_inference::{Engine, Request as Inference};
use iris_models as models;
use iris_rewriter::{self as rewrite, Task};
use iris_storage::Vault;
use serde_json::json;
use std::{
    path::{Path, PathBuf},
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, AtomicU32, Ordering},
    },
    time::{Duration, Instant},
};
uniffi::setup_scaffolding!();
#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum IrisError {
    #[error("invalid request")]
    Invalid,
    #[error("model is not loaded")]
    Offline,
    #[error("private storage unavailable")]
    Storage,
    #[error("model integrity check failed")]
    Integrity,
    #[error("insufficient free disk space")]
    NoSpace,
    #[error("download interrupted")]
    Download,
    #[error("paused")]
    Paused,
    #[error("request stopped")]
    Cancelled,
    #[error("model could not complete this rewrite")]
    Inference,
    #[error("protected content changed, original preserved")]
    Protected,
    #[error("explicit private endpoint required")]
    Address,
}
type Result<T> = std::result::Result<T, IrisError>;
impl From<models::Error> for IrisError {
    fn from(e: models::Error) -> Self {
        use models::Error::*;
        match e {
            Space => Self::NoSpace,
            Paused => Self::Paused,
            Cancelled => Self::Cancelled,
            Integrity => Self::Integrity,
            Disk(_) => Self::Storage,
            _ => Self::Download,
        }
    }
}
impl From<rewrite::Error> for IrisError {
    fn from(e: rewrite::Error) -> Self {
        match e {
            rewrite::Error::Invalid => Self::Invalid,
            rewrite::Error::Refused => Self::Protected,
            rewrite::Error::Stopped => Self::Cancelled,
            rewrite::Error::Inference => Self::Inference,
        }
    }
}
#[derive(uniffi::Record)]
pub struct LocalEndpoint {
    pub enabled: bool,
    pub url: String,
    pub model: String,
}
#[derive(uniffi::Record)]
pub struct Stats {
    pub id: String,
    pub gpu: bool,
    pub tokens: u32,
    pub reused: bool,
    pub first_ms: u64,
    pub elapsed_ms: u64,
}
#[uniffi::export(callback_interface)]
pub trait Listener: Send + Sync {
    fn token(&self, delta: String);
    fn reset(&self);
}
#[uniffi::export(callback_interface)]
pub trait Progress: Send + Sync {
    fn update(&self, received: u64, total: u64) -> u8;
}
#[uniffi::export]
pub fn download(dir: String, id: String, progress: Box<dyn Progress>) -> Result<String> {
    let path =
        models::find(&id)?.download(Path::new(&dir), |n, total| progress.update(n, total))?;
    Ok(path.to_string_lossy().into_owned())
}
#[uniffi::export]
pub fn catalog() -> String {
    include_str!("../../../../parity-fixtures/models.json").to_owned()
}
#[uniffi::export]
pub fn tones() -> String {
    json!(rewrite::TEMPLATES.tones).to_string()
}
#[uniffi::export]
pub fn recommend(ram: u64) -> String {
    models::recommend(ram).to_string()
}
#[uniffi::export]
pub fn quick(input: String, mode: String) -> Result<String> {
    let focus: rewrite::Focus = serde_json::from_str(&input).map_err(|_| IrisError::Invalid)?;
    Ok(focus.android(&mode).into())
}
#[uniffi::export]
pub fn apply_hunks(input: String, rejected: Vec<u32>) -> Result<String> {
    let answer: rewrite::Answer = serde_json::from_str(&input).map_err(|_| IrisError::Invalid)?;
    let v = answer.verdict;
    let learned = rejected
        .iter()
        .filter_map(|&i| v.learned(i))
        .collect::<Vec<_>>();
    Ok(json!({"text":v.select(&rejected),"learn":learned}).to_string())
}
#[derive(uniffi::Object)]
pub struct Store(Mutex<Vault>);
#[uniffi::export]
impl Store {
    #[uniffi::constructor]
    pub fn open(path: String, mut key: Vec<u8>) -> Result<Arc<Self>> {
        let vault = Vault::open(Path::new(&path), &key);
        key.fill(0);
        Ok(Arc::new(Self(Mutex::new(
            vault.map_err(|_| IrisError::Storage)?,
        ))))
    }
    pub fn put(&self, scope: String, name: String, value: Option<String>) -> Result<()> {
        self.0
            .lock()
            .map_err(|_| IrisError::Storage)?
            .write(&scope, &name, value.as_deref())
            .map_err(|_| IrisError::Storage)
    }
    pub fn list(&self, scope: String) -> Result<String> {
        let entries = self
            .0
            .lock()
            .map_err(|_| IrisError::Storage)?
            .list(&scope)
            .map_err(|_| IrisError::Storage)?;
        Ok(json!(entries).to_string())
    }
}
struct Loaded {
    engine: Engine,
    id: String,
    path: PathBuf,
    tier: i32,
    gemma: bool,
    context: u32,
}
#[derive(uniffi::Object)]
pub struct Runtime {
    session: Mutex<Option<Loaded>>,
    cancel: AtomicBool,
    threads: AtomicU32,
    last: Mutex<Option<Stats>>,
}
fn tier(id: &str) -> i32 {
    match id {
        "tiny" => 1,
        "fast" => 2,
        "best" => 3,
        _ => 0,
    }
}
#[uniffi::export]
impl Runtime {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> {
        Arc::new(Self {
            session: Mutex::new(None),
            cancel: AtomicBool::new(false),
            threads: AtomicU32::new(4),
            last: Mutex::new(None),
        })
    }
    pub fn cancel(&self) {
        self.cancel.store(true, Ordering::SeqCst)
    }
    pub fn thermal(&self, severe: bool) {
        self.threads
            .store(if severe { 1 } else { 4 }, Ordering::SeqCst)
    }
    pub fn unload(&self) {
        self.cancel();
        if let Ok(mut session) = self.session.lock() {
            *session = None
        }
    }
    pub fn idle(&self, minutes: u32) -> bool {
        if let Ok(mut session) = self.session.try_lock()
            && session
                .as_ref()
                .is_some_and(|s| s.engine.expired(Instant::now(), minutes))
        {
            *session = None;
            return true;
        }
        false
    }
    pub fn state(&self) -> String {
        match self.session.try_lock() {
            Ok(session) => session.as_ref().map(|s| s.id.clone()).unwrap_or_default(),
            Err(_) => "busy".into(),
        }
    }
    pub fn stats(&self) -> Option<Stats> {
        self.last.lock().ok()?.take()
    }
    pub fn load(&self, path: String, id: String, context: u32, vulkan: bool) -> Result<bool> {
        let path = PathBuf::from(path);
        let mut guard = self.session.lock().map_err(|_| IrisError::Inference)?;
        let gemma = match id.as_str() {
            "custom-gemma" | "custom-qwen" => {
                models::digest(&path)?;
                id == "custom-gemma"
            }
            _ => {
                let m = models::find(&id)?;
                m.verify(&path)?;
                m.gemma
            }
        };
        *guard = None;
        let engine = Engine::load(&path, context, self.threads.load(Ordering::Relaxed), vulkan)
            .map_err(|_| IrisError::Inference)?;
        let gpu = engine.gpu;
        *guard = Some(Loaded {
            engine,
            tier: tier(&id),
            id,
            path,
            gemma,
            context,
        });
        Ok(gpu)
    }
    pub fn check(
        &self,
        request: String,
        endpoint: Option<LocalEndpoint>,
        listener: Box<dyn Listener>,
    ) -> Result<String> {
        let r: rewrite::Request = serde_json::from_str(&request).map_err(|_| IrisError::Invalid)?;
        let mut guard = self.session.try_lock().map_err(|_| IrisError::Inference)?;
        self.cancel.store(false, Ordering::SeqCst);
        if let Some(dest) = endpoint {
            iris_openai_local::validate(dest.enabled, &dest.url).map_err(|_| IrisError::Address)?;
            let a = rewrite::rewrite(&r, false, |p| {
                let response = iris_openai_local::generate(
                    dest.enabled,
                    &dest.url,
                    &dest.model,
                    &p.turns,
                    p.limit,
                    p.deadline.saturating_duration_since(Instant::now()),
                )
                .map_err(|_| rewrite::Error::Inference)?;
                if self.cancel.load(Ordering::Acquire) {
                    return Err(rewrite::Error::Stopped);
                }
                listener.token(response.clone());
                Ok(response)
            })?;
            return Ok(json!(a).to_string());
        }
        let loaded = guard.as_mut().ok_or(IrisError::Offline)?;
        let start = Instant::now();
        let answer = rewrite::rewrite(&r, loaded.tier != 0, |plan| {
            let (prompt, prefix) = rewrite::render(&plan.turns, loaded.gemma);
            let mut first = None;
            let mut emit = |s: &str| {
                first.get_or_insert(start.elapsed().as_millis() as u64);
                listener.token(s.into())
            };
            if plan.retry {
                listener.reset()
            }
            let threads = self.threads.load(Ordering::Relaxed);
            let tier = if matches!(plan.task, Task::Edit | Task::Marked) {
                loaded.tier
            } else {
                0
            };
            let req = || Inference {
                prompt: &prompt,
                prefix: &prefix,
                limit: plan.limit,
                threads,
                tier,
                marked: plan.task == Task::Marked,
                retry: plan.retry,
                deadline: plan.deadline,
                cancel: &self.cancel,
            };
            let mut generation = loaded.engine.generate(req(), &mut emit);
            if matches!(generation, Err(iris_inference::Error::Decode)) && loaded.engine.gpu {
                listener.reset();
                loaded.engine = Engine::load(&loaded.path, loaded.context, threads, false)
                    .map_err(|_| rewrite::Error::Inference)?;
                generation = loaded.engine.generate(req(), &mut emit);
            }
            let g = generation.map_err(|err| match err {
                iris_inference::Error::Cancelled => rewrite::Error::Stopped,
                _ => rewrite::Error::Inference,
            })?;
            *self.last.lock().map_err(|_| rewrite::Error::Inference)? = Some(Stats {
                id: loaded.id.clone(),
                gpu: loaded.engine.gpu,
                tokens: g.tokens,
                reused: g.cache_hit,
                first_ms: first.unwrap_or(0),
                elapsed_ms: start.elapsed().as_millis() as u64,
            });
            Ok(g.text)
        })?;
        if self.cancel.load(Ordering::Acquire) {
            return Err(IrisError::Cancelled);
        }
        Ok(json!(answer).to_string())
    }
    pub fn delete(&self, dir: String, id: String) -> Result<()> {
        let model = models::find(&id)?;
        self.cancel();
        let path = PathBuf::from(dir).join(&model.file);
        let mut guard = self.session.lock().map_err(|_| IrisError::Inference)?;
        if guard.as_ref().is_some_and(|s| s.path == path) {
            *guard = None
        }
        for file in [&path, &path.with_extension("gguf.part")] {
            if let Err(e) = std::fs::remove_file(file)
                && e.kind() != std::io::ErrorKind::NotFound
            {
                return Err(IrisError::Storage);
            }
        }
        Ok(())
    }
    pub fn selftest(&self, listener: Box<dyn Listener>) -> Result<bool> {
        let text = "She go to school every day with @Iris.";
        let answer = self.check(
            json!({"text":text,"mode":"fix"}).to_string(),
            None,
            listener,
        )?;
        let answer: rewrite::Answer =
            serde_json::from_str(&answer).map_err(|_| IrisError::Inference)?;
        Ok(answer.verdict.text == "She goes to school every day with @Iris.")
    }
    pub fn prewarm(&self, mode: String, styles: Vec<String>) -> Result<()> {
        let mut guard = self.session.lock().map_err(|_| IrisError::Inference)?;
        let session = guard.as_mut().ok_or(IrisError::Offline)?;
        let tone = rewrite::TEMPLATES.tones.iter().find(|m| m.id == mode);
        let task = if tone.is_some() {
            Task::Tone
        } else if session.tier != 0 {
            Task::Edit
        } else {
            Task::Plain
        };
        let turns = rewrite::turns("", task, tone, &styles);
        let (prompt, prefix) = rewrite::render(&turns, session.gemma);
        self.cancel.store(false, Ordering::SeqCst);
        session
            .engine
            .warm(
                &prompt,
                &prefix,
                Instant::now() + Duration::from_secs(30),
                &self.cancel,
            )
            .map_err(|_| IrisError::Inference)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn external_data_is_fallible() {
        assert!(quick("{}".into(), "fix".into()).is_err());
        assert!(apply_hunks("null".into(), vec![1]).is_err());
        assert!(Runtime::new().delete(".".into(), "../bad".into()).is_err());
        assert!(Store::open("never-created".into(), vec![]).is_err());
    }
    #[test]
    fn unload_is_idempotent() {
        let r = Runtime::new();
        r.cancel();
        r.unload();
        r.unload();
        r.thermal(true);
        assert_eq!(r.threads.load(Ordering::Relaxed), 1);
        assert!(!r.idle(5));
        assert_eq!(r.state(), "");
        assert!(matches!(
            r.prewarm("fix".into(), vec![]),
            Err(IrisError::Offline)
        ));
    }
    #[test]
    fn vault_crosses_binding_boundary() {
        let dir = tempfile::tempdir().unwrap();
        let store = Store::open(
            dir.path().join("vault.db").to_string_lossy().to_string(),
            vec![18; 32],
        )
        .unwrap();
        store
            .put(
                "style".into(),
                "one".into(),
                Some("keep my lowercase".into()),
            )
            .unwrap();
        assert_eq!(
            store.list("style".into()).unwrap(),
            r#"[["one","keep my lowercase"]]"#
        );
    }
}
