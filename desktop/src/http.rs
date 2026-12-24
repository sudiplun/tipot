use std::time::Duration;

use serde::de::DeserializeOwned;

fn agent() -> ureq::Agent {
    let config = ureq::Agent::config_builder()
        .timeout_global(Some(Duration::from_millis(4000)))
        .http_status_as_error(false)
        .build();
    ureq::Agent::new_with_config(config)
}

fn clean_error(body: &str) -> String {
    let text = body.trim();
    if text.is_empty() {
        "Core request failed".to_string()
    } else {
        text.to_string()
    }
}

fn parse<T: DeserializeOwned>(
    response: Result<ureq::http::Response<ureq::Body>, ureq::Error>,
) -> Result<T, String> {
    let mut response = response.map_err(|error| format!("Core request failed: {error}"))?;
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
    parse(agent().get(&format!("{base_url}{path}")).call())
}

pub fn post<T: DeserializeOwned>(base_url: &str, path: &str, body: &str) -> Result<T, String> {
    parse(
        agent()
            .post(&format!("{base_url}{path}"))
            .content_type("application/json")
            .send(body),
    )
}

pub fn post_empty<T: DeserializeOwned>(base_url: &str, path: &str) -> Result<T, String> {
    parse(agent().post(&format!("{base_url}{path}")).send(()))
}

pub fn put<T: DeserializeOwned>(base_url: &str, path: &str, body: &str) -> Result<T, String> {
    parse(
        agent()
            .put(&format!("{base_url}{path}"))
            .content_type("application/json")
            .send(body),
    )
}

pub fn delete<T: DeserializeOwned>(base_url: &str, path: &str) -> Result<T, String> {
    parse(agent().delete(&format!("{base_url}{path}")).call())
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
