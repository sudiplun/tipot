use std::time::Duration;

use serde::de::DeserializeOwned;

const LOCAL_TIMEOUT: Duration = Duration::from_secs(8);
const REMOTE_TIMEOUT: Duration = Duration::from_secs(60);

fn timeout_for(path: &str) -> Duration {
    let remote = [
        "/v1/auth/",
        "/v1/account/",
        "/v1/sync/",
        "/v1/backup/",
        "/v1/media/",
    ];
    if remote.iter().any(|prefix| path.starts_with(prefix)) {
        REMOTE_TIMEOUT
    } else {
        LOCAL_TIMEOUT
    }
}

fn agent(path: &str) -> ureq::Agent {
    let config = ureq::Agent::config_builder()
        .timeout_global(Some(timeout_for(path)))
        .http_status_as_error(false)
        .build();
    ureq::Agent::new_with_config(config)
}

pub fn clean_error(body: &str) -> String {
    let text = body.trim();
    if text.is_empty() {
        return "Core request failed".to_string();
    }
    serde_json::from_str::<serde_json::Value>(text)
        .ok()
        .and_then(|value| {
            ["error", "message"]
                .iter()
                .find_map(|key| value.get(key)?.as_str().map(str::to_string))
        })
        .unwrap_or_else(|| text.to_string())
}

fn parse<T: DeserializeOwned>(
    response: Result<ureq::http::Response<ureq::Body>, ureq::Error>,
) -> Result<T, String> {
    let mut response = response.map_err(|error| match error {
        ureq::Error::Timeout(_) => "Tipot took too long to answer. Try again.".to_string(),
        error => format!("Core request failed: {error}"),
    })?;
    let status = response.status();
    let body = response
        .body_mut()
        .read_to_string()
        .map_err(|error| format!("Core response failed: {error}"))?;
    if !status.is_success() {
        return Err(clean_error(&body));
    }
    serde_json::from_str(&body).map_err(|error| format!("Core sent an invalid response: {error}"))
}

pub fn get<T: DeserializeOwned>(base_url: &str, path: &str) -> Result<T, String> {
    parse(agent(path).get(&format!("{base_url}{path}")).call())
}

pub fn post<T: DeserializeOwned>(base_url: &str, path: &str, body: &str) -> Result<T, String> {
    parse(
        agent(path)
            .post(&format!("{base_url}{path}"))
            .content_type("application/json")
            .send(body),
    )
}

pub fn post_empty<T: DeserializeOwned>(base_url: &str, path: &str) -> Result<T, String> {
    parse(agent(path).post(&format!("{base_url}{path}")).send(()))
}

pub fn put<T: DeserializeOwned>(base_url: &str, path: &str, body: &str) -> Result<T, String> {
    parse(
        agent(path)
            .put(&format!("{base_url}{path}"))
            .content_type("application/json")
            .send(body),
    )
}

pub fn delete<T: DeserializeOwned>(base_url: &str, path: &str) -> Result<T, String> {
    parse(agent(path).delete(&format!("{base_url}{path}")).call())
}

pub fn encode_query(value: &str) -> String {
    let mut out = String::new();
    for byte in value.bytes() {
        match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(byte as char)
            }
            b' ' => out.push('+'),
            other => out.push_str(&format!("%{other:02X}")),
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::{clean_error, encode_query};

    #[test]
    fn reads_error_messages_from_json() {
        assert_eq!(clean_error(r#"{"error":"not signed in"}"#), "not signed in");
        assert_eq!(clean_error("plain"), "plain");
        assert_eq!(clean_error(" "), "Core request failed");
    }

    #[test]
    fn encodes_queries() {
        assert_eq!(encode_query("a b&c"), "a+b%26c");
    }
}
