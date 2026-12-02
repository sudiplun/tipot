package com.sudiplun.notes.core

/**
 * Wire-compatible ports of the Dart enums in `lib/utils/enums.dart`.
 *
 * The int/string values below are part of the sync and SQLite on-disk format.
 * Never derive them from ordinal(): e.g. SyncChangeTask declaration order in
 * Dart differs from its numeric order.
 */

enum class PageType {
    SETTINGS, CATEGORIES, ADD_EDIT_CATEGORY, ADD_EDIT_GROUP, ITEMS, EDIT_NOTE,
    ARCHIVE, STARRED, SEARCH, MEDIA_VIEWER, USER_TASK, PLAN_STATUS, SIGN_IN,
    SELECT_KEY_TYPE, ACCESS_KEY, ACCESS_KEY_INPUT, ACCESS_KEY_CREATE,
    PASSWORD_INPUT, PASSWORD_CREATE, DEVICES,
}

enum class ItemType(val value: Int) {
    TEXT(100_000),
    IMAGE(110_000),
    VIDEO(120_000),
    AUDIO(130_000),
    DOCUMENT(140_000),
    LOCATION(150_000),
    CONTACT(160_000),
    DATE(170_000),
    TASK(180_000),
    COMPLETED_TASK(180_010);

    companion object {
        fun fromValue(value: Int?): ItemType? = entries.firstOrNull { it.value == value }
    }
}

enum class ExecutionStatus { FAILURE, SUCCESS }

enum class ExecutionMode(val string: String) {
    APP_FOREGROUND("AppForground"), // sic: matches the Dart source
    APP_BACKGROUND("AppBackground"),
    FCM_BACKGROUND("FcmBackground"),
}

enum class AppTask {
    REGISTER_DEVICE, CHECK_ENCRYPTION_KEYS, PUSH_LOCAL_CONTENT,
    CHECK_CLOUD_SYNC, SIGN_OUT,
}

/** Keys written to the `setting` and `preferences` tables. */
enum class AppString(val string: String) {
    APP_NAME("app_name"),
    DEVICE_ID("device_id"),
    FCM_ID("fcm_id"),
    LOCALE("app_locale"),
    INSTALLED_AT("installed_at"),
    REVIEW_DIALOG_SHOWN("review_dialog_shown"),
    DEVICE_REGISTERED("device_registered"),
    LOGGING_ENABLED("logging_enabled"),
    DATA_SEEDING("data_seeded"),
    TIME_FORMAT("time_format"),
    SIMULATE_TESTING("simulate_testing"),
    AUTO_OPEN_GROUP("auto_open_group"),
    SUPABASE_INITIALIZED("supabase_initialized"),
    HAS_VALID_PLAN("has_valid_plan"),
    PLAN_STORAGE_FULL("rc_plan_full"),
    PLAN_RC_ID("plan_rc_id"),
    SIGNED_IN("signed_in"),
    SIGNED_IN_EMAIL("signed_in_email"),
    OTP_SENT_TO("otp_sent_to"),
    OTP_SENT_AT("otp_sent_at"),
    ENCRYPTION_KEY_TYPE("encryption_key_type"),
    HAS_ENCRYPTION_KEYS("has_encryption_keys"),
    SYNC_IN_PROGRESS("sync_in_progress"),
    PUSHED_LOCAL_CONTENT_FOR_SYNC("pushed_local_content_for_sync"),
    LAST_CHANGES_FETCHED_AT("last_changes_fetched_at"),
    HIDE_SYNC_BUTTON("hide_sync_button"),
    KEY("key"),
    NONCE("nonce"),
    ENCRYPTED("encrypted"),
    DECRYPTED("decrypted"),
    KEY_CIPHER("key_cipher"),
    KEY_NONCE("key_nonce"),
    CIPHER_TEXT("cipher_text"),
    CIPHER_NONCE("cipher_nonce"),
    DEBUG_CIPHER_DATA("debug_cipher_data");

    companion object {
        fun fromString(value: String?): AppString? = entries.firstOrNull { it.string == value }
    }
}

/** Stored in `change.type`. Values are explicit, not ordinals. */
enum class SyncChangeTask(val value: Int) {
    DELETE(0),
    PUSH_MAP(10),
    PUSH_FILE(20),
    PUSH_MAP_THUMBNAIL_FILE(30),
    PUSH_MAP_FILE(40),
    PUSH_THUMBNAIL_FILE(50),
    PUSH_MAP_THUMBNAIL(60),
    PUSH_THUMBNAIL(70),
    FETCH_THUMBNAIL(80),
    FETCH_THUMBNAIL_FILE(90),
    FETCH_FILE(100),
    PUSH_MAP_DELETE_THUMBNAIL_FILE(110),
    PUSH_MAP_DELETE_THUMBNAIL(120),
    DELETE_THUMBNAIL_FILE(130),
    DELETE_THUMBNAIL(140);

    companion object {
        fun fromValue(value: Int?): SyncChangeTask? = entries.firstOrNull { it.value == value }
    }
}

/** Persisted in the row `state` columns. */
enum class SyncState(val value: Int) {
    INITIAL(0),
    UPLOADING(10),
    UPLOADED(20),
    DOWNLOADING(30),
    DOWNLOADED(40),
    DOWNLOADABLE(50);

    companion object {
        fun fromValue(value: Int?): SyncState? = entries.firstOrNull { it.value == value }
    }
}

enum class FtsTokenizer { UNICODE61, TRIGRAM }
enum class FtsModule { FTS4, FTS5, NONE }
enum class FtsBackend { FTS5, FTS4, PLAIN }
