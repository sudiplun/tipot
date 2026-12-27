use std::collections::BTreeMap;

use serde::Deserialize;

use crate::http;

#[derive(Default, Deserialize)]
#[serde(rename_all = "camelCase", default)]
struct LockAnswer {
    enabled: bool,
    ok: bool,
    wait_seconds: u64,
}

pub fn preferences(base_url: &str) -> Result<BTreeMap<String, String>, String> {
    http::get(base_url, "/v1/preferences")
}

pub fn put_preference(base_url: &str, key: &str, value: &str) -> Result<serde_json::Value, String> {
    http::put(
        base_url,
        &format!("/v1/preferences/{}", http::encode_query(key)),
        &serde_json::json!({ "value": value }).to_string(),
    )
}

pub fn backup_create(base_url: &str) -> Result<String, String> {
    let value: serde_json::Value = http::post_empty(base_url, "/v1/backup/create")?;
    Ok(value
        .get("path")
        .and_then(|path| path.as_str())
        .unwrap_or_default()
        .to_string())
}

pub fn backup_restore(base_url: &str, path: &str) -> Result<serde_json::Value, String> {
    http::post(
        base_url,
        "/v1/backup/restore",
        &serde_json::json!({ "path": path }).to_string(),
    )
}

pub fn sync_now(base_url: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, "/v1/sync/trigger")
}

pub fn lock_enabled(base_url: &str) -> Result<bool, String> {
    let status: Option<LockAnswer> = http::get_optional(base_url, "/v1/lock")?;
    Ok(status.is_some_and(|status| status.enabled))
}

pub fn lock_set(base_url: &str, pin: &str) -> Result<(), String> {
    http::put::<LockAnswer>(base_url, "/v1/lock", &pin_body(pin)).map(|_| ())
}

pub fn lock_check(base_url: &str, pin: &str) -> Result<(), String> {
    http::post(base_url, "/v1/lock/check", &pin_body(pin)).and_then(lock_result)
}

pub fn lock_remove(base_url: &str, pin: &str) -> Result<(), String> {
    http::post(base_url, "/v1/lock/remove", &pin_body(pin)).and_then(lock_result)
}

fn pin_body(pin: &str) -> String {
    serde_json::json!({ "pin": pin }).to_string()
}

fn lock_result(answer: LockAnswer) -> Result<(), String> {
    if answer.ok {
        return Ok(());
    }
    Err(match answer.wait_seconds {
        0 => "Wrong PIN. Try again.".to_string(),
        1 => "Too many wrong PINs. Try again in 1 second.".to_string(),
        seconds => format!("Too many wrong PINs. Try again in {seconds} seconds."),
    })
}
