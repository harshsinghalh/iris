//! Downloads never include a draft. Verify before a same-directory atomic rename.
use reqwest::{
    StatusCode,
    blocking::Client,
    header::{CONTENT_RANGE, RANGE},
};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::{
    fs::{self, File, OpenOptions},
    io::{Read, Write},
    path::{Path, PathBuf},
    sync::LazyLock,
    time::Duration,
};
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Model {
    pub id: String,
    pub revision: String,
    pub repo: String,
    pub file: String,
    pub size: u64,
    pub sha256: String,
    pub gemma: bool,
    pub hybrid: bool,
}
pub static CATALOG: LazyLock<Vec<Model>> = LazyLock::new(|| {
    serde_json::from_str(include_str!("../../../../parity-fixtures/models.json")).unwrap()
});
pub fn recommend(ram: u64) -> &'static str {
    match ram {
        11_000_000_000.. => "best",
        7_000_000_000.. => "fast",
        _ => "tiny",
    }
}
#[derive(Debug, thiserror::Error)]
pub enum Error {
    #[error("integrity check failed")]
    Integrity,
    #[error("storage unavailable")]
    Disk(#[from] std::io::Error),
    #[error("insufficient available space")]
    Space,
    #[error("download interrupted")]
    Http(#[from] reqwest::Error),
    #[error("download paused")]
    Paused,
    #[error("download cancelled")]
    Cancelled,
    #[error("server returned an invalid range")]
    Range,
}
type Result<T> = std::result::Result<T, Error>;
pub fn find(id: &str) -> Result<&'static Model> {
    CATALOG.iter().find(|m| m.id == id).ok_or(Error::Integrity)
}
pub fn digest(path: &Path) -> Result<String> {
    let mut file = File::open(path)?;
    let mut header = [0; 24];
    file.read_exact(&mut header)?;
    if &header[..4] != b"GGUF"
        || !matches!(u32::from_le_bytes(header[4..8].try_into().unwrap()), 2 | 3)
        || header[8..16] == [0; 8]
        || header[16..24] == [0; 8]
    {
        return Err(Error::Integrity);
    }
    let mut h = Sha256::new();
    h.update(header);
    let mut buf = vec![0; 262144];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n])
    }
    Ok(format!("{:x}", h.finalize()))
}
impl Model {
    pub fn verify(&self, path: &Path) -> Result<()> {
        if fs::metadata(path)?.len() != self.size || digest(path)? != self.sha256 {
            Err(Error::Integrity)
        } else {
            Ok(())
        }
    }
    fn publish(&self, tmp: &Path, path: &Path) -> Result<()> {
        if let Err(e) = self.verify(tmp) {
            fs::remove_file(tmp)?;
            return Err(e);
        }
        File::open(tmp)?.sync_all()?;
        fs::rename(tmp, path)?;
        if let Some(dir) = path.parent() {
            File::open(dir)?.sync_all()?
        }
        Ok(())
    }
    pub fn download(
        &self,
        dir: &Path,
        mut progress: impl FnMut(u64, u64) -> u8,
    ) -> Result<PathBuf> {
        fs::create_dir_all(dir)?;
        let path = dir.join(&self.file);
        let tmp = path.with_extension("gguf.part");
        let lock = OpenOptions::new()
            .create(true)
            .truncate(false)
            .write(true)
            .open(path.with_extension("lock"))?;
        fs2::FileExt::try_lock_exclusive(&lock)?;
        if path.exists() && self.verify(&path).is_ok() {
            return Ok(path);
        }
        let mut offset = fs::metadata(&tmp).map(|m| m.len()).unwrap_or(0);
        if offset > self.size {
            fs::remove_file(&tmp)?;
            offset = 0
        }
        if offset == self.size {
            self.publish(&tmp, &path)?;
            return Ok(path);
        }
        if fs2::available_space(dir)? < self.size - offset + 64 * 1024 * 1024 {
            return Err(Error::Space);
        }
        let url = format!(
            "https://huggingface.co/{}/resolve/{}/{}",
            self.repo, self.revision, self.file
        );
        let client = Client::builder()
            .https_only(true)
            .connect_timeout(Duration::from_secs(20))
            .timeout(Duration::from_secs(7200))
            .build()?;
        let mut req = client.get(url);
        if offset > 0 {
            req = req.header(RANGE, format!("bytes={offset}-"))
        }
        let mut reply = req.send()?.error_for_status()?;
        let mut file = match reply.status() {
            StatusCode::PARTIAL_CONTENT => {
                let range = format!("bytes {offset}-{}/{}", self.size - 1, self.size);
                if reply
                    .headers()
                    .get(CONTENT_RANGE)
                    .and_then(|v| v.to_str().ok())
                    != Some(&range)
                {
                    return Err(Error::Range);
                }
                OpenOptions::new().create(true).append(true).open(&tmp)?
            }
            StatusCode::OK => {
                offset = 0;
                File::create(&tmp)?
            }
            _ => return Err(Error::Range),
        };
        let mut buf = vec![0; 262144];
        loop {
            match progress(offset, self.size) {
                1 => {
                    file.sync_all()?;
                    return Err(Error::Paused);
                }
                2 => {
                    fs::remove_file(tmp)?;
                    return Err(Error::Cancelled);
                }
                _ => {}
            }
            let n = reply.read(&mut buf)?;
            if n == 0 {
                break;
            }
            offset += n as u64;
            if offset > self.size {
                fs::remove_file(tmp)?;
                return Err(Error::Integrity);
            }
            file.write_all(&buf[..n])?;
        }
        file.sync_all()?;
        drop(file);
        if offset != self.size {
            return Err(Error::Range);
        }
        self.publish(&tmp, &path)?;
        Ok(path)
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn tiers_and_metadata() {
        assert_eq!(recommend(6_000_000_000), "tiny");
        assert_eq!(recommend(8_000_000_000), "fast");
        assert_eq!(recommend(12_000_000_000), "best");
        for model in CATALOG.iter() {
            assert_eq!(model.sha256.len(), 64);
            assert_eq!(model.revision.len(), 40);
            assert!(model.file.ends_with(".gguf"));
        }
    }
    #[test]
    fn invalid_bytes_cannot_replace() {
        let d = tempfile::tempdir().unwrap();
        let p = d.path().join("official");
        let part = p.with_extension("part");
        fs::write(&p, b"previous").unwrap();
        fs::write(&part, b"invalid file").unwrap();
        assert!(CATALOG[0].publish(&part, &p).is_err());
        assert_eq!(fs::read(p).unwrap(), b"previous");
        assert!(!part.exists());
    }
}
