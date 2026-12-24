use std::time::Duration;

use serde::Deserialize;

#[derive(Clone, Debug, Default)]
pub struct CoreSnapshot {
    pub online: bool,
    pub running: bool,
    pub last_synced_at: Option<i64>,
    pub pending_changes: i64,
    pub error: Option<String>,
    pub offline: bool,
    pub account_state: String,
}

#[derive(Debug, Deserialize)]
struct SyncStatus {
    #[serde(default)]
    running: bool,
    #[serde(rename = "lastSyncedAt", default)]
    last_synced_at: Option<i64>,
    #[serde(rename = "pendingChanges", default)]
    pending_changes: i64,
    #[serde(default)]
    error: Option<String>,
    #[serde(default)]
    offline: bool,
}

#[derive(Debug, Deserialize)]
struct AccountStep {
    #[serde(default)]
    kind: String,
}

#[derive(Debug, Deserialize)]
struct ChangeCount {
    #[serde(default)]
    count: i64,
}

pub fn base_url() -> String {
    match std::env::var("TIPOT_CORE_URL") {
        Ok(value) if !value.trim().is_empty() => value.trim().trim_end_matches('/').to_string(),
        _ => "http://127.0.0.1:8787".to_string(),
    }
}

pub fn listen_addr() -> String {
    let base = base_url();
    base.strip_prefix("http://")
        .or_else(|| base.strip_prefix("https://"))
        .unwrap_or(&base)
        .trim_end_matches('/')
        .to_string()
}

fn agent() -> ureq::Agent {
    let config = ureq::Agent::config_builder()
        .timeout_global(Some(Duration::from_millis(900)))
        .build();
    ureq::Agent::new_with_config(config)
}

fn get_json(base_url: &str, path: &str) -> Option<String> {
    let url = format!("{base_url}{path}");
    let mut response = agent().get(&url).call().ok()?;
    if !response.status().is_success() {
        return None;
    }
    response.body_mut().read_to_string().ok()
}

pub fn healthy(base_url: &str) -> bool {
    let url = format!("{base_url}/health");
    match agent().get(&url).call() {
        Ok(response) => response.status().is_success(),
        Err(_) => false,
    }
}

pub fn snapshot(base_url: &str) -> CoreSnapshot {
    let status = get_json(base_url, "/v1/sync/status")
        .and_then(|body| serde_json::from_str::<SyncStatus>(&body).ok());
    let step = get_json(base_url, "/v1/account/step")
        .and_then(|body| serde_json::from_str::<AccountStep>(&body).ok());
    let count = get_json(base_url, "/v1/changes/count")
        .and_then(|body| serde_json::from_str::<ChangeCount>(&body).ok());

    let account_state = step
        .as_ref()
        .map(|step| step.kind.clone())
        .unwrap_or_default();
    match status {
        Some(status) => CoreSnapshot {
            online: true,
            running: status.running,
            last_synced_at: status.last_synced_at,
            pending_changes: count
                .as_ref()
                .map(|count| count.count)
                .unwrap_or(status.pending_changes),
            error: status.error,
            offline: status.offline,
            account_state,
        },
        None => CoreSnapshot {
            online: true,
            pending_changes: count.map(|count| count.count).unwrap_or(0),
            account_state,
            ..CoreSnapshot::default()
        },
    }
}
