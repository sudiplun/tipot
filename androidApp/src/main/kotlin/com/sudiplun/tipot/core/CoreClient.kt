package com.sudiplun.tipot.core

import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class ApiException(message: String) : Exception(message)

data class ServerKeys(val id: String, val cipher: String, val nonce: String, val salt: String?)

data class OnboardingStep(val kind: String, val keys: ServerKeys?)

data class Outcome(val kind: String, val reason: String?)

data class PlanStatus(
    val usedStorageBytes: Long,
    val totalStorageBytes: Long,
    val hasPlan: Boolean,
    val planExpired: Boolean,
    val keyType: String?,
)

data class SyncStatus(
    val running: Boolean,
    val lastSyncedAt: Long?,
    val pendingChanges: Int,
    val error: String?,
    val offline: Boolean,
)

data class SyncResult(val pushed: Int, val applied: Int, val failed: Int, val status: SyncStatus)

data class Category(
    val id: String,
    val title: String,
    val color: String,
    val position: Int,
    val archived: Boolean,
    val trashed: Boolean = false,
)

data class Group(
    val id: String,
    val categoryId: String,
    val title: String,
    val color: String,
    val position: Int,
    val pinned: Boolean,
    val archived: Boolean,
    val data: String?,
    val state: Int,
    val trashed: Boolean = false,
)

data class NoteItem(
    val id: String,
    val groupId: String,
    val text: String,
    val starred: Boolean,
    val pinned: Boolean,
    val type: Int,
    val archived: Boolean,
    val updatedAt: Long,
    val data: String?,
    val state: Int,
    val at: Long,
    val thumbnail: String?,
    val trashed: Boolean = false,
) {
    val isTask: Boolean
        get() = type == 180000 || type == 180010

    val isCompletedTask: Boolean
        get() = type == 180010
}

data class PreviewRow(val groupId: String, val text: String, val type: Int)

data class TrashData(
    val categories: List<Category>,
    val groups: List<Group>,
    val items: List<NoteItem>,
)

data class Device(val id: String, val title: String, val lastAt: Long, val status: Int)

data class AccessKeyInfo(val words: String, val available: Boolean)

data class LockAnswer(val ok: Boolean, val waitSeconds: Int)

data class BackupResult(val path: String?)

class CoreClient(private val baseUrl: String = "http://127.0.0.1:8787") {
    private val timeoutMillis = 30_000
    private val networkTimeoutMillis = 150_000
    private val transferTimeoutMillis = 1_800_000

    private fun readTimeout(path: String): Int =
        when {
            path.startsWith("/v1/sync/trigger") ||
                path.startsWith("/v1/media/") ||
                path.startsWith("/v1/backup/") ||
                path == "/v1/auth/signout" -> transferTimeoutMillis
            path.startsWith("/v1/auth/") || path.startsWith("/v1/account/") -> networkTimeoutMillis
            else -> timeoutMillis
        }

    private fun request(method: String, path: String, body: JSONObject? = null): String =
        try {
            send(method, path, body)
        } catch (error: SocketTimeoutException) {
            throw ApiException("The server took too long to answer. Try again.")
        }

    private fun send(method: String, path: String, body: JSONObject?): String {
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = timeoutMillis
        connection.readTimeout = readTimeout(path)
        connection.setRequestProperty("Accept", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val message =
                runCatching { JSONObject(text).optString("error") }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() } ?: "request failed ($code)"
            throw ApiException(message)
        }
        return text
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun parseOutcome(text: String): Outcome {
        val json = JSONObject(text)
        return Outcome(json.optString("kind"), json.optString("reason").takeIf { it.isNotEmpty() })
    }

    private fun parseKeys(json: JSONObject): ServerKeys =
        ServerKeys(
            id = json.optString("id"),
            cipher = json.optString("cipher"),
            nonce = json.optString("nonce"),
            salt =
                if (json.isNull("salt")) null else json.optString("salt").takeIf { it.isNotEmpty() },
        )

    private fun keysJson(keys: ServerKeys): JSONObject {
        val json =
            JSONObject().put("id", keys.id).put("cipher", keys.cipher).put("nonce", keys.nonce)
        if (keys.salt != null) json.put("salt", keys.salt)
        return json
    }

    private fun parseStep(text: String): OnboardingStep {
        val json = JSONObject(text)
        val keys = json.optJSONObject("keys")?.let(::parseKeys)
        return OnboardingStep(json.getString("kind"), keys)
    }

    private fun parseStatus(json: JSONObject): SyncStatus =
        SyncStatus(
            running = json.optBoolean("running"),
            lastSyncedAt = if (json.isNull("lastSyncedAt")) null else json.optLong("lastSyncedAt"),
            pendingChanges = json.optInt("pendingChanges"),
            error =
                if (json.isNull("error")) null
                else json.optString("error").takeIf { it.isNotEmpty() },
            offline = json.optBoolean("offline"),
        )

    private fun parseCategory(json: JSONObject): Category =
        Category(
            id = json.optString("id"),
            title = json.optString("title"),
            color = json.optString("color"),
            position = json.optInt("position"),
            archived = json.optLong("archived_at") > 0,
            trashed = json.optLong("trashed_at") > 0,
        )

    private fun parseGroup(json: JSONObject): Group =
        Group(
            id = json.optString("id"),
            categoryId = json.optString("category_id"),
            title = json.optString("title"),
            color = json.optString("color"),
            position = json.optInt("position"),
            pinned = json.optInt("pinned") == 1,
            archived = json.optLong("archived_at") > 0,
            trashed = json.optLong("trashed_at") > 0,
            data =
                if (json.isNull("data")) null
                else json.optString("data").takeIf { it.isNotEmpty() },
            state = json.optInt("state"),
        )

    private fun parseItem(json: JSONObject): NoteItem =
        NoteItem(
            id = json.optString("id"),
            groupId = json.optString("group_id"),
            text = json.optString("text"),
            starred = json.optInt("starred") == 1,
            pinned = json.optInt("pinned") == 1,
            type = json.optInt("type", 100000),
            archived = json.optLong("archived_at") > 0,
            trashed = json.optLong("trashed_at") > 0,
            updatedAt = json.optLong("updated_at"),
            data =
                if (json.isNull("data")) null
                else json.optString("data").takeIf { it.isNotEmpty() },
            state = json.optInt("state"),
            at = json.optLong("at"),
            thumbnail =
                if (json.isNull("thumbnail")) null
                else json.optString("thumbnail").takeIf { it.isNotEmpty() },
        )

    private fun parseCategories(text: String): List<Category> {
        val array = JSONArray(text)
        return (0 until array.length()).map { parseCategory(array.getJSONObject(it)) }
    }

    private fun parseGroups(text: String): List<Group> {
        val array = JSONArray(text)
        return (0 until array.length()).map { parseGroup(array.getJSONObject(it)) }
    }

    private fun parseItems(text: String): List<NoteItem> {
        val array = JSONArray(text)
        return (0 until array.length()).map { parseItem(array.getJSONObject(it)) }
    }

    private fun parsePreviews(text: String): Map<String, PreviewRow> {
        val array = JSONArray(text)
        val rows = mutableMapOf<String, PreviewRow>()
        for (index in 0 until array.length()) {
            val json = array.optJSONObject(index) ?: continue
            val groupId = json.optString("group_id")
            if (groupId.isEmpty()) continue
            rows[groupId] = PreviewRow(groupId, json.optString("text"), json.optInt("type", 100000))
        }
        return rows
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    suspend fun step(): OnboardingStep = io { parseStep(request("GET", "/v1/account/step")) }

    suspend fun signIn(email: String, password: String): Outcome = io {
        parseOutcome(
            request(
                "POST",
                "/v1/auth/signin",
                JSONObject().put("email", email).put("password", password),
            )
        )
    }

    suspend fun signUp(email: String, password: String): Outcome = io {
        parseOutcome(
            request(
                "POST",
                "/v1/auth/signup",
                JSONObject().put("email", email).put("password", password),
            )
        )
    }

    suspend fun signInWithGoogle(idToken: String): Outcome = io {
        parseOutcome(request("POST", "/v1/auth/google", JSONObject().put("idToken", idToken)))
    }

    suspend fun verifyOtp(email: String, token: String, purpose: String): Outcome = io {
        parseOutcome(
            request(
                "POST",
                "/v1/auth/verify",
                JSONObject().put("email", email).put("token", token).put("purpose", purpose),
            )
        )
    }

    suspend fun resendSignUpOtp(email: String): Outcome = io {
        parseOutcome(request("POST", "/v1/auth/resend", JSONObject().put("email", email)))
    }

    suspend fun sendPasswordResetOtp(email: String): Outcome = io {
        parseOutcome(request("POST", "/v1/auth/reset", JSONObject().put("email", email)))
    }

    suspend fun signOut(keepNotes: Boolean) = io {
        request("POST", "/v1/auth/signout", JSONObject().put("keepNotes", keepNotes))
    }

    suspend fun lockEnabled(): Boolean = io {
        JSONObject(request("GET", "/v1/lock")).optBoolean("enabled")
    }

    suspend fun setLockPin(pin: String) = io {
        request("PUT", "/v1/lock", JSONObject().put("pin", pin))
        Unit
    }

    suspend fun checkLockPin(pin: String): LockAnswer = lockAnswer("/v1/lock/check", pin)

    suspend fun removeLockPin(pin: String): LockAnswer = lockAnswer("/v1/lock/remove", pin)

    private suspend fun lockAnswer(path: String, pin: String): LockAnswer = io {
        val json = JSONObject(request("POST", path, JSONObject().put("pin", pin)))
        LockAnswer(json.optBoolean("ok"), json.optInt("waitSeconds"))
    }

    suspend fun keptEmail(): String = io {
        JSONObject(request("GET", "/v1/account/email")).optString("keptEmail")
    }

    suspend fun registerDevice(title: String): Outcome = io {
        parseOutcome(
            request("POST", "/v1/account/register", JSONObject().put("deviceTitle", title))
        )
    }

    suspend fun createAccessKey(): String = io {
        JSONObject(request("POST", "/v1/account/keys/access", JSONObject())).optString("words")
    }

    suspend fun createPasswordKey(password: String): Boolean = io {
        JSONObject(
                request("POST", "/v1/account/keys/password", JSONObject().put("password", password))
            )
            .optBoolean("ok")
    }

    suspend fun unlockWithPassword(password: String, keys: ServerKeys): Boolean = io {
        JSONObject(
                request(
                    "POST",
                    "/v1/account/unlock/password",
                    JSONObject().put("password", password).put("keys", keysJson(keys)),
                )
            )
            .optBoolean("ok")
    }

    suspend fun unlockWithAccessKey(words: String, keys: ServerKeys): Boolean = io {
        JSONObject(
                request(
                    "POST",
                    "/v1/account/unlock/access-key",
                    JSONObject().put("words", words).put("keys", keysJson(keys)),
                )
            )
            .optBoolean("ok")
    }

    suspend fun email(): String = io {
        JSONObject(request("GET", "/v1/account/email")).optString("email")
    }

    suspend fun plan(): PlanStatus = io {
        val json = JSONObject(request("GET", "/v1/account/plan"))
        PlanStatus(
            usedStorageBytes = json.optLong("usedStorageBytes"),
            totalStorageBytes = json.optLong("totalStorageBytes"),
            hasPlan = json.optBoolean("hasPlan"),
            planExpired = json.optBoolean("planExpired"),
            keyType = if (json.isNull("keyType")) null else json.optString("keyType"),
        )
    }

    suspend fun triggerSync(): SyncResult = io {
        val json = JSONObject(request("POST", "/v1/sync/trigger", JSONObject()))
        val summary = json.optJSONObject("summary")
        SyncResult(
            pushed = summary?.optInt("pushed") ?: 0,
            applied = summary?.optInt("applied") ?: 0,
            failed = summary?.optInt("failed") ?: 0,
            status = parseStatus(json.optJSONObject("status") ?: JSONObject()),
        )
    }

    suspend fun syncStatus(): SyncStatus = io {
        parseStatus(JSONObject(request("GET", "/v1/sync/status")))
    }

    suspend fun categories(): List<Category> = io {
        parseCategories(request("GET", "/v1/notes/categories"))
    }

    suspend fun createCategory(title: String): Category = io {
        parseCategory(
            JSONObject(request("POST", "/v1/notes/categories", JSONObject().put("title", title)))
        )
    }

    suspend fun updateCategory(id: String, title: String, color: String): Category = io {
        parseCategory(
            JSONObject(
                request(
                    "PUT",
                    "/v1/notes/categories/" + encode(id),
                    JSONObject().put("title", title).put("color", color),
                )
            )
        )
    }

    suspend fun archiveCategory(id: String): Category = io {
        parseCategory(
            JSONObject(
                request("POST", "/v1/notes/categories/" + encode(id) + "/archive", JSONObject())
            )
        )
    }

    suspend fun restoreCategory(id: String): Category = io {
        parseCategory(
            JSONObject(
                request("POST", "/v1/notes/categories/" + encode(id) + "/restore", JSONObject())
            )
        )
    }

    suspend fun trashCategory(id: String): Category = io {
        parseCategory(
            JSONObject(
                request("POST", "/v1/notes/categories/" + encode(id) + "/trash", JSONObject())
            )
        )
    }

    suspend fun untrashCategory(id: String): Category = io {
        parseCategory(
            JSONObject(
                request("POST", "/v1/notes/categories/" + encode(id) + "/untrash", JSONObject())
            )
        )
    }

    suspend fun deleteCategory(id: String) {
        io { request("DELETE", "/v1/notes/categories/" + encode(id)) }
    }

    suspend fun groups(categoryId: String): List<Group> = io {
        parseGroups(request("GET", "/v1/notes/groups?category_id=" + encode(categoryId)))
    }

    suspend fun createGroup(categoryId: String, title: String, color: String? = null): Group = io {
        val body = JSONObject().put("categoryId", categoryId).put("title", title)
        if (color != null) body.put("color", color)
        parseGroup(JSONObject(request("POST", "/v1/notes/groups", body)))
    }

    suspend fun updateGroup(
        id: String,
        title: String,
        categoryId: String,
        color: String,
        data: String? = null,
    ): Group = io {
        val body =
            JSONObject().put("title", title).put("categoryId", categoryId).put("color", color)
        if (data != null) body.put("data", data)
        parseGroup(JSONObject(request("PUT", "/v1/notes/groups/" + encode(id), body)))
    }

    suspend fun archiveGroup(id: String): Group = io {
        parseGroup(
            JSONObject(request("POST", "/v1/notes/groups/" + encode(id) + "/archive", JSONObject()))
        )
    }

    suspend fun restoreGroup(id: String): Group = io {
        parseGroup(
            JSONObject(request("POST", "/v1/notes/groups/" + encode(id) + "/restore", JSONObject()))
        )
    }

    suspend fun trashGroup(id: String): Group = io {
        parseGroup(
            JSONObject(request("POST", "/v1/notes/groups/" + encode(id) + "/trash", JSONObject()))
        )
    }

    suspend fun untrashGroup(id: String): Group = io {
        parseGroup(
            JSONObject(request("POST", "/v1/notes/groups/" + encode(id) + "/untrash", JSONObject()))
        )
    }

    suspend fun deleteGroup(id: String) {
        io { request("DELETE", "/v1/notes/groups/" + encode(id)) }
    }

    suspend fun items(groupId: String): List<NoteItem> = io {
        parseItems(request("GET", "/v1/notes/items?group_id=" + encode(groupId)))
    }

    suspend fun createItem(
        groupId: String,
        text: String,
        type: Int = 100000,
        data: String? = null,
        replyTo: JSONObject? = null,
    ): NoteItem = io {
        val body = JSONObject().put("groupId", groupId).put("text", text).put("type", type)
        if (data != null) body.put("data", data)
        if (replyTo != null) body.put("replyTo", replyTo)
        parseItem(JSONObject(request("POST", "/v1/notes/items", body)))
    }

    suspend fun updateItem(
        id: String,
        text: String? = null,
        data: String? = null,
        type: Int? = null,
        groupId: String? = null,
    ): NoteItem = io {
        val body = JSONObject()
        if (text != null) body.put("text", text)
        if (data != null) body.put("data", data)
        if (type != null) body.put("type", type)
        if (groupId != null) body.put("groupId", groupId)
        parseItem(JSONObject(request("PUT", "/v1/notes/items/" + encode(id), body)))
    }

    suspend fun setItemType(id: String, type: Int): NoteItem = io {
        parseItem(
            JSONObject(
                request(
                    "POST",
                    "/v1/notes/items/" + encode(id) + "/type",
                    JSONObject().put("type", type),
                )
            )
        )
    }

    suspend fun moveItem(id: String, groupId: String): NoteItem = io {
        parseItem(
            JSONObject(
                request(
                    "POST",
                    "/v1/notes/items/" + encode(id) + "/move",
                    JSONObject().put("groupId", groupId),
                )
            )
        )
    }

    suspend fun updateItemData(id: String, data: String): NoteItem = io {
        parseItem(
            JSONObject(
                request("PUT", "/v1/notes/items/" + encode(id), JSONObject().put("data", data))
            )
        )
    }

    suspend fun recent(): List<NoteItem> = io { parseItems(request("GET", "/v1/notes/recent")) }

    suspend fun dndCategoryId(): String = io {
        JSONObject(request("GET", "/v1/notes/dnd-category")).optString("id")
    }

    suspend fun reorder(kind: String, ids: List<String>) = io {
        val array = JSONArray()
        ids.forEach { array.put(it) }
        request("POST", "/v1/notes/reorder", JSONObject().put("kind", kind).put("ids", array))
    }

    suspend fun uploadMedia(
        groupId: String,
        kind: String,
        fileName: String,
        mime: String,
        bytes: ByteArray,
        title: String? = null,
        replyTo: JSONObject? = null,
    ): NoteItem = io {
        val fields = mutableMapOf("groupId" to groupId, "kind" to kind)
        if (title != null) fields["title"] = title
        if (replyTo != null) fields["replyTo"] = replyTo.toString()
        parseItem(JSONObject(upload("/v1/notes/media", fields, fileName, mime, bytes)))
    }

    private fun upload(
        path: String,
        fields: Map<String, String>,
        fileName: String,
        mime: String,
        bytes: ByteArray,
    ): String {
        val boundary = "----tipot" + System.currentTimeMillis()
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = timeoutMillis
        connection.readTimeout = timeoutMillis
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        connection.outputStream.use { output ->
            val writer = output.bufferedWriter(Charsets.UTF_8)
            fields.forEach { (key, value) ->
                writer.write("--$boundary\r\n")
                writer.write("Content-Disposition: form-data; name=\"$key\"\r\n\r\n")
                writer.write(value)
                writer.write("\r\n")
            }
            writer.write("--$boundary\r\n")
            writer.write(
                "Content-Disposition: form-data; name=\"file\"; filename=\"${fileName.replace("\"", "")}\"\r\n"
            )
            writer.write("Content-Type: $mime\r\n\r\n")
            writer.flush()
            output.write(bytes)
            output.flush()
            val ending = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            output.write(ending)
            output.flush()
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val message =
                runCatching { JSONObject(text).optString("error") }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() } ?: "request failed ($code)"
            throw ApiException(message)
        }
        return text
    }

    suspend fun starItem(id: String, starred: Boolean): NoteItem = io {
        parseItem(
            JSONObject(
                request(
                    "POST",
                    "/v1/notes/items/" + encode(id) + "/star",
                    JSONObject().put("starred", starred),
                )
            )
        )
    }

    suspend fun pinItem(id: String, pinned: Boolean): NoteItem = io {
        parseItem(
            JSONObject(
                request(
                    "POST",
                    "/v1/notes/items/" + encode(id) + "/pin",
                    JSONObject().put("pinned", pinned),
                )
            )
        )
    }

    suspend fun completeItem(id: String, completed: Boolean): NoteItem = io {
        parseItem(
            JSONObject(
                request(
                    "POST",
                    "/v1/notes/items/" + encode(id) + "/complete",
                    JSONObject().put("completed", completed),
                )
            )
        )
    }

    suspend fun archiveItem(id: String): NoteItem = io {
        parseItem(
            JSONObject(request("POST", "/v1/notes/items/" + encode(id) + "/archive", JSONObject()))
        )
    }

    suspend fun restoreItem(id: String): NoteItem = io {
        parseItem(
            JSONObject(request("POST", "/v1/notes/items/" + encode(id) + "/restore", JSONObject()))
        )
    }

    suspend fun trashItem(id: String): NoteItem = io {
        parseItem(
            JSONObject(request("POST", "/v1/notes/items/" + encode(id) + "/trash", JSONObject()))
        )
    }

    suspend fun untrashItem(id: String): NoteItem = io {
        parseItem(
            JSONObject(request("POST", "/v1/notes/items/" + encode(id) + "/untrash", JSONObject()))
        )
    }

    suspend fun deleteItem(id: String) {
        io { request("DELETE", "/v1/notes/items/" + encode(id)) }
    }

    suspend fun search(query: String): List<NoteItem> = io {
        parseItems(request("GET", "/v1/notes/search?q=" + encode(query)))
    }

    suspend fun starred(): List<NoteItem> = io { parseItems(request("GET", "/v1/notes/starred")) }

    suspend fun previews(): Map<String, PreviewRow> = io {
        parsePreviews(request("GET", "/v1/notes/previews"))
    }

    suspend fun preferences(): Map<String, String> = io {
        val json = JSONObject(request("GET", "/v1/preferences"))
        json.keys().asSequence().associateWith { json.optString(it) }
    }

    suspend fun preference(key: String): String? = io {
        try {
            request("GET", "/v1/preferences/" + encode(key))
        } catch (error: ApiException) {
            null
        }
    }

    suspend fun getPreference(key: String): String? = io {
        try {
            JSONObject(request("GET", "/v1/preferences/" + encode(key))).optString("value")
        } catch (error: ApiException) {
            null
        }
    }

    suspend fun putPreference(key: String, value: String) = io {
        request("PUT", "/v1/preferences/" + encode(key), JSONObject().put("value", value))
        Unit
    }

    suspend fun deletePreference(key: String) = io {
        request("DELETE", "/v1/preferences/" + encode(key))
        Unit
    }

    suspend fun devices(): List<Device> = io {
        val array = JSONArray(request("GET", "/v1/account/devices"))
        (0 until array.length()).map { index ->
            val json = array.getJSONObject(index)
            Device(
                id = json.optString("id"),
                title = json.optString("title"),
                lastAt = json.optLong("last_at"),
                status = json.optInt("status"),
            )
        }
    }

    suspend fun disableDevice(id: String): Boolean = io {
        JSONObject(request("POST", "/v1/account/devices/" + encode(id) + "/disable", JSONObject()))
            .optBoolean("ok")
    }

    suspend fun accessKeyWords(): AccessKeyInfo = io {
        val json = JSONObject(request("GET", "/v1/account/access-key"))
        AccessKeyInfo(json.optString("words"), json.optBoolean("available"))
    }

    suspend fun changePasswordKey(password: String): Boolean = io {
        JSONObject(
                request(
                    "POST",
                    "/v1/account/keys/password/change",
                    JSONObject().put("password", password),
                )
            )
            .optBoolean("ok")
    }

    suspend fun updatePassword(newPassword: String): Outcome = io {
        parseOutcome(
            request("POST", "/v1/auth/password", JSONObject().put("newPassword", newPassword))
        )
    }

    suspend fun createBackup(): String? = io {
        val json = JSONObject(request("POST", "/v1/backup/create", JSONObject()))
        json.optString("path").takeIf { it.isNotEmpty() }
    }

    suspend fun restoreBackup(path: String): Boolean = io {
        JSONObject(request("POST", "/v1/backup/restore", JSONObject().put("path", path)))
            .optBoolean("ok")
    }

    suspend fun mediaDownload(itemId: String, fileName: String, filePath: String): Boolean = io {
        JSONObject(
                request(
                    "POST",
                    "/v1/media/download",
                    JSONObject()
                        .put("itemId", itemId)
                        .put("fileName", fileName)
                        .put("filePath", filePath),
                )
            )
            .optBoolean("ok")
    }

    suspend fun archive(): TrashData = io {
        val json = JSONObject(request("GET", "/v1/notes/archive"))
        val categories = json.optJSONArray("categories") ?: JSONArray()
        val groups = json.optJSONArray("groups") ?: JSONArray()
        val items = json.optJSONArray("items") ?: JSONArray()
        TrashData(
            categories =
                (0 until categories.length()).map { parseCategory(categories.getJSONObject(it)) },
            groups = (0 until groups.length()).map { parseGroup(groups.getJSONObject(it)) },
            items = (0 until items.length()).map { parseItem(items.getJSONObject(it)) },
        )
    }

    suspend fun trash(): TrashData = io {
        val json = JSONObject(request("GET", "/v1/notes/trash"))
        val categories = json.optJSONArray("categories") ?: JSONArray()
        val groups = json.optJSONArray("groups") ?: JSONArray()
        val items = json.optJSONArray("items") ?: JSONArray()
        TrashData(
            categories =
                (0 until categories.length()).map { parseCategory(categories.getJSONObject(it)) },
            groups = (0 until groups.length()).map { parseGroup(groups.getJSONObject(it)) },
            items = (0 until items.length()).map { parseItem(items.getJSONObject(it)) },
        )
    }
}
