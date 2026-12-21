//! Lossless Unicode editing. Hunk ids are shared by the removed and inserted halves.
use regex::Regex;
use serde::{Deserialize, Serialize};
use similar::{Algorithm, ChangeTag, TextDiff};
use std::sync::LazyLock;
use unicode_segmentation::UnicodeSegmentation;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct Segment {
    pub kind: String,
    pub text: String,
    pub hunk: u32,
}
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Verdict {
    pub text: String,
    pub kind: String,
    pub count: u32,
    pub segments: Vec<Segment>,
}
static TOKEN: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(?:\s+|[\p{L}\p{M}\p{N}_]+(?:['’][\p{L}\p{M}\p{N}_]+)*|\{\{\d+\}\})").unwrap()
});
pub fn tokens(mut s: &str) -> Vec<&str> {
    let mut result = vec![];
    while !s.is_empty() {
        let end = TOKEN
            .find(s)
            .map_or_else(|| s.graphemes(true).next().unwrap().len(), |m| m.end());
        result.push(&s[..end]);
        s = &s[end..];
    }
    result
}
fn words(text: &str) -> u32 {
    tokens(text)
        .into_iter()
        .filter(|s| s.chars().any(char::is_alphanumeric))
        .count() as u32
}
fn append(out: &mut Vec<Segment>, hunk: u32, kind: &str, s: &str) {
    if s.is_empty() {
        return;
    }
    if let Some(last) = out.last_mut()
        && last.kind == kind
    {
        last.text.push_str(s);
        return;
    }
    out.push(Segment {
        kind: kind.into(),
        text: s.into(),
        hunk,
    });
}
fn changes(a: &str, b: &str) -> (Vec<Segment>, u32) {
    let x = tokens(a);
    let y = tokens(b);
    let diff = TextDiff::configure()
        .algorithm(Algorithm::Myers)
        .diff_slices(&x, &y);
    let raw: Vec<_> = diff.iter_all_changes().collect();
    let (mut remove, mut add) = (String::new(), String::new());
    let (mut out, mut h, mut count) = (vec![], 0, 0);
    for i in 0..=raw.len() {
        if let Some(c) = raw.get(i) {
            let s = c.value();
            match c.tag() {
                ChangeTag::Delete => {
                    remove.push_str(s);
                    continue;
                }
                ChangeTag::Insert => {
                    add.push_str(s);
                    continue;
                }
                ChangeTag::Equal
                    if s.trim().is_empty()
                        && i > 0
                        && raw[i - 1].tag() != ChangeTag::Equal
                        && raw.get(i + 1).is_some_and(|n| n.tag() != ChangeTag::Equal) =>
                {
                    remove.push_str(s);
                    add.push_str(s);
                    continue;
                }
                _ => {}
            }
        }
        if !remove.is_empty() || !add.is_empty() {
            count += words(&remove).max(words(&add));
            h += 1;
            append(&mut out, h, "removed", &remove);
            append(&mut out, h, "added", &add);
            remove.clear();
            add.clear();
        }
        if let Some(c) = raw.get(i) {
            append(&mut out, 0, "same", c.value())
        }
    }
    (out, count)
}
pub fn evaluate(a: &str, b: &str) -> Verdict {
    let text = if a.trim().is_empty() {
        a.into()
    } else {
        format!(
            "{}{}{}",
            &a[..a.len() - a.trim_start().len()],
            b.trim(),
            &a[a.trim_end().len()..]
        )
    };
    let total = words(a);
    let (segments, count) = changes(a, &text);
    let kind = if a == text {
        "unchanged"
    } else if total >= 6 && count * 5 > total * 2 {
        "heavy"
    } else {
        "minor"
    }
    .into();
    Verdict {
        text,
        kind,
        count,
        segments,
    }
}
impl Verdict {
    pub fn select(&self, rejected: &[u32]) -> String {
        self.segments
            .iter()
            .filter(|s| s.hunk == 0 || (s.kind == "removed") == rejected.contains(&s.hunk))
            .map(|s| s.text.as_str())
            .collect()
    }
    pub fn learned(&self, id: u32) -> Option<String> {
        let old = self
            .segments
            .iter()
            .find(|s| s.hunk == id && s.kind == "removed")?;
        let new = self
            .segments
            .iter()
            .find(|s| s.hunk == id && s.kind == "added")?;
        let word = old.text.trim();
        (words(word) == 1 && words(&new.text) == 1 && tokens(word).len() == 1)
            .then(|| word.to_owned())
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::{Value, json};
    #[test]
    fn swift() {
        for row in serde_json::from_str::<Vec<Value>>(include_str!(
            "../../../../parity-fixtures/diff.json"
        ))
        .unwrap()
        {
            let a = row["a"].as_str().unwrap();
            let b = row["b"].as_str().unwrap();
            let v = evaluate(a, b);
            assert_eq!(json!(tokens(a)), row["tokens"]);
            assert_eq!(v.kind, row["kind"]);
            assert_eq!(v.text, row["text"]);
            assert_eq!(v.count, row["count"]);
            assert_eq!(
                json!(
                    v.segments
                        .iter()
                        .map(|s| [&s.kind, &s.text])
                        .collect::<Vec<_>>()
                ),
                row["segments"],
                "{a}"
            );
            assert_eq!(v.select(&[]), v.text);
            assert_eq!(
                v.select(&(1..=v.segments.len() as u32).collect::<Vec<_>>()),
                a
            );
        }
    }
    #[test]
    fn selective() {
        let v = evaluate("Lumi is hier", "Luma is here");
        assert_eq!(v.learned(1).as_deref(), Some("Lumi"));
        assert_eq!(v.select(&[1]), "Lumi is here");
    }
}
