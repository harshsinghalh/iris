//! The owning Rust value provides exclusive access to a single llama context.
#![deny(unsafe_op_in_unsafe_fn)]
use std::{
    ffi::{CString, c_char, c_void},
    panic::{AssertUnwindSafe, catch_unwind},
    path::Path,
    ptr::NonNull,
    sync::atomic::{AtomicBool, Ordering},
    time::{Duration, Instant},
};
unsafe extern "C" {
    fn iris_load(path: *const c_char, ctx: i32, threads: i32, gpu: bool) -> *mut c_void;
    fn iris_free(e: *mut c_void);
    fn iris_run(
        e: *mut c_void,
        prompt: *const c_char,
        prefix: *const c_char,
        max: i32,
        threads: i32,
        tier: i32,
        marked: bool,
        retry: bool,
        abort: extern "C" fn(*mut c_void) -> bool,
        stop: *mut c_void,
        emit: extern "C" fn(*mut c_void, *const u8, i32) -> bool,
        user: *mut c_void,
        hit: *mut bool,
    ) -> i32;
}
#[derive(Debug, thiserror::Error)]
pub enum Error {
    #[error("model cannot be opened")]
    Load,
    #[error("invalid model input")]
    Input,
    #[error("inference deadline exceeded or cancelled")]
    Cancelled,
    #[error("inference failed or incomplete response")]
    Decode,
}
struct Stop<'a> {
    cancel: &'a AtomicBool,
    deadline: Instant,
}
extern "C" fn abort(p: *mut c_void) -> bool {
    // SAFETY: stop is immutable and lives until all decode workers have returned.
    let s = unsafe { &*p.cast::<Stop<'_>>() };
    s.cancel.load(Ordering::Relaxed) || Instant::now() >= s.deadline
}
struct Stream<'a> {
    pending: Vec<u8>,
    complete: String,
    notify: &'a mut dyn FnMut(&str),
}
extern "C" fn emit(p: *mut c_void, bytes: *const u8, n: i32) -> bool {
    catch_unwind(AssertUnwindSafe(|| {
        // SAFETY: iris_run calls emit serially with a stack-backed buffer of n bytes.
        let st = unsafe { &mut *p.cast::<Stream<'_>>() };
        st.pending
            .extend_from_slice(unsafe { std::slice::from_raw_parts(bytes, n as usize) });
        match std::str::from_utf8(&st.pending) {
            Ok(s) => {
                st.complete.push_str(s);
                (st.notify)(s);
                st.pending.clear();
                true
            }
            Err(e) => e.error_len().is_none() && st.pending.len() < 16384,
        }
    }))
    .unwrap_or(false)
}
pub struct Engine {
    ptr: NonNull<c_void>,
    pub gpu: bool,
    pub last: Instant,
}
/// SAFETY: exclusive ownership, no shared access. Callbacks never outlive generate.
unsafe impl Send for Engine {}
impl Drop for Engine {
    fn drop(&mut self) {
        unsafe { iris_free(self.ptr.as_ptr()) }
    }
}
pub struct Request<'a> {
    pub prompt: &'a str,
    pub prefix: &'a str,
    pub limit: u32,
    pub tier: i32,
    pub marked: bool,
    pub retry: bool,
    pub threads: u32,
    pub deadline: Instant,
    pub cancel: &'a AtomicBool,
}
pub struct Generation {
    pub text: String,
    pub tokens: u32,
    pub cache_hit: bool,
}
impl Engine {
    pub fn load(path: &Path, context: u32, threads: u32, gpu: bool) -> Result<Self, Error> {
        let path = CString::new(path.as_os_str().as_encoded_bytes()).map_err(|_| Error::Input)?;
        for attempt in [true, false].into_iter().filter(|flag| !*flag || gpu) {
            let raw = unsafe {
                iris_load(
                    path.as_ptr(),
                    context.clamp(512, 8192) as i32,
                    threads.clamp(1, 8) as i32,
                    attempt,
                )
            };
            if let Some(ptr) = NonNull::new(raw) {
                return Ok(Self {
                    ptr,
                    gpu: attempt,
                    last: Instant::now(),
                });
            }
        }
        Err(Error::Load)
    }
    pub fn generate(
        &mut self,
        req: Request<'_>,
        notify: &mut dyn FnMut(&str),
    ) -> Result<Generation, Error> {
        let prompt = CString::new(req.prompt).map_err(|_| Error::Input)?;
        let prefix = CString::new(req.prefix).map_err(|_| Error::Input)?;
        let mut stop = Stop {
            cancel: req.cancel,
            deadline: req.deadline,
        };
        let mut stream = Stream {
            pending: vec![],
            complete: String::new(),
            notify,
        };
        let mut hit = false;
        // SAFETY: all borrowed pointers live through synchronous iris_run and callbacks.
        let n = unsafe {
            iris_run(
                self.ptr.as_ptr(),
                prompt.as_ptr(),
                prefix.as_ptr(),
                req.limit.min(4096) as i32,
                req.threads.clamp(1, 8) as i32,
                req.tier,
                req.marked,
                req.retry,
                abort,
                (&raw mut stop).cast(),
                emit,
                (&raw mut stream).cast(),
                &mut hit,
            )
        };
        self.last = Instant::now();
        if n == -2 || abort((&raw mut stop).cast()) {
            return Err(Error::Cancelled);
        }
        if n <= 0 || !stream.pending.is_empty() {
            return Err(Error::Decode);
        }
        Ok(Generation {
            text: stream.complete,
            tokens: n as u32,
            cache_hit: hit,
        })
    }
    pub fn expired(&self, now: Instant, minutes: u32) -> bool {
        now.saturating_duration_since(self.last)
            >= Duration::from_secs(60 * u64::from(minutes.clamp(5, 240)))
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn split_utf8() {
        let mut out = String::new();
        let mut add = |delta: &str| out.push_str(delta);
        let mut st = Stream {
            pending: vec![],
            complete: String::new(),
            notify: &mut add,
        };
        for byte in "✓👩🏽‍💻नमस्ते".as_bytes() {
            assert!(emit((&raw mut st).cast(), byte, 1));
        }
        assert_eq!(out, "✓👩🏽‍💻नमस्ते");
    }
}
unsafe extern "C" {
    fn iris_warm(
        ptr: *mut c_void,
        prompt: *const c_char,
        prefix: *const c_char,
        abort: extern "C" fn(*mut c_void) -> bool,
        stop: *mut c_void,
    ) -> bool;
}
impl Engine {
    pub fn warm(
        &mut self,
        prompt: &str,
        prefix: &str,
        deadline: Instant,
        cancel: &AtomicBool,
    ) -> Result<(), Error> {
        let prompt = CString::new(prompt).map_err(|_| Error::Input)?;
        let prefix = CString::new(prefix).map_err(|_| Error::Input)?;
        let mut stop = Stop { cancel, deadline };
        let ok = unsafe {
            iris_warm(
                self.ptr.as_ptr(),
                prompt.as_ptr(),
                prefix.as_ptr(),
                abort,
                (&raw mut stop).cast(),
            )
        };
        if ok {
            self.last = Instant::now();
            Ok(())
        } else {
            Err(Error::Decode)
        }
    }
}
