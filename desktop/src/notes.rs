use std::ops::Range;
use std::path::Path;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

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

const MEDIA_LIMIT: u64 = 50 * 1024 * 1024;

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
    #[serde(default, deserialize_with = "parse_data")]
    pub data: Option<serde_json::Value>,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Preview {
    #[serde(default)]
    pub group_id: String,
    #[serde(default)]
    pub text: String,
    #[serde(rename = "type", default)]
    pub item_type: i64,
    #[serde(default)]
    pub at: i64,
}

#[derive(Clone, Debug, Default, PartialEq)]
pub struct Library {
    pub categories: Vec<Category>,
    pub groups: Vec<Group>,
    pub loose_groups: Vec<Group>,
    pub previews: Vec<Preview>,
}

#[derive(Clone, Debug, PartialEq)]
pub struct Reply {
    pub id: String,
    pub text: String,
    pub item_type: i64,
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

    pub fn media_path(&self) -> Option<String> {
        self.data_text("path")
    }

    fn data_text(&self, key: &str) -> Option<String> {
        self.data
            .as_ref()?
            .get(key)?
            .as_str()
            .filter(|value| !value.trim().is_empty())
            .map(|value| value.to_string())
    }

    pub fn is_editable(&self) -> bool {
        self.item_type == ITEM_TEXT || self.is_task()
    }

    pub fn reply(&self) -> Option<Reply> {
        let reply = self.data.as_ref()?.get("reply_to")?;
        let id = reply.get("id")?.as_str().filter(|id| !id.is_empty())?;
        Some(Reply {
            id: id.to_string(),
            text: reply
                .get("text")
                .and_then(|text| text.as_str())
                .unwrap_or_default()
                .to_string(),
            item_type: reply
                .get("type")
                .and_then(|value| value.as_i64())
                .unwrap_or(ITEM_TEXT),
        })
    }

    pub fn summary(&self) -> String {
        summary(self.item_type, &self.text)
    }

    pub fn copy_text(&self) -> String {
        match self.item_type {
            ITEM_LOCATION => self.title(),
            _ if self.is_media() => self.media_path().unwrap_or_default(),
            _ => self.text.clone(),
        }
    }

    pub fn coordinates(&self) -> Option<(f64, f64)> {
        let data = self.data.as_ref()?;
        let read = |key: &str| {
            let value = data.get(key)?;
            value.as_f64().or_else(|| value.as_str()?.parse().ok())
        };
        Some((read("lat")?, read("lng")?))
    }

    pub fn title(&self) -> String {
        match self.item_type {
            ITEM_CONTACT => self
                .data_text("name")
                .unwrap_or_else(|| "Contact".to_string()),
            ITEM_LOCATION => self
                .coordinates()
                .map(|(lat, lng)| format!("{lat:.5}, {lng:.5}"))
                .unwrap_or_else(|| "Location".to_string()),
            _ if self.is_media() => self
                .data_text("title")
                .or_else(|| self.data_text("name"))
                .unwrap_or_else(|| type_label(self.item_type).to_string()),
            _ => self.text.clone(),
        }
    }

    pub fn details(&self) -> Vec<String> {
        let Some(data) = self.data.as_ref() else {
            return Vec::new();
        };
        ["phones", "emails", "addresses"]
            .iter()
            .filter_map(|key| data.get(key)?.as_array())
            .flatten()
            .filter_map(|value| value.as_str())
            .map(str::to_string)
            .collect()
    }

    pub fn media_name(&self) -> Option<String> {
        self.data_text("name")
    }

    pub fn media_size(&self) -> Option<i64> {
        let size = self.data.as_ref()?.get("size")?;
        size.as_i64().or_else(|| size.as_str()?.parse().ok())
    }
}

pub fn type_label(item_type: i64) -> &'static str {
    match item_type {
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

pub fn summary(item_type: i64, text: &str) -> String {
    match item_type {
        ITEM_IMAGE | ITEM_VIDEO | ITEM_AUDIO | ITEM_DOCUMENT | ITEM_LOCATION | ITEM_CONTACT => {
            type_label(item_type).to_string()
        }
        _ => text
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ")
            .chars()
            .take(160)
            .collect(),
    }
}

pub fn media_kind(path: &Path) -> &'static str {
    let extension = path
        .extension()
        .and_then(|extension| extension.to_str())
        .unwrap_or_default()
        .to_ascii_lowercase();
    match extension.as_str() {
        "png" | "jpg" | "jpeg" | "webp" | "gif" | "bmp" => "image",
        "mp4" | "mkv" | "webm" | "mov" | "avi" | "m4v" => "video",
        "mp3" | "ogg" | "opus" | "wav" | "flac" | "m4a" | "aac" => "audio",
        _ => "document",
    }
}

pub fn links(text: &str) -> Vec<Range<usize>> {
    let mut ranges = Vec::new();
    let mut offset = 0;
    while let Some(found) = ["https://", "http://"]
        .iter()
        .filter_map(|scheme| text[offset..].find(scheme))
        .min()
    {
        let start = offset + found;
        let length = text[start..]
            .find(|ch: char| ch.is_whitespace() || matches!(ch, '<' | '>' | '"'))
            .unwrap_or(text.len() - start);
        let link = text[start..start + length].trim_end_matches(|ch: char| {
            matches!(ch, '.' | ',' | ';' | ':' | '!' | '?' | ')' | ']')
        });
        if link.len() > "https://".len() {
            ranges.push(start..start + link.len());
        }
        offset = start + length;
    }
    ranges
}

pub fn flag(data: Option<&serde_json::Value>, key: &str, fallback: bool) -> bool {
    match data.and_then(|data| data.get(key)) {
        Some(serde_json::Value::Bool(value)) => *value,
        Some(serde_json::Value::Number(value)) => value.as_i64() != Some(0),
        Some(serde_json::Value::String(value)) if !value.is_empty() => {
            value != "0" && value != "false"
        }
        _ => fallback,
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

pub fn library(base_url: &str) -> Result<Library, String> {
    let categories = categories(base_url)?;
    let mut all = Vec::new();
    for category in &categories {
        all.extend(groups(base_url, &category.id)?);
    }
    Ok(Library {
        categories,
        groups: all,
        loose_groups: groups(base_url, "")?,
        previews: http::get(base_url, "/v1/notes/previews")?,
    })
}

pub fn loose_category_id(base_url: &str) -> Result<String, String> {
    let value: serde_json::Value = http::get(base_url, "/v1/notes/dnd-category")?;
    value
        .get("id")
        .and_then(|id| id.as_str())
        .map(str::to_string)
        .ok_or_else(|| "The core sent no category".to_string())
}

pub fn change_state(
    base_url: &str,
    kind: &str,
    id: &str,
    action: &str,
) -> Result<serde_json::Value, String> {
    http::post_empty(base_url, &format!("/v1/notes/{kind}/{id}/{action}"))
}

pub fn delete_forever(base_url: &str, kind: &str, id: &str) -> Result<serde_json::Value, String> {
    http::delete(base_url, &format!("/v1/notes/{kind}/{id}"))
}

pub fn download_media(base_url: &str, item: &Item) -> Result<(), String> {
    let value: serde_json::Value = http::post(
        base_url,
        "/v1/media/download",
        &serde_json::json!({
            "itemId": item.id,
            "fileName": item.media_name().unwrap_or_default(),
            "filePath": item.media_path().unwrap_or_default(),
        })
        .to_string(),
    )?;
    if value.get("ok").and_then(|ok| ok.as_bool()).unwrap_or(false) {
        Ok(())
    } else {
        Err("The file is not available yet".to_string())
    }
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

pub fn create_category(base_url: &str, title: &str, color: &str) -> Result<Category, String> {
    http::post(
        base_url,
        "/v1/notes/categories",
        &serde_json::json!({ "title": title, "color": color }).to_string(),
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

pub fn create_group(
    base_url: &str,
    category_id: &str,
    title: &str,
    color: &str,
) -> Result<Group, String> {
    http::post(
        base_url,
        "/v1/notes/groups",
        &serde_json::json!({ "categoryId": category_id, "title": title, "color": color })
            .to_string(),
    )
}

pub fn update_group(
    base_url: &str,
    id: &str,
    title: &str,
    category_id: &str,
    color: &str,
    data: Option<&serde_json::Value>,
) -> Result<Group, String> {
    let mut body = serde_json::json!({
        "title": title,
        "categoryId": category_id,
        "color": color,
    });
    if let Some(data) = data {
        body["data"] = data.to_string().into();
    }
    http::put(
        base_url,
        &format!("/v1/notes/groups/{id}"),
        &body.to_string(),
    )
}

pub fn create_item(
    base_url: &str,
    group_id: &str,
    text: &str,
    item_type: i64,
    reply: Option<&Reply>,
) -> Result<Item, String> {
    let mut body = serde_json::json!({
        "groupId": group_id,
        "text": text,
        "type": item_type,
    });
    if let Some(reply) = reply {
        body["replyTo"] = reply_json(reply);
    }
    http::post(base_url, "/v1/notes/items", &body.to_string())
}

fn reply_json(reply: &Reply) -> serde_json::Value {
    serde_json::json!({ "id": reply.id, "text": reply.text, "type": reply.item_type })
}

pub fn set_type(base_url: &str, id: &str, item_type: i64) -> Result<Item, String> {
    http::post(
        base_url,
        &format!("/v1/notes/items/{id}/type"),
        &serde_json::json!({ "type": item_type }).to_string(),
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
    path: &Path,
    reply: Option<&Reply>,
) -> Result<Item, String> {
    let size = std::fs::metadata(path)
        .map_err(|error| format!("Could not read the file: {error}"))?
        .len();
    if size > MEDIA_LIMIT {
        return Err("Files can be up to 50 MB".to_string());
    }
    let kind = media_kind(path);
    let bytes = std::fs::read(path).map_err(|error| format!("Could not read the file: {error}"))?;
    let file_name = path
        .file_name()
        .and_then(|name| name.to_str())
        .unwrap_or("file")
        .replace(['"', '\r', '\n'], "_");
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|elapsed| elapsed.as_nanos())
        .unwrap_or(0);
    let boundary = format!("tipot-desktop-{stamp:x}");
    let reply = reply.map(|reply| reply_json(reply).to_string());
    let mut fields = vec![("kind", kind), ("groupId", group_id)];
    if let Some(reply) = reply.as_deref() {
        fields.push(("replyTo", reply));
    }
    let mut body = Vec::new();
    for (name, value) in fields {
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
        .timeout_global(Some(Duration::from_secs(120)))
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
        return Err(http::clean_error(&text));
    }
    serde_json::from_str(&text).map_err(|error| format!("Core sent an invalid response: {error}"))
}

#[cfg(test)]
mod tests {
    use std::path::Path;

    use super::{Category, ITEM_IMAGE, ITEM_TEXT, Item, flag, links, media_kind, summary};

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

    #[test]
    fn reads_reply_data() {
        let item: Item = serde_json::from_str(
            r#"{"id":"m","type":100000,"data":"{\"reply_to\":{\"id\":\"x\",\"text\":\"hi\",\"type\":180000}}"}"#,
        )
        .expect("reply should parse");
        let reply = item.reply().expect("reply should exist");
        assert_eq!(
            (reply.id.as_str(), reply.text.as_str(), reply.item_type),
            ("x", "hi", 180000)
        );
    }

    #[test]
    fn finds_links() {
        let text = "See https://a.example/x, and (http://b.example).";
        let found: Vec<&str> = links(text).into_iter().map(|range| &text[range]).collect();
        assert_eq!(found, vec!["https://a.example/x", "http://b.example"]);
        assert!(links("https:// nothing").is_empty());
    }

    #[test]
    fn summarizes_items() {
        assert_eq!(summary(ITEM_IMAGE, "DND|#image|a.png"), "Image");
        assert_eq!(summary(ITEM_TEXT, "a\n b"), "a b");
    }

    #[test]
    fn picks_media_kinds() {
        assert_eq!(media_kind(Path::new("/a/B.PNG")), "image");
        assert_eq!(media_kind(Path::new("/a/readme")), "document");
    }

    #[test]
    fn reads_group_flags() {
        let data = serde_json::json!({ "date_time": 0, "note_border": "1" });
        assert!(!flag(Some(&data), "date_time", true));
        assert!(flag(Some(&data), "note_border", false));
        assert!(flag(None, "date_time", true));
    }
}
