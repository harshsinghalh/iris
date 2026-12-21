//! LAN mode is a separate explicit destination. Numeric IPs avoid DNS rebinding.
use reqwest::{Url, blocking::Client, redirect::Policy};
use serde_json::{Value, json};
use std::{io::Read, net::IpAddr, time::Duration};
#[derive(Debug, thiserror::Error)]
pub enum Error {
    #[error("enable local mode and enter a private or loopback IP address")]
    Address,
    #[error("local model unavailable")]
    Connection,
    #[error("invalid local completion")]
    Response,
}
pub fn validate(enabled: bool, endpoint: &str) -> Result<Url, Error> {
    let u = Url::parse(endpoint).map_err(|_| Error::Address)?;
    let host = u.host_str().ok_or(Error::Address)?.trim_matches(['[', ']']);
    let allowed = match host.parse::<IpAddr>() {
        Ok(IpAddr::V4(v)) => v.is_private() || v.is_loopback(),
        Ok(IpAddr::V6(v)) => v.is_loopback() || v.is_unique_local(),
        Err(_) => false,
    };
    if !enabled
        || !allowed
        || !matches!(u.scheme(), "https" | "http")
        || !u.username().is_empty()
        || u.password().is_some()
        || u.query().is_some()
        || u.fragment().is_some()
        || !matches!(u.path(), "/" | "/v1" | "/v1/" | "/v1/chat/completions")
    {
        return Err(Error::Address);
    }
    u.join("/v1/chat/completions").map_err(|_| Error::Address)
}
pub fn generate(
    enabled: bool,
    endpoint: &str,
    model: &str,
    turns: &[(String, String)],
    max: u32,
    timeout: Duration,
) -> Result<String, Error> {
    let url = validate(enabled, endpoint)?;
    let client = Client::builder()
        .no_proxy()
        .redirect(Policy::none())
        .timeout(timeout)
        .build()
        .map_err(|_| Error::Connection)?;
    let messages = turns
        .iter()
        .map(|(role, content)| json!({"role":role,"content":content}))
        .collect::<Vec<_>>();
    let reply=client.post(url).json(&json!({"messages":messages,"model":model,"temperature":0,"max_tokens":max,"stream":false})).send().map_err(|_|Error::Connection)?;
    if !reply.status().is_success() {
        return Err(Error::Connection);
    }
    let root: Value =
        serde_json::from_reader(reply.take(512 * 1024)).map_err(|_| Error::Response)?;
    if root["choices"][0]["finish_reason"] == "length" {
        return Err(Error::Response);
    }
    root["choices"][0]["message"]["content"]
        .as_str()
        .map(str::to_owned)
        .ok_or(Error::Response)
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn opt_in() {
        for addr in [
            "http://127.0.0.1:8000",
            "http://[::1]:9000/v1",
            "https://192.168.1.4:1234",
            "http://10.0.2.2",
        ] {
            assert!(validate(false, addr).is_err());
            assert!(validate(true, addr).is_ok())
        }
        for addr in [
            "https://example.org",
            "http://1.1.1.1",
            "http://192.168.0.1@8.8.8.8",
            "http://169.254.169.254",
            "https://[::ffff:8.8.8.8]/",
            "file:///dev/null",
            "http://10.0.1.2/?a=1",
        ] {
            assert!(validate(true, addr).is_err())
        }
    }
}
