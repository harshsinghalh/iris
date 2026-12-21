use super::*;
use serde_json::{Value, json};
#[test]
fn prompts() {
    let rows = serde_json::from_str::<Vec<Value>>(include_str!(
        "../../../../parity-fixtures/prompts.json"
    ))
    .unwrap();
    assert_eq!(rows.len(), 16);
    for row in rows {
        let task = match row["id"].as_str().unwrap() {
            "fix" => Task::Plain,
            "edit" => Task::Edit,
            "marked" => Task::Marked,
            "translate" => Task::Translate,
            "tone" => Task::Tone,
            _ => panic!(),
        };
        let mode = serde_json::from_value(row["mode"].clone()).unwrap();
        let styles = serde_json::from_value::<Vec<String>>(row["rules"].clone()).unwrap();
        let t = turns(row["text"].as_str().unwrap(), task, Some(&mode), &styles);
        assert_eq!(json!(t), row["turns"]);
        assert_eq!(render(&t, false).0, row["qwen"]);
        assert_eq!(render(&t, true).0, row["gemma"]);
    }
}
#[test]
fn quick() {
    let cases =
        serde_json::from_str::<Vec<Value>>(include_str!("../../../../parity-fixtures/quick.json"))
            .unwrap();
    assert_eq!(cases.len(), 288);
    for row in cases {
        let f: Focus = serde_json::from_value(row.clone()).unwrap();
        assert_eq!(f.decision(true), row["desktop"]);
        assert_ne!(f.android("professional"), "replace");
        if f.android("fix") == "replace" {
            assert!(
                f.known
                    && f.holds
                    && !f.translated
                    && !f.panel
                    && f.editable
                    && f.verdict == "minor"
            )
        }
    }
}
#[test]
fn one_retry_no_loss() {
    let r = Request {
        text: "hey @rita we is here".into(),
        mode: "fix".into(),
        ..Default::default()
    };
    let mut calls = 0;
    let result = rewrite(&r, true, |_| {
        calls += 1;
        Ok("hey we are here".into())
    });
    assert_eq!(calls, 2);
    assert_eq!(result.err(), Some(Error::Refused));
    let v = rewrite(&r, true, |p| {
        Ok(if p.retry {
            "hey {{1}} we are here"
        } else {
            "bad"
        }
        .into())
    })
    .unwrap();
    assert_eq!(v.attempts, 2);
    assert_eq!(v.verdict.text, "hey @rita we are here");
    let unchanged = rewrite(&r, true, |_| Ok("✓".into())).unwrap();
    assert_eq!(unchanged.verdict.kind, "unchanged");
}
#[test]
fn languages() {
    for text in [
        "maine invoice bhej diya hai, kal tak payment aa jayega",
        "hi kya haal hai",
        "नमस्ते",
        "Hola, ¿cómo estás?",
        "¿Puedes enviar el archivo mañana?",
        "こんにちは、元気ですか",
    ] {
        assert!(language_task(text).is_some(), "{text}")
    }
    for text in [
        "hey there",
        "Hi can you send this to me tomorrow?",
        "hi hello listem nice",
    ] {
        assert!(language_task(text).is_none())
    }
}
