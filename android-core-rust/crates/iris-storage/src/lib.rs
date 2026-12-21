//! Each vault belongs to one installation. The host supplies an unwrapped 256-bit key.
use rusqlite::{Connection, OptionalExtension, params};
use std::{fmt::Write, path::Path};
use thiserror::Error;
use zeroize::Zeroizing;
#[derive(Debug, Error)]
pub enum Error {
    #[error("cannot unlock or verify the private store")]
    Sql(#[from] rusqlite::Error),
    #[error("invalid store key or category")]
    Invalid,
}
type Result<T> = std::result::Result<T, Error>;
pub struct Vault(Connection);
const TABLES: &[&str] = &[
    "words", "learned", "tones", "style", "apps", "blocked", "history", "prefs",
];
impl Vault {
    pub fn open(file: &Path, key: &[u8]) -> Result<Self> {
        if key.len() != 32 {
            return Err(Error::Invalid);
        }
        let conn = Connection::open(file)?;
        let mut hex = Zeroizing::new(String::with_capacity(64));
        for b in key {
            write!(hex, "{b:02x}").unwrap()
        }
        let pragma = Zeroizing::new(format!("PRAGMA key = \"x'{}'\";", hex.as_str()));
        conn.execute_batch(&pragma)?;
        let _: String = conn.query_row("PRAGMA cipher_version", [], |row| row.get(0))?;
        let check: String = conn.query_row("PRAGMA quick_check", [], |row| row.get(0))?;
        if check != "ok" {
            return Err(Error::Invalid);
        }
        conn.execute_batch("PRAGMA journal_mode=WAL;
     PRAGMA secure_delete=ON;
     PRAGMA temp_store=MEMORY;
     PRAGMA trusted_schema=OFF;
     CREATE TABLE IF NOT EXISTS entries(scope TEXT NOT NULL, name TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY(scope,name)) WITHOUT ROWID;")?;
        Ok(Vault(conn))
    }
    fn validate(scope: &str) -> Result<()> {
        if TABLES.contains(&scope) {
            Ok(())
        } else {
            Err(Error::Invalid)
        }
    }
    pub fn write(&self, scope: &str, name: &str, value: Option<&str>) -> Result<()> {
        Self::validate(scope)?;
        if name.is_empty() || name.len() > 1024 || value.is_some_and(|x| x.len() > 262144) {
            return Err(Error::Invalid);
        }
        if let Some(v) = value {
            if scope == "history" && self.get("prefs", "history")?.as_deref() != Some("true") {
                return Err(Error::Invalid);
            }
            self.0.execute("INSERT INTO entries VALUES(?,?,?) ON CONFLICT(scope,name) DO UPDATE SET data=excluded.data",params![scope,name,v])?;
        } else {
            self.0.execute(
                "DELETE FROM entries WHERE scope=? AND name=?",
                params![scope, name],
            )?;
        }
        if scope == "prefs" && name == "history" && value != Some("true") {
            self.0
                .execute("DELETE FROM entries WHERE scope='history'", [])?;
        }
        Ok(())
    }
    pub fn get(&self, scope: &str, name: &str) -> Result<Option<String>> {
        Self::validate(scope)?;
        Ok(self
            .0
            .query_row(
                "SELECT data FROM entries WHERE scope=? AND name=?",
                params![scope, name],
                |r| r.get(0),
            )
            .optional()?)
    }
    pub fn list(&self, scope: &str) -> Result<Vec<(String, String)>> {
        Self::validate(scope)?;
        let mut stmt = self
            .0
            .prepare("SELECT name,data FROM entries WHERE scope=? ORDER BY name COLLATE NOCASE")?;
        Ok(stmt
            .query_map([scope], |r| Ok((r.get(0)?, r.get(1)?)))?
            .collect::<rusqlite::Result<_>>()?)
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn encrypted_reopen_wrong_key_and_history_policy() {
        let dir = tempfile::tempdir().unwrap();
        let p = dir.path().join("iris.db");
        let vault = Vault::open(&p, &[3; 32]).unwrap();
        vault
            .write("words", "private-example", Some("true"))
            .unwrap();
        assert!(
            vault
                .write("history", "one", Some("private-example"))
                .is_err()
        );
        vault.write("prefs", "history", Some("true")).unwrap();
        vault
            .write("history", "one", Some("private-example"))
            .unwrap();
        vault.write("prefs", "history", Some("false")).unwrap();
        assert!(vault.list("history").unwrap().is_empty());
        for f in dir.path().read_dir().unwrap() {
            assert!(
                !std::fs::read(f.unwrap().path())
                    .unwrap()
                    .windows(15)
                    .any(|s| s == b"private-example")
            )
        }
        drop(vault);
        assert!(Vault::open(&p, &[4; 32]).is_err());
        let v = Vault::open(&p, &[3; 32]).unwrap();
        assert_eq!(v.list("words").unwrap().len(), 1);
    }
    #[test]
    fn corruption_does_not_reset_store() {
        let dir = tempfile::tempdir().unwrap();
        let p = dir.path().join("iris.db");
        let bytes = vec![5; 8192];
        std::fs::write(&p, &bytes).unwrap();
        assert!(Vault::open(&p, &[3; 32]).is_err());
        assert_eq!(std::fs::read(&p).unwrap(), bytes);
    }
}
