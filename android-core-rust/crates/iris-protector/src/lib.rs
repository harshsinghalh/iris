//! Versioned masking order matches IrisCore. Recognition is separate from substitution:
//! replacing a match can hide earlier markers but never recursively expand user input.
use regex::Regex;
use serde::{Deserialize, Serialize};
use std::{collections::BTreeSet, sync::LazyLock};
use unicode_segmentation::UnicodeSegmentation;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Term {
    pub text: String,
    pub exact: bool,
}
#[derive(Debug, PartialEq, Eq, thiserror::Error)]
pub enum Guard {
    #[error("a protected token was lost, duplicated, invented or joined to a word")]
    Modified,
    #[error("dictionary cannot be compiled")]
    Dictionary,
}
#[derive(Debug)]
pub struct Masked {
    pub text: String,
    originals: Vec<String>,
    shown: BTreeSet<usize>,
}
static PH: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"\{\{\d+\}\}").unwrap());
static WORD: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"^\w$").unwrap());
static PASSES: LazyLock<Vec<Regex>> = LazyLock::new(|| {
    [
        r"\{\{\d+\}\}",
        r"```[\s\S]*?```",
        r"`[^`\n]+`",
        r"<[^>\s]+>",
        r#"https?://[^\s<>]*[^\s<>.,!?;:)\]'"]"#,
        r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}",
        r"@\w(?:[\w.\-]*\w)?",
        r"#[\w\-]+",
        r":[a-z0-9_+\-]+:",
        r"u/[\w-]+",
        r#"(?i)(?:www\.|(?:[\w-]+\.)+[a-z]{2,}/)[^\s<>]*[^\s<>.,!?;:)\]'"]"#,
    ]
    .map(|r| Regex::new(r).unwrap())
    .to_vec()
});
static MARKS: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"(?:[✓✔✅]\u{FE0F}?|§)+").unwrap());
static EMOJI: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"\p{Extended_Pictographic}|\p{Regional_Indicator}|\u{20e3}").unwrap()
});
fn word(c: Option<char>) -> bool {
    c.is_some_and(|ch| WORD.is_match(ch.encode_utf8(&mut [0; 4])))
}
fn number(s: &str) -> Option<usize> {
    s.strip_prefix("{{")?.strip_suffix("}}")?.parse().ok()
}
fn slot(n: usize) -> String {
    format!("{{{{{n}}}}}")
}
fn adjacent(s: &str) -> (bool, bool) {
    (word(s.chars().next_back()), word(s.chars().next()))
}
fn sides(s: &str, a: usize, b: usize) -> (bool, bool) {
    (adjacent(&s[..a]).0, adjacent(&s[b..]).1)
}
impl Masked {
    fn apply(&mut self, ranges: Vec<(usize, usize)>, strict: bool) {
        if ranges.is_empty() {
            return;
        }
        let prev = self.originals.len();
        let locked: Vec<_> = if prev == 0 {
            vec![]
        } else {
            PH.find_iter(&self.text)
                .map(|m| (m.start(), m.end()))
                .collect()
        };
        let mut buf = String::new();
        let mut at = 0;
        for (a, b) in ranges {
            let i = locked.partition_point(|&(_, r)| r <= a);
            if locked[i..]
                .iter()
                .take_while(|&&(l, _)| l < b)
                .any(|&(l, r)| strict || l < a || r > b || (l == a && r == b))
            {
                continue;
            }
            let found = &self.text[a..b];
            let original = if prev == 0 {
                found.to_owned()
            } else {
                PH.replace_all(found, |cap: &regex::Captures<'_>| {
                    number(&cap[0])
                        .and_then(|n| n.checked_sub(1))
                        .filter(|&j| j < prev)
                        .map_or_else(|| cap[0].to_owned(), |j| self.originals[j].clone())
                })
                .into_owned()
            };
            self.originals.push(original);
            buf.push_str(&self.text[at..a]);
            buf.push_str(&slot(self.originals.len()));
            at = b;
        }
        buf.push_str(&self.text[at..]);
        self.text = buf;
    }
    pub fn restore(&self, output: &str) -> Result<String, Guard> {
        let mut remaining = self.shown.clone();
        let mut at = 0;
        let mut buf = String::new();
        for m in PH.find_iter(output) {
            let n = number(m.as_str()).ok_or(Guard::Modified)?;
            if !remaining.remove(&n) || slot(n) != m.as_str() {
                return Err(Guard::Modified);
            }
            let start = self.text.find(m.as_str()).ok_or(Guard::Modified)?;
            let old = sides(&self.text, start, start + m.len());
            let new = sides(output, m.start(), m.end());
            if (new.0 && !old.0) || (new.1 && !old.1) {
                return Err(Guard::Modified);
            }
            buf.push_str(&output[at..m.start()]);
            buf.push_str(&self.originals[n - 1]);
            at = m.end();
        }
        if !remaining.is_empty() {
            return Err(Guard::Modified);
        }
        buf.push_str(&output[at..]);
        Ok(buf)
    }
}
pub fn mask(input: &str, terms: &[Term], markers: bool) -> Result<Masked, Guard> {
    let mut m = Masked {
        text: input.to_owned(),
        originals: vec![],
        shown: BTreeSet::new(),
    };
    for (i, re) in PASSES.iter().enumerate() {
        let matches = re
            .find_iter(&m.text)
            .filter(|mt| {
                let c = m.text[..mt.start()].chars().next_back();
                match i {
                    6 => !word(c) && c != Some('@'),
                    7 => !word(c) && c != Some('&'),
                    9 | 10 => !word(c),
                    _ => true,
                }
            })
            .map(|mt| (mt.start(), mt.end()))
            .collect();
        m.apply(matches, false);
    }
    let mut dict: Vec<_> = terms
        .iter()
        .map(|t| (t.text.trim(), t.exact))
        .filter(|(s, _)| !s.is_empty())
        .collect();
    dict.sort_by_key(|(s, _)| std::cmp::Reverse(s.graphemes(true).count()));
    if !dict.is_empty() {
        let pattern = dict
            .into_iter()
            .map(|(t, exact)| {
                if exact {
                    regex::escape(t)
                } else {
                    format!("(?i:{})", regex::escape(t))
                }
            })
            .collect::<Vec<_>>()
            .join("|");
        let regex = Regex::new(&pattern).map_err(|_| Guard::Dictionary)?;
        let ranges = regex
            .find_iter(&m.text)
            .filter(|mt| sides(&m.text, mt.start(), mt.end()) == (false, false))
            .map(|mt| (mt.start(), mt.end()))
            .collect();
        m.apply(ranges, true);
    }
    if markers {
        let ranges = MARKS
            .find_iter(&m.text)
            .map(|mt| (mt.start(), mt.end()))
            .collect();
        m.apply(ranges, true);
    }
    let ranges = m
        .text
        .grapheme_indices(true)
        .filter(|(_, g)| EMOJI.is_match(g) && !matches!(*g, "✓" | "✔" | "✅" | "✔️" | "✅️"))
        .map(|(a, g)| (a, a + g.len()))
        .collect();
    m.apply(ranges, true);
    m.shown = PH
        .find_iter(&m.text)
        .filter_map(|mt| number(mt.as_str()))
        .collect();
    if m.restore(&m.text)?.as_bytes() != input.as_bytes() {
        return Err(Guard::Modified);
    }
    Ok(m)
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;
    use serde_json::{Value, json};
    #[test]
    fn swift_masks() {
        for c in serde_json::from_str::<Vec<Value>>(include_str!(
            "../../../../parity-fixtures/protector.json"
        ))
        .unwrap()
        {
            let terms = c["terms"]
                .as_array()
                .unwrap()
                .iter()
                .map(|x| Term {
                    text: x.as_str().unwrap().into(),
                    exact: true,
                })
                .collect::<Vec<_>>();
            let m = mask(
                c["input"].as_str().unwrap(),
                &terms,
                c["markers"].as_bool().unwrap(),
            )
            .unwrap();
            assert_eq!(json!(m.text), c["masked"]);
            assert_eq!(json!(m.originals), c["spans"]);
            assert_eq!(json!(m.shown), c["shown"]);
            for &n in &m.shown {
                let t = slot(n);
                for bad in ["".to_string(), t.repeat(2), "{{x}}".into()] {
                    assert!(m.restore(&m.text.replace(&t, &bad)).is_err());
                }
            }
        }
    }
    #[test]
    fn mobile_extensions() {
        let m = mask(
            "u/Ana www.iris.dev iris.dev/path 👩🏽‍💻 🇮🇳 iris STUDIO",
            &[Term {
                text: "Iris Studio".into(),
                exact: false,
            }],
            true,
        )
        .unwrap();
        assert_eq!(m.shown.len(), 6);
        assert!(m.restore(&format!("x{}", m.text)).is_err());
        assert!(m.restore(&format!("{}{{{{67}}}}", m.text)).is_err());
    }
    proptest! {
     #![proptest_config(ProptestConfig::with_cases(10000))]
     #[test]fn roundtrip(left in ".{0,26}",right in ".{0,26}", text in prop::sample::select(vec!["👨‍👦","{{1}}","```x {{89}}```","नमस्ते @अजय","https://iris.app/a","@jo","#dev","a@b.in","✓ :smile:","u/iris","e\u{301}"])){
       let s=format!("{left}{text}{right}"); let m=mask(&s,&[],true).unwrap();prop_assert_eq!(m.restore(&m.text).unwrap(),s);
       if let Some(&n)=m.shown.first(){let key=slot(n);prop_assert!(m.restore(&m.text.replace(&key,"")).is_err());}
     }
    }
}
