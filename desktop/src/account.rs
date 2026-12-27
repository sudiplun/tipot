use serde::{Deserialize, Serialize};

use crate::http;

#[derive(Clone, Debug, Default, Deserialize, Serialize, PartialEq)]
pub struct ServerKeys {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub cipher: String,
    #[serde(default)]
    pub nonce: String,
    #[serde(default)]
    pub salt: Option<String>,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Step {
    #[serde(default)]
    pub kind: String,
    #[serde(default)]
    pub keys: Option<ServerKeys>,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Outcome {
    #[serde(default)]
    pub kind: String,
    #[serde(default)]
    pub reason: String,
}

impl Device {
    pub fn enabled(&self) -> bool {
        self.status == 1
    }
}

impl Outcome {
    pub fn success(&self) -> bool {
        self.kind == "success"
    }

    pub fn label(&self) -> String {
        if self.success() {
            return "Success".to_string();
        }
        if !self.reason.is_empty() {
            return self.reason.clone();
        }
        match self.kind.as_str() {
            "invalid_credentials" => "The email or password is wrong.".to_string(),
            "email_in_use" => "This email already has an account. Sign in instead.".to_string(),
            "weak_password" => "Choose a stronger password.".to_string(),
            "too_many_attempts" => "Too many attempts. Wait a few minutes.".to_string(),
            "device_limit_exceeded" => {
                "Device limit reached. Disable a device on another device first.".to_string()
            }
            "failed" | "" => "Something went wrong. Try again.".to_string(),
            kind => kind.replace('_', " "),
        }
    }
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Plan {
    #[serde(default)]
    pub used_storage_bytes: i64,
    #[serde(default)]
    pub total_storage_bytes: i64,
    #[serde(default)]
    pub expires_at: Option<i64>,
    #[serde(default)]
    pub has_plan: bool,
    #[serde(default)]
    pub plan_expired: bool,
    #[serde(default)]
    pub key_type: Option<String>,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Device {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub last_at: i64,
    #[serde(default)]
    pub status: i64,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct AccessKey {
    #[serde(default)]
    pub words: String,
    #[serde(default)]
    pub available: bool,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Email {
    #[serde(default)]
    pub email: String,
    #[serde(default, rename = "keptEmail")]
    pub kept_email: Option<String>,
}

pub fn step(base_url: &str) -> Result<Step, String> {
    http::get(base_url, "/v1/account/step")
}

pub fn sign_in(base_url: &str, email: &str, password: &str) -> Result<Outcome, String> {
    http::post(
        base_url,
        "/v1/auth/signin",
        &serde_json::json!({ "email": email, "password": password }).to_string(),
    )
}

pub fn sign_up(base_url: &str, email: &str, password: &str) -> Result<Outcome, String> {
    http::post(
        base_url,
        "/v1/auth/signup",
        &serde_json::json!({ "email": email, "password": password }).to_string(),
    )
}

pub fn verify_code(
    base_url: &str,
    email: &str,
    token: &str,
    purpose: &str,
) -> Result<Outcome, String> {
    http::post(
        base_url,
        "/v1/auth/verify",
        &serde_json::json!({ "email": email, "token": token, "purpose": purpose }).to_string(),
    )
}

pub fn resend_code(base_url: &str, email: &str) -> Result<serde_json::Value, String> {
    http::post(
        base_url,
        "/v1/auth/resend",
        &serde_json::json!({ "email": email }).to_string(),
    )
}

pub fn reset_password(base_url: &str, email: &str) -> Result<Outcome, String> {
    http::post(
        base_url,
        "/v1/auth/reset",
        &serde_json::json!({ "email": email }).to_string(),
    )
}

pub fn update_password(base_url: &str, password: &str) -> Result<Outcome, String> {
    http::post(
        base_url,
        "/v1/auth/password",
        &serde_json::json!({ "password": password }).to_string(),
    )
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct GoogleStart {
    #[serde(default)]
    pub url: String,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct GoogleStatus {
    #[serde(default)]
    pub state: String,
    #[serde(default)]
    pub outcome: Outcome,
}

pub fn google_start(base_url: &str) -> Result<GoogleStart, String> {
    http::post_empty(base_url, "/v1/auth/google/start")
}

pub fn google_status(base_url: &str) -> Result<GoogleStatus, String> {
    http::get(base_url, "/v1/auth/google/status")
}

pub fn google_cancel(base_url: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, "/v1/auth/google/cancel")
}

pub fn sign_out(base_url: &str, keep_notes: bool) -> Result<serde_json::Value, String> {
    if keep_notes && email(base_url)?.kept_email.is_none() {
        return Err(
            "The running Tipot core is too old to keep your notes. Update it and restart Tipot."
                .to_string(),
        );
    }
    http::post(
        base_url,
        "/v1/auth/signout",
        &serde_json::json!({ "keepNotes": keep_notes }).to_string(),
    )
}

pub fn register_device(base_url: &str, title: &str) -> Result<Outcome, String> {
    http::post(
        base_url,
        "/v1/account/register",
        &serde_json::json!({ "deviceTitle": title }).to_string(),
    )
}

pub fn create_access_key(base_url: &str) -> Result<String, String> {
    let value: serde_json::Value = http::post_empty(base_url, "/v1/account/keys/access")?;
    Ok(value
        .get("words")
        .and_then(|words| words.as_str())
        .unwrap_or_default()
        .to_string())
}

pub fn create_password_key(base_url: &str, password: &str) -> Result<serde_json::Value, String> {
    http::post(
        base_url,
        "/v1/account/keys/password",
        &serde_json::json!({ "password": password }).to_string(),
    )
}

pub fn change_password_key(base_url: &str, password: &str) -> Result<serde_json::Value, String> {
    http::post(
        base_url,
        "/v1/account/keys/password/change",
        &serde_json::json!({ "password": password }).to_string(),
    )
}

pub fn unlock_password(
    base_url: &str,
    password: &str,
    keys: &ServerKeys,
) -> Result<serde_json::Value, String> {
    http::post(
        base_url,
        "/v1/account/unlock/password",
        &serde_json::json!({ "password": password, "keys": keys }).to_string(),
    )
}

pub fn unlock_access_key(
    base_url: &str,
    words: &str,
    keys: &ServerKeys,
) -> Result<serde_json::Value, String> {
    http::post(
        base_url,
        "/v1/account/unlock/access-key",
        &serde_json::json!({ "words": words, "keys": keys }).to_string(),
    )
}

pub fn plan(base_url: &str) -> Result<Plan, String> {
    http::get(base_url, "/v1/account/plan")
}

pub fn email(base_url: &str) -> Result<Email, String> {
    http::get(base_url, "/v1/account/email")
}

pub fn devices(base_url: &str) -> Result<Vec<Device>, String> {
    http::get(base_url, "/v1/account/devices")
}

pub fn disable_device(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/account/devices/{id}/disable"))
}

pub fn access_key(base_url: &str) -> Result<AccessKey, String> {
    http::get(base_url, "/v1/account/access-key")
}

pub fn password_problem(password: &str) -> Option<&'static str> {
    let strong = password.chars().count() >= 10
        && password.chars().any(|ch| ch.is_uppercase())
        && password.chars().any(|ch| ch.is_lowercase())
        && password.chars().any(|ch| ch.is_ascii_digit())
        && password.chars().any(|ch| !ch.is_alphanumeric());
    (!strong)
        .then_some("Use at least 10 characters with upper case, lower case, a digit and a symbol.")
}

#[cfg(test)]
mod tests {
    use super::password_problem;

    fn fake_core(answers: Vec<&'static str>) -> (String, std::thread::JoinHandle<Vec<String>>) {
        use std::io::{Read, Write};
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let address = format!("http://{}", listener.local_addr().unwrap());
        let requests = std::thread::spawn(move || {
            answers
                .into_iter()
                .map(|answer| {
                    let (mut stream, _) = listener.accept().unwrap();
                    let mut request = String::new();
                    let mut buffer = [0; 4096];
                    while !request.contains("\r\n\r\n")
                        || (request.starts_with("POST") && !request.ends_with('}'))
                    {
                        let count = stream.read(&mut buffer).unwrap();
                        assert!(count > 0);
                        request.push_str(&String::from_utf8_lossy(&buffer[..count]));
                    }
                    write!(
                        stream,
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: {}\r\n\r\n{answer}",
                        answer.len()
                    )
                    .unwrap();
                    request
                })
                .collect()
        });
        (address, requests)
    }

    #[test]
    fn an_old_core_is_not_asked_to_keep_notes() {
        let (address, requests) = fake_core(vec![r#"{"email":"a@b.c"}"#]);
        assert!(super::sign_out(&address, true).is_err());
        assert!(requests.join().unwrap()[0].starts_with("GET /v1/account/email"));
    }

    #[test]
    fn sign_out_says_whether_to_keep_notes() {
        let (address, requests) = fake_core(vec![
            r#"{"email":"a@b.c","keptEmail":""}"#,
            r#"{"ok":true}"#,
        ]);
        super::sign_out(&address, true).unwrap();
        let requests = requests.join().unwrap();
        assert!(requests[1].starts_with("POST /v1/auth/signout"));
        assert!(requests[1].ends_with(r#"{"keepNotes":true}"#));

        let (address, requests) = fake_core(vec![r#"{"ok":true}"#]);
        super::sign_out(&address, false).unwrap();
        assert!(requests.join().unwrap()[0].ends_with(r#"{"keepNotes":false}"#));
    }

    #[test]
    fn checks_password_strength() {
        assert!(password_problem("short1!A").is_some());
        assert!(password_problem("alllowercase1!").is_some());
        assert!(password_problem("LongEnough12!").is_none());
    }
}
