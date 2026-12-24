use std::collections::BTreeMap;

use crate::http;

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
