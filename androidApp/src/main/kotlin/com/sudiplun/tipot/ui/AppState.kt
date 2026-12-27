package com.sudiplun.tipot.ui

import androidx.compose.ui.graphics.Color
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Group
import com.sudiplun.tipot.core.NoteItem
import com.sudiplun.tipot.core.Outcome
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

const val ITEM_TEXT = 100000
const val ITEM_IMAGE = 110000
const val ITEM_VIDEO = 120000
const val ITEM_AUDIO = 130000
const val ITEM_DOCUMENT = 140000
const val ITEM_LOCATION = 150000
const val ITEM_CONTACT = 160000
const val ITEM_DATE = 170000
const val ITEM_TASK = 180000
const val ITEM_COMPLETED_TASK = 180010

val colorPalette =
    listOf(
        "#06b6d4",
        "#0ea5e9",
        "#3b82f6",
        "#6366f1",
        "#8b5cf6",
        "#ec4899",
        "#14b8a6",
        "#22c55e",
        "#84cc16",
        "#eab308",
        "#f97316",
        "#ef4444",
    )

const val DEFAULT_SYNC_SECONDS = 60
val SYNC_SECONDS_RANGE = 10..86_400

data class AppSettings(
    val theme: String? = null,
    val syncSeconds: Int = DEFAULT_SYNC_SECONDS,
    val amoled: Boolean = false,
    val fontScale: Double = 1.2,
    val localAuth: Boolean = false,
    val pinLock: Boolean = false,
    val timeFormat: String = "H12",
    val autoOpenGroupId: String = "",
    val locale: String? = null,
) {
    val appLock: Boolean
        get() = localAuth || pinLock
}

suspend fun loadSettings(client: CoreClient): AppSettings {
    val keys =
        listOf(
            "theme",
            "amoled_dark",
            "fontScale",
            "local_auth",
            "time_format",
            "autoopengroup",
            "app_locale",
        )
    val all = client.preferences()
    val values = keys.map { key -> all[key] }
    val theme = values[0]
    val amoled = values[1]
    val fontScale = values[2]?.toDoubleOrNull() ?: 1.2
    val localAuth = values[3]
    val timeFormat = values[4] ?: "H12"
    val autoOpen = values[5] ?: ""
    val locale = values[6]?.takeIf { it.isNotEmpty() }
    return AppSettings(
        theme = theme,
        syncSeconds =
            all["sync_interval_seconds"]?.toIntOrNull()?.coerceIn(SYNC_SECONDS_RANGE)
                ?: DEFAULT_SYNC_SECONDS,
        amoled = amoled == "yes" || amoled == "true",
        fontScale = fontScale.coerceIn(0.7, 1.8),
        localAuth = localAuth == "yes" || localAuth == "true",
        pinLock = client.lockEnabled(),
        timeFormat = timeFormat,
        autoOpenGroupId = autoOpen,
        locale = locale,
    )
}

suspend fun saveSetting(client: CoreClient, key: String, value: String?) {
    if (value.isNullOrEmpty()) client.deletePreference(key) else client.putPreference(key, value)
}

fun durationLabel(seconds: Int): String {
    val (count, unit) = if (seconds % 60 == 0) seconds / 60 to "minute" else seconds to "second"
    return if (count == 1) "1 $unit" else "$count ${unit}s"
}

fun colorOf(hex: String): Color {
    val cleaned = hex.removePrefix("#")
    val value =
        when (cleaned.length) {
            6 -> runCatching { 0xFF000000L or cleaned.toLong(16) }.getOrNull()
            8 -> runCatching { cleaned.toLong(16) }.getOrNull()
            else -> null
        }
    return value?.let { Color(it) } ?: Color(0xFF6C5CE7)
}

fun typeLabel(type: Int): String =
    when (type) {
        ITEM_IMAGE -> "Image"
        ITEM_VIDEO -> "Video"
        ITEM_AUDIO -> "Audio"
        ITEM_DOCUMENT -> "Document"
        ITEM_LOCATION -> "Location"
        ITEM_CONTACT -> "Contact"
        ITEM_DATE -> "Date"
        ITEM_TASK,
        ITEM_COMPLETED_TASK -> "Task"
        else -> "Note"
    }

fun readableFileSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return "0 bytes"
    if (bytes < 1024) return "$bytes bytes"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.2f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

fun formatTime(millis: Long, timeFormat: String): String {
    val pattern = if (timeFormat == "H24") "HH:mm" else "hh:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
}

fun formatDateTime(millis: Long, timeFormat: String = "H12"): String {
    val pattern = if (timeFormat == "H24") "MMM d, yyyy HH:mm" else "MMM d, yyyy h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
}

fun formatGroupDateTitle(): String =
    SimpleDateFormat("MMM dd, EEEE", Locale.getDefault()).format(Date())

fun dateKey(millis: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))

fun dateTitle(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone).toEpochDay()
    val day = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay()
    val daysAgo = today - day
    if (daysAgo <= 0L) return "Today"
    if (daysAgo == 1L) return "Yesterday"
    if (daysAgo in 2L..6L) {
        return SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(millis))
    }
    return java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, Locale.getDefault())
        .format(Date(millis))
}

data class MediaInfo(
    val path: String?,
    val mime: String?,
    val name: String?,
    val size: Long?,
    val title: String?,
    val aspect: Double?,
    val duration: String?,
)

data class ContactInfo(
    val name: String?,
    val firstName: String?,
    val lastName: String?,
    val phones: List<String>,
    val emails: List<String>,
    val addresses: List<String>,
)

data class LocationInfo(val latitude: Double, val longitude: Double)

data class ReplyInfo(val id: String, val text: String, val type: Int)

private fun jsonObject(data: String?): JSONObject? {
    if (data.isNullOrBlank()) return null
    return runCatching { JSONObject(data) }.getOrNull()
}

private fun strings(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        array.optString(index).takeIf { it.isNotEmpty() }
    }
}

fun authMessage(outcome: Outcome): String =
    when (outcome.kind) {
        "invalid_credentials" -> "The email or password is not correct."
        "email_in_use" -> "This email already has an account. Sign in instead."
        "weak_password" -> "This password is too weak. Choose a stronger one."
        "too_many_attempts" -> "Too many attempts. Wait a few minutes and try again."
        "device_limit_exceeded" -> "Device limit reached. Remove a device to continue."
        else -> friendlyError(outcome.reason ?: "Something went wrong. Try again.")
    }

fun friendlyError(message: String): String {
    val text = message.lowercase(Locale.US)
    return when {
        "device not registered" in text ->
            "This device was removed from your account. Sign out, then sign in again to sync."
        "plan expired" in text -> "Your plan has expired. Renew it to continue syncing."
        "storage limit exceeded" in text ->
            "Your storage is full. Delete some files to continue syncing."
        "unauthorized" in text -> "The server did not accept your session. Try again."
        "token has expired or is invalid" in text ->
            "This code is wrong or has expired. Check it or send a new one."
        else -> message
    }
}

fun passwordRules(password: String): List<Pair<String, Boolean>> =
    listOf(
        "At least 10 characters" to (password.count { it != ' ' } >= 10),
        "At least one uppercase letter" to password.any { it in 'A'..'Z' },
        "At least one lowercase letter" to password.any { it in 'a'..'z' },
        "At least one digit" to password.any { it in '0'..'9' },
        "At least one special character" to password.any { it in "!@#$%^&*(),.?\":{}|<>" },
    )

fun mediaFileMissing(item: NoteItem): Boolean {
    val media =
        item.type == ITEM_IMAGE ||
            item.type == ITEM_VIDEO ||
            item.type == ITEM_AUDIO ||
            item.type == ITEM_DOCUMENT
    if (!media) return false
    val path = mediaInfo(item.data)?.path ?: return false
    return !File(path).exists()
}

fun mediaInfo(data: String?): MediaInfo? {
    val json = jsonObject(data) ?: return null
    val path = json.optString("path").takeIf { it.isNotEmpty() }
    val mime = json.optString("mime").takeIf { it.isNotEmpty() }
    val name = json.optString("name").takeIf { it.isNotEmpty() }
    val size = json.optString("size").toLongOrNull()
    val title = json.optString("title").takeIf { it.isNotEmpty() }
    val aspect = json.optString("aspect").toDoubleOrNull()
    val duration = json.optString("duration").takeIf { it.isNotEmpty() }
    return MediaInfo(path, mime, name, size, title, aspect, duration)
}

fun mediaWithTitle(data: String?, title: String): String {
    val json =
        runCatching { JSONObject(data.orEmpty().ifBlank { "{}" }) }.getOrDefault(JSONObject())
    if (title.isBlank()) json.remove("title") else json.put("title", title)
    return json.toString()
}

fun contactInfo(data: String?): ContactInfo? {
    val json = jsonObject(data) ?: return null
    return ContactInfo(
        name = json.optString("name").takeIf { it.isNotEmpty() },
        firstName = json.optString("first").takeIf { it.isNotEmpty() },
        lastName = json.optString("last").takeIf { it.isNotEmpty() },
        phones = strings(json.optJSONArray("phones")),
        emails = strings(json.optJSONArray("emails")),
        addresses = strings(json.optJSONArray("addresses")),
    )
}

fun contactData(info: ContactInfo): String =
    JSONObject()
        .put("name", info.name.orEmpty())
        .put("first", info.firstName.orEmpty())
        .put("last", info.lastName.orEmpty())
        .put("phones", JSONArray(info.phones))
        .put("emails", JSONArray(info.emails))
        .put("addresses", JSONArray(info.addresses))
        .toString()

fun contactText(info: ContactInfo): String =
    "DND|#contact|${info.name.orEmpty()}|${info.firstName.orEmpty()}|${info.lastName.orEmpty()}|${info.phones.joinToString("|")}"

fun locationInfo(data: String?): LocationInfo? {
    val json = jsonObject(data) ?: return null
    val lat = json.optString("lat").toDoubleOrNull() ?: return null
    val lng = json.optString("lng").toDoubleOrNull() ?: return null
    return LocationInfo(lat, lng)
}

fun locationData(lat: Double, lng: Double): String =
    JSONObject().put("lat", lat).put("lng", lng).toString()

fun replyInfo(data: String?): ReplyInfo? {
    val json = jsonObject(data) ?: return null
    val reply = json.optJSONObject("reply_to") ?: return null
    val id = reply.optString("id").takeIf { it.isNotEmpty() } ?: return null
    return ReplyInfo(id, reply.optString("text"), reply.optInt("type", ITEM_TEXT))
}

fun replyPreview(item: NoteItem): String {
    val media = mediaInfo(item.data)
    val contact = contactInfo(item.data)
    return when (item.type) {
        ITEM_IMAGE,
        ITEM_VIDEO,
        ITEM_AUDIO,
        ITEM_DOCUMENT -> media?.title?.takeIf { it.isNotBlank() } ?: typeLabel(item.type)
        ITEM_CONTACT -> contact?.name?.takeIf { it.isNotBlank() } ?: typeLabel(item.type)
        ITEM_LOCATION -> typeLabel(item.type)
        else -> item.text.trim()
    }.take(160)
}

fun replyJson(item: NoteItem): JSONObject =
    JSONObject().put("id", item.id).put("text", replyPreview(item)).put("type", item.type)

fun groupShowDateTime(data: String?): Boolean {
    val json = jsonObject(data) ?: return true
    val value = json.optString("date_time")
    if (value.isEmpty()) return true
    return value != "0" && value != "false"
}

fun groupNoteBorder(data: String?): Boolean {
    val json = jsonObject(data) ?: return true
    val value = json.optString("note_border")
    if (value.isEmpty()) return true
    return value != "0" && value != "false"
}

fun groupTaskMode(data: String?): Boolean {
    val json = jsonObject(data) ?: return false
    val value = json.optString("task_mode")
    return value == "1" || value == "true"
}

fun groupDataWith(
    existing: String?,
    dateTime: Boolean?,
    noteBorder: Boolean?,
    taskMode: Boolean? = null,
): String {
    val json =
        runCatching { JSONObject(existing.orEmpty().ifBlank { "{}" }) }.getOrDefault(JSONObject())
    if (dateTime != null) json.put("date_time", if (dateTime) 1 else 0)
    if (noteBorder != null) json.put("note_border", if (noteBorder) 1 else 0)
    if (taskMode != null) json.put("task_mode", if (taskMode) 1 else 0)
    return json.toString()
}

fun activeItems(items: List<NoteItem>): List<NoteItem> = items.filter { !it.archived }

data class DateSectionUi(val dateKey: String, val title: String, val items: List<NoteItem>)

fun sectionItems(items: List<NoteItem>): List<DateSectionUi> {
    val groups = linkedMapOf<String, Pair<Long, MutableList<NoteItem>>>()
    for (item in items) {
        val time = if (item.at > 0) item.at else item.updatedAt
        val key = dateKey(time)
        val existing = groups[key]
        if (existing == null) {
            groups[key] = time to mutableListOf(item)
        } else {
            existing.second.add(item)
        }
    }
    return groups.map { (key, value) -> DateSectionUi(key, dateTitle(value.first), value.second) }
}

fun groupSummary(group: Group): String = group.data.orEmpty()
