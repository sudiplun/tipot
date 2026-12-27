use std::time::Duration;

use serde::de::DeserializeOwned;

const LOCAL_TIMEOUT: Duration = Duration::from_secs(8);
const REMOTE_TIMEOUT: Duration = Duration::from_secs(60);

const FAILED: &str = "Something went wrong. Try again.";
pub const BAD_ANSWER: &str = "The Tipot core sent an answer this app does not understand. Make sure both are the same version.";

const KNOWN: [(&[&str], &str); 13] = [
    (&["not signed in"], "Sign in to sync your notes."),
    (
        &["no master key"],
        "Unlock your notes with your access key first.",
    ),
    (
        &["not a tipot backup", "not a valid zip"],
        "This file is not a Tipot backup.",
    ),
    (&["a note needs text"], "Write something first."),
    (&["needs a title"], "Enter a name."),
    (&["group not found"], "This group no longer exists."),
    (&["category not found"], "This category no longer exists."),
    (
        &["not found", "no rows in result"],
        "This no longer exists.",
    ),
    (&["no such file"], "The file is no longer there."),
    (
        &["permission denied"],
        "Tipot is not allowed to open this file.",
    ),
    (&["no space left", "disk is full"], "The disk is full."),
    (
        &[
            "dial tcp",
            "no such host",
            "connection refused",
            "connection reset",
            "network is unreachable",
            "deadline exceeded",
            "i/o timeout",
            "tls handshake",
        ],
        "Could not reach the server. Check your connection and try again.",
    ),
    (
        &[
            "sql logic",
            "sqlite",
            "database is locked",
            "constraint failed",
        ],
        "Tipot could not save the change. Try again.",
    ),
];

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
        return FAILED.to_string();
    }
    let message = serde_json::from_str::<serde_json::Value>(text)
        .ok()
        .and_then(|value| {
            ["error", "message"]
                .iter()
                .find_map(|key| value.get(key)?.as_str().map(str::to_string))
        })
        .unwrap_or_else(|| text.to_string());
    plain_error(&message)
}

pub fn plain_error(text: &str) -> String {
    let text = text.trim();
    let lower = text.to_lowercase();
    let known = KNOWN
        .iter()
        .find(|(marks, _)| marks.iter().any(|mark| lower.contains(mark)));
    if let Some((_, message)) = known {
        return message.to_string();
    }
    let mut letters = text.chars();
    let Some(first) = letters.next() else {
        return FAILED.to_string();
    };
    let sentence = first.to_uppercase().chain(letters).collect::<String>();
    if sentence.ends_with(['.', '!', '?', '…']) {
        sentence
    } else {
        format!("{sentence}.")
    }
}

pub fn request_error(error: ureq::Error) -> String {
    match error {
        ureq::Error::Timeout(_) => "Tipot took too long to answer. Try again.",
        _ => "The Tipot core did not answer. Try again in a moment.",
    }
    .to_string()
}

fn parse<T: DeserializeOwned>(
    response: Result<ureq::http::Response<ureq::Body>, ureq::Error>,
) -> Result<T, String> {
    let mut response = response.map_err(request_error)?;
    let status = response.status();
    let body = response
        .body_mut()
        .read_to_string()
        .map_err(|_| BAD_ANSWER.to_string())?;
    if !status.is_success() {
        return Err(clean_error(&body));
    }
    serde_json::from_str(&body).map_err(|_| BAD_ANSWER.to_string())
}

pub fn get<T: DeserializeOwned>(base_url: &str, path: &str) -> Result<T, String> {
    parse(agent(path).get(&format!("{base_url}{path}")).call())
}

pub fn get_optional<T: DeserializeOwned>(base_url: &str, path: &str) -> Result<Option<T>, String> {
    let response = agent(path).get(&format!("{base_url}{path}")).call();
    if matches!(&response, Ok(answer) if answer.status().as_u16() == 404) {
        return Ok(None);
    }
    parse(response).map(Some)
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
    use super::{clean_error, encode_query, plain_error};

    #[test]
    fn reads_error_messages_from_json() {
        assert_eq!(
            clean_error(r#"{"error":"not signed in"}"#),
            "Sign in to sync your notes."
        );
        assert_eq!(clean_error("plain"), "Plain.");
        assert_eq!(clean_error(" "), "Something went wrong. Try again.");
    }

    #[test]
    fn hides_technical_errors() {
        assert_eq!(
            plain_error(r#"Get "https://x": dial tcp: lookup x: no such host"#),
            "Could not reach the server. Check your connection and try again."
        );
        assert_eq!(
            plain_error("database is locked (5) (SQLITE_BUSY)"),
            "Tipot could not save the change. Try again."
        );
        assert_eq!(
            plain_error("Your session has expired. Sign in again to keep syncing."),
            "Your session has expired. Sign in again to keep syncing."
        );
    }

    #[test]
    fn encodes_queries() {
        assert_eq!(encode_query("a b&c"), "a+b%26c");
    }
}
