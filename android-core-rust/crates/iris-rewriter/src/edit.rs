//! Hybrid Fix wire protocol. Preserve whitespace outside each editable core.
use regex::Regex;
use serde::Serialize;
use std::{collections::BTreeSet, sync::LazyLock};
#[derive(Debug, Clone, Default, Serialize)]
pub struct Chunk {
    pub lead: String,
    pub core: String,
    pub trail: String,
}
static BOUNDS: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r#"[.!?।॥…]+["')\]}”’]*[ \t]+|\r\n|[\r\n]"#).unwrap());
const ABBR: &str =
    "mr mrs ms dr prof sr jr shri smt vs etc st rd no rs pvt ltd inc dept ext approx e.g i.e";
fn abbrev(body: &str) -> bool {
    let Some(stem) = body.strip_suffix('.') else {
        return false;
    };
    let word = stem
        .rsplit(|c: char| !c.is_ascii_alphabetic() && c != '.')
        .next()
        .unwrap_or_default()
        .to_ascii_lowercase();
    (word.len() == 1 && word != ".") || ABBR.split_whitespace().any(|t| t == word)
}
pub fn split(s: &str) -> Vec<Chunk> {
    let mut parts: Vec<Chunk> = Vec::new();
    let mut pending = String::new();
    let mut start = 0;
    let mut push = |slice: &str| {
        let core = slice.trim_matches([' ', '\t', '\r', '\n']);
        if core.is_empty() {
            if let Some(prev) = parts.last_mut() {
                prev.trail.push_str(slice)
            } else {
                pending.push_str(slice)
            }
        } else {
            let offset = slice.find(core).unwrap();
            pending.push_str(&slice[..offset]);
            parts.push(Chunk {
                lead: std::mem::take(&mut pending),
                core: core.into(),
                trail: slice[offset + core.len()..].into(),
            });
        }
    };
    for m in BOUNDS.find_iter(s) {
        let piece = &s[start..m.end()];
        if !m.as_str().contains(['\n', '\r'])
            && (s[m.end()..].starts_with(['\r', '\n'])
                || m.end() == s.len()
                || piece.trim().chars().count() < 8
                || abbrev(piece.trim_end()))
        {
            continue;
        }
        push(piece);
        start = m.end();
    }
    push(&s[start..]);
    if parts.is_empty() {
        parts.push(Chunk {
            trail: s.into(),
            ..Default::default()
        });
    }
    while parts.len() > 20 {
        let Some((i, _)) = parts
            .windows(2)
            .enumerate()
            .filter(|(_, pair)| !pair[0].trail.contains(['\r', '\n']))
            .min_by_key(|(_, pair)| pair[0].core.chars().count() + pair[1].core.chars().count())
        else {
            break;
        };
        let b = parts.remove(i + 1);
        let a = &mut parts[i];
        a.core.push_str(&a.trail);
        a.core.push_str(&b.lead);
        a.core.push_str(&b.core);
        a.trail = b.trail;
    }
    parts
}
pub fn marked(chunks: &[Chunk]) -> String {
    let mut s = String::from("<message>\n");
    for (i, ch) in chunks.iter().enumerate() {
        if i > 0 {
            s.push('\n');
            if chunks[i - 1]
                .trail
                .replace("\r\n", "\n")
                .matches(['\r', '\n'])
                .count()
                >= 2
            {
                s.push('\n')
            }
        }
        s.push_str(&format!("§{} {}", i + 1, ch.core));
    }
    s.push_str("\n</message>");
    s
}
fn sentence(s: &str) -> bool {
    s.trim_end_matches(['"', '\'', ')', ']', '}', '”', '’'])
        .ends_with(['.', '!', '?', '।', '॥', '…'])
}
pub fn parse(original: &str, raw: &str, numbered: bool) -> Option<String> {
    let s = raw.trim();
    if s == "✓" {
        return Some(original.to_owned());
    }
    let mut chunks = split(original);
    if !numbered || s.starts_with("§0 ") {
        let text = s
            .strip_prefix("§0 ")
            .or_else(|| {
                if chunks.len() == 1 {
                    s.strip_prefix("§1 ")
                } else {
                    None
                }
            })
            .unwrap_or(s)
            .trim();
        if text == "✓" {
            return Some(original.into());
        }
        return (!text.is_empty() && !text.contains(['✓', '§'])).then(|| text.to_owned());
    }
    let original_chunks = chunks.clone();
    let mut changed = BTreeSet::new();
    let mut last = 0;
    for line in s.lines().map(str::trim).filter(|l| !l.is_empty()) {
        let (id, value) = line.strip_prefix('§')?.split_once(' ')?;
        if !id.bytes().all(|x| x.is_ascii_digit()) {
            return None;
        }
        let k = id.parse::<usize>().ok()?;
        let value = value.trim();
        if k <= last || k > chunks.len() || value.is_empty() || value.contains('§') {
            return None;
        }
        last = k;
        if value == "✓" || value == chunks[k - 1].core {
            continue;
        }
        if value.contains('✓') {
            return None;
        }
        chunks[k - 1].core = value.into();
        changed.insert(k - 1);
    }
    for &i in &changed {
        if i + 1 < chunks.len()
            && !changed.contains(&(i + 1))
            && !chunks[i].trail.contains(['\r', '\n'])
            && sentence(&chunks[i].core) != sentence(&original_chunks[i].core)
            && chunks[i + 1].core.starts_with(char::is_alphabetic)
        {
            return None;
        }
    }
    Some(
        chunks
            .iter()
            .map(|c| format!("{}{}{}", c.lead, c.core, c.trail))
            .collect(),
    )
}
#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::{Value, json};
    #[test]
    fn chunk_vectors() {
        let rows = serde_json::from_str::<Vec<Value>>(include_str!(
            "../../../../Tests/Fixtures/chunker_vectors.json"
        ))
        .unwrap();
        assert_eq!(rows.len(), 100);
        for row in rows {
            let s = row["input"].as_str().unwrap();
            let v = split(s);
            assert_eq!(json!(v), row["chunks"], "{s}");
            if !row["marked"].is_null() {
                assert_eq!(marked(&v), row["marked"])
            }
        }
    }
    #[test]
    fn parser_vectors() {
        let rows = serde_json::from_str::<Vec<Value>>(include_str!(
            "../../../../Tests/Fixtures/parser_parity_vectors.json"
        ))
        .unwrap();
        assert_eq!(rows.len(), 30);
        for row in rows {
            assert_eq!(
                json!(parse(
                    row["src"].as_str().unwrap(),
                    row["raw"].as_str().unwrap(),
                    row["marked"].as_bool().unwrap()
                )),
                row["expected"]
            )
        }
    }
    #[test]
    fn malformed() {
        for raw in [
            "§1 hello\n§1 twice",
            "§9 nope",
            "§2 hi\n§1 no",
            "§1 no ✓",
            "§0 §",
            "§1",
        ] {
            assert!(parse("First part.\nSecond part.", raw, true).is_none())
        }
    }
}
