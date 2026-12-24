use std::path::Path;
use std::time::Duration;

use serde::Deserialize;

use crate::http;

pub const ITEM_TEXT: i64 = 100000;
pub const ITEM_IMAGE: i64 = 110000;
pub const ITEM_VIDEO: i64 = 120000;
pub const ITEM_AUDIO: i64 = 130000;
pub const ITEM_DOCUMENT: i64 = 140000;
pub const ITEM_LOCATION: i64 = 150000;
pub const ITEM_CONTACT: i64 = 160000;
pub const ITEM_DATE: i64 = 170000;
pub const ITEM_TASK: i64 = 180000;
pub const ITEM_COMPLETED_TASK: i64 = 180010;

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Category {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub color: Option<String>,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Group {
    #[serde(default)]
    pub id: String,
    #[serde(rename = "category_id", default)]
    pub category_id: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub pinned: i64,
    #[serde(default)]
    pub color: Option<String>,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Item {
    #[serde(default)]
    pub id: String,
    #[serde(rename = "group_id", default)]
    pub group_id: String,
    #[serde(default)]
    pub text: String,
    #[serde(default)]
    pub starred: i64,
    #[serde(default)]
    pub pinned: i64,
    #[serde(rename = "type", default)]
    pub item_type: i64,
    #[serde(default)]
    pub at: i64,
    #[serde(default, deserialize_with = "parse_data")]
    pub data: Option<serde_json::Value>,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Collection {
    #[serde(default)]
    pub categories: Vec<Category>,
    #[serde(default)]
    pub groups: Vec<Group>,
    #[serde(default)]
    pub items: Vec<Item>,
}

impl Item {
    pub fn is_task(&self) -> bool {
        self.item_type == ITEM_TASK || self.item_type == ITEM_COMPLETED_TASK
    }

    pub fn is_done(&self) -> bool {
        self.item_type == ITEM_COMPLETED_TASK
    }

    pub fn is_media(&self) -> bool {
        matches!(
            self.item_type,
            ITEM_IMAGE | ITEM_VIDEO | ITEM_AUDIO | ITEM_DOCUMENT
        )
    }

    pub fn type_label(&self) -> &'static str {
        match self.item_type {
            ITEM_IMAGE => "Image",
            ITEM_VIDEO => "Video",
            ITEM_AUDIO => "Audio",
            ITEM_DOCUMENT => "Document",
            ITEM_LOCATION => "Location",
            ITEM_CONTACT => "Contact",
            ITEM_DATE => "Date",
            ITEM_TASK | ITEM_COMPLETED_TASK => "Task",
            _ => "Note",
        }
    }

    pub fn media_path(&self) -> Option<String> {
        self.data
            .as_ref()?
            .get("path")?
            .as_str()
            .map(|value| value.to_string())
    }

    pub fn media_name(&self) -> Option<String> {
        self.data
            .as_ref()?
            .get("name")?
            .as_str()
            .map(|value| value.to_string())
    }

    pub fn media_size(&self) -> Option<i64> {
        self.data.as_ref()?.get("size")?.as_i64()
    }
}

fn parse_data<'de, D>(deserializer: D) -> Result<Option<serde_json::Value>, D::Error>
where
    D: serde::Deserializer<'de>,
{
    let raw = Option::<serde_json::Value>::deserialize(deserializer)?;
    Ok(match raw {
        Some(serde_json::Value::String(text)) if !text.trim().is_empty() => {
            serde_json::from_str(&text).ok()
        }
        other => other,
    })
}

pub fn categories(base_url: &str) -> Result<Vec<Category>, String> {
    http::get(base_url, "/v1/notes/categories")
}

pub fn groups(base_url: &str, category_id: &str) -> Result<Vec<Group>, String> {
    http::get(
        base_url,
        &format!("/v1/notes/groups?category_id={category_id}"),
    )
}

pub fn items(base_url: &str, group_id: &str) -> Result<Vec<Item>, String> {
    http::get(base_url, &format!("/v1/notes/items?group_id={group_id}"))
}

pub fn search(base_url: &str, query: &str) -> Result<Vec<Item>, String> {
    http::get(
        base_url,
        &format!("/v1/notes/search?q={}", http::encode_query(query)),
    )
}

pub fn starred(base_url: &str) -> Result<Vec<Item>, String> {
    http::get(base_url, "/v1/notes/starred")
}

pub fn recent(base_url: &str) -> Result<Vec<Item>, String> {
    http::get(base_url, "/v1/notes/recent")
}

pub fn archive_collection(base_url: &str) -> Result<Collection, String> {
    http::get(base_url, "/v1/notes/archive")
}

pub fn trash_collection(base_url: &str) -> Result<Collection, String> {
    http::get(base_url, "/v1/notes/trash")
}

pub fn create_category(base_url: &str, title: &str) -> Result<Category, String> {
    http::post(
        base_url,
        "/v1/notes/categories",
        &serde_json::json!({ "title": title }).to_string(),
    )
}

pub fn update_category(
    base_url: &str,
    id: &str,
    title: &str,
    color: &str,
) -> Result<Category, String> {
    http::put(
        base_url,
        &format!("/v1/notes/categories/{id}"),
        &serde_json::json!({ "title": title, "color": color }).to_string(),
    )
}

pub fn archive_category(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/notes/categories/{id}/archive"))
}

pub fn delete_category(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::delete(base_url, &format!("/v1/notes/categories/{id}"))
}

pub fn create_group(base_url: &str, category_id: &str, title: &str) -> Result<Group, String> {
    http::post(
        base_url,
        "/v1/notes/groups",
        &serde_json::json!({ "categoryId": category_id, "title": title }).to_string(),
    )
}

pub fn update_group(
    base_url: &str,
    id: &str,
    title: &str,
    category_id: &str,
    color: &str,
) -> Result<Group, String> {
    http::put(
        base_url,
        &format!("/v1/notes/groups/{id}"),
        &serde_json::json!({
            "title": title,
            "categoryId": category_id,
            "color": color,
        })
        .to_string(),
    )
}

pub fn archive_group(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/notes/groups/{id}/archive"))
}

pub fn delete_group(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::delete(base_url, &format!("/v1/notes/groups/{id}"))
}

pub fn create_item(
    base_url: &str,
    group_id: &str,
    text: &str,
    item_type: i64,
) -> Result<Item, String> {
    http::post(
        base_url,
        "/v1/notes/items",
        &serde_json::json!({
            "groupId": group_id,
            "text": text,
            "type": item_type,
        })
        .to_string(),
    )
}

pub fn update_text(base_url: &str, id: &str, text: &str) -> Result<Item, String> {
    http::put(
        base_url,
        &format!("/v1/notes/items/{id}"),
        &serde_json::json!({ "text": text }).to_string(),
    )
}

pub fn set_completed(base_url: &str, id: &str, completed: bool) -> Result<Item, String> {
    http::post(
        base_url,
        &format!("/v1/notes/items/{id}/complete"),
        &serde_json::json!({ "completed": completed }).to_string(),
    )
}

pub fn set_starred(base_url: &str, id: &str, starred: bool) -> Result<Item, String> {
    http::post(
        base_url,
        &format!("/v1/notes/items/{id}/star"),
        &serde_json::json!({ "starred": starred }).to_string(),
    )
}

pub fn set_pinned(base_url: &str, id: &str, pinned: bool) -> Result<Item, String> {
    http::post(
        base_url,
        &format!("/v1/notes/items/{id}/pin"),
        &serde_json::json!({ "pinned": pinned }).to_string(),
    )
}

pub fn archive_item(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/notes/items/{id}/archive"))
}

pub fn restore_item(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/notes/items/{id}/restore"))
}

pub fn trash_item(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/notes/items/{id}/trash"))
}

pub fn untrash_item(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/notes/items/{id}/untrash"))
}

pub fn delete_item(base_url: &str, id: &str) -> Result<serde_json::Value, String> {
    http::delete(base_url, &format!("/v1/notes/items/{id}"))
}

pub fn move_item(base_url: &str, id: &str, group_id: &str) -> Result<Item, String> {
    http::post(
        base_url,
        &format!("/v1/notes/items/{id}/move"),
        &serde_json::json!({ "groupId": group_id }).to_string(),
    )
}

pub fn reorder(base_url: &str, kind: &str, ids: &[String]) -> Result<serde_json::Value, String> {
    http::post(
        base_url,
        "/v1/notes/reorder",
        &serde_json::json!({ "kind": kind, "ids": ids }).to_string(),
    )
}

pub fn upload_media(
    base_url: &str,
    group_id: &str,
    kind: &str,
    file_path: &str,
) -> Result<Item, String> {
    let path = Path::new(file_path);
    let bytes = std::fs::read(path).map_err(|error| format!("Could not read the file: {error}"))?;
    let file_name = path
        .file_name()
        .and_then(|name| name.to_str())
        .unwrap_or("file");
    let boundary = "tipot-desktop-boundary";
    let mut body = Vec::new();
    for (name, value) in [("kind", kind), ("groupId", group_id)] {
        body.extend_from_slice(
            format!(
                "--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"\r\n\r\n{value}\r\n"
            )
            .as_bytes(),
        );
    }
    body.extend_from_slice(
        format!(
            "--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{file_name}\"\r\nContent-Type: application/octet-stream\r\n\r\n"
        )
        .as_bytes(),
    );
    body.extend_from_slice(&bytes);
    body.extend_from_slice(b"\r\n");
    body.extend_from_slice(format!("--{boundary}--\r\n").as_bytes());
    let config = ureq::Agent::config_builder()
        .timeout_global(Some(Duration::from_secs(30)))
        .http_status_as_error(false)
        .build();
    let response = ureq::Agent::new_with_config(config)
        .post(&format!("{base_url}/v1/notes/media"))
        .content_type(&format!("multipart/form-data; boundary={boundary}"))
        .send(body)
        .map_err(|error| format!("Core request failed: {error}"))?;
    let mut response = response;
    let status = response.status();
    let text = response.body_mut().read_to_string().unwrap_or_default();
    if !status.is_success() {
        return Err(text.trim().to_string());
    }
    serde_json::from_str(&text).map_err(|error| format!("Core sent an invalid response: {error}"))
}

#[cfg(test)]
mod tests {
    use super::{Category, Item};

    #[test]
    fn parses_item_row() {
        let item: Item = serde_json::from_str(
            r#"{"id":"a","group_id":"g","text":"hi","starred":0,"pinned":1,"type":180000,"at":1700000000000}"#,
        )
        .expect("item row should parse");
        assert_eq!(item.group_id, "g");
        assert!(item.is_task());
        assert!(!item.is_done());
    }

    #[test]
    fn parses_category_row_with_extra_fields() {
        let category: Category = serde_json::from_str(
            r##"{"id":"c","profile_id":"p","title":"Work","color":"#ef4444","position":0,"archived_at":0,"trashed_at":0,"at":1,"state":0,"updated_at":2,"thumbnail":null}"##,
        )
        .expect("category row should parse");
        assert_eq!(category.title, "Work");
        assert_eq!(category.color.as_deref(), Some("#ef4444"));
    }

    #[test]
    fn parses_media_item() {
        let item: Item = serde_json::from_str(
            r#"{"id":"m","group_id":"g","text":"DND|#image|a.png","type":110000,"at":1,"data":"{\"path\":\"/tmp/a.png\",\"name\":\"a.png\",\"size\":3}"}"#,
        )
        .expect("media item should parse");
        assert!(item.is_media());
        assert_eq!(item.media_path().as_deref(), Some("/tmp/a.png"));
        assert_eq!(item.media_size(), Some(3));
    }
}
