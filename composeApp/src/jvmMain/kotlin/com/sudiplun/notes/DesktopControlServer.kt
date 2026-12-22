package com.sudiplun.notes

import com.sudiplun.notes.account.AccountUiState
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.model.Group
import com.sudiplun.notes.core.model.Item
import com.sudiplun.notes.sync.NotesStore
import com.sudiplun.notes.sync.SyncStatus
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.Executors
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

object DesktopPaths {
    val stateDir: File
        get() {
            val base =
                System.getenv("XDG_STATE_HOME")?.takeIf { it.isNotBlank() }
                    ?: File(System.getProperty("user.home"), ".local/state").path
            return File(base, "tipot")
        }

    val socketFile: File
        get() = File(stateDir, "tipot.sock")

    val statusFile: File
        get() = File(stateDir, "sync-status.json")

    fun ensureStateDir(): File = stateDir.apply { mkdirs() }
}

class InstanceLock
private constructor(private val channel: FileChannel, private val lock: FileLock) : AutoCloseable {
    override fun close() {
        runCatching { lock.release() }
        runCatching { channel.close() }
    }

    companion object {
        fun tryAcquire(): InstanceLock? {
            val dir = DesktopPaths.ensureStateDir()
            val channel =
                FileChannel.open(
                    File(dir, "instance.lock").toPath(),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                )
            val lock = runCatching { channel.tryLock() }.getOrNull()
            if (lock == null) {
                runCatching { channel.close() }
                return null
            }
            return InstanceLock(channel, lock)
        }
    }
}

class DesktopControlServer(
    private val scope: CoroutineScope,
    private val services: AppServices,
    private val onQuit: () -> Unit = {},
    private val background: Boolean = false,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var serverChannel: ServerSocketChannel? = null
    private val executor = Executors.newCachedThreadPool()
    private var statusJob: Job? = null
    @Volatile private var stopped = false

    fun start() {
        DesktopPaths.ensureStateDir()
        val socket = DesktopPaths.socketFile
        runCatching { socket.delete() }
        val channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
        channel.bind(UnixDomainSocketAddress.of(socket.toPath()))
        serverChannel = channel
        writeStatusFile()
        statusJob =
            scope.launch(Dispatchers.IO) {
                val container = services.sync
                if (container == null) return@launch
                val accountState = services.account?.state
                if (accountState == null) {
                    container.status.collect { writeStatusFile() }
                } else {
                    combine(container.status, accountState) { _, _ -> Unit }
                        .collect { writeStatusFile() }
                }
            }
        scope.launch(Dispatchers.IO) {
            while (!stopped) {
                val client = runCatching { channel.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client) }
            }
        }
    }

    fun stop() {
        if (stopped) return
        stopped = true
        statusJob?.cancel()
        statusJob = null
        runCatching { serverChannel?.close() }
        serverChannel = null
        executor.shutdownNow()
        runCatching { DesktopPaths.socketFile.delete() }
        runCatching { DesktopPaths.statusFile.delete() }
    }

    private fun handleClient(client: SocketChannel) {
        var quit = false
        try {
            client.use { channel ->
                val line = readLine(channel) ?: return
                val (response, shouldQuit) = runBlocking { handleRequest(line) }
                quit = shouldQuit
                writeLine(channel, response)
            }
        } catch (_: Throwable) {} finally {
            if (quit) requestQuit()
        }
    }

    private fun requestQuit() {
        if (background) {
            stop()
            onQuit()
            exitProcess(0)
        } else {
            scope.launch { onQuit() }
        }
    }

    private fun readLine(client: SocketChannel): String? {
        val out = ByteArrayOutputStream()
        val buffer = ByteBuffer.allocate(8192)
        while (out.size() <= MAX_REQUEST_BYTES) {
            buffer.clear()
            val read = client.read(buffer)
            if (read < 0) break
            buffer.flip()
            while (buffer.hasRemaining()) {
                val byte = buffer.get()
                if (byte == '\n'.code.toByte()) {
                    return out.toString(StandardCharsets.UTF_8)
                }
                out.write(byte.toInt())
            }
        }
        return if (out.size() > 0) out.toString(StandardCharsets.UTF_8) else null
    }

    private fun writeLine(client: SocketChannel, text: String) {
        val buffer = ByteBuffer.wrap((text + "\n").toByteArray(StandardCharsets.UTF_8))
        while (buffer.hasRemaining()) client.write(buffer)
    }

    private suspend fun handleRequest(request: String): Pair<String, Boolean> {
        val parsed =
            runCatching { json.parseToJsonElement(request).jsonObject }.getOrNull()
                ?: return errorJson("bad_request") to false
        val cmd = parsed.string("cmd") ?: return errorJson("bad_request") to false
        return when (cmd) {
            "status" -> okJson("status" to statusJson()) to false
            "sync" -> syncResponse() to false
            "list" -> listResponse(parsed) to false
            "groups" -> groupsResponse() to false
            "create" -> createResponse(parsed) to false
            "update" -> updateResponse(parsed) to false
            "delete" -> deleteResponse(parsed) to false
            "complete" -> completeResponse(parsed) to false
            "quit" -> okJson() to true
            else -> errorJson("unknown_command") to false
        }
    }

    private fun statusJson(): JsonObject {
        val container = services.sync
        val status = container?.status?.value ?: SyncStatus()
        val accountState = services.account?.state?.value
        return buildJsonObject {
            put("appRunning", true)
            put("configured", container != null)
            put("signedIn", accountState is AccountUiState.Ready)
            put("running", status.running)
            status.lastSyncedAt?.let { put("lastSyncedAt", it) } ?: put("lastSyncedAt", JsonNull)
            put("pendingChanges", status.pendingChanges)
            put("error", status.error)
            put("offline", status.offline)
            put("accountState", accountState?.let { it::class.simpleName })
            put("updatedAt", System.currentTimeMillis())
        }
    }

    private fun writeStatusFile() {
        runCatching {
            val dir = DesktopPaths.ensureStateDir()
            val tmp = File(dir, "sync-status.json.tmp")
            tmp.writeText(statusJson().toString())
            Files.move(
                tmp.toPath(),
                DesktopPaths.statusFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private suspend fun syncResponse(): String {
        val container = services.sync ?: return errorJson("not_configured")
        return runCatching {
                container.syncOnce()
                writeStatusFile()
                okJson("status" to statusJson())
            }
            .getOrElse { errorJson("sync_failed", it.message ?: it::class.simpleName) }
    }

    private suspend fun listResponse(request: JsonObject): String {
        val notes = services.sync?.notes ?: return errorJson("not_configured")
        val groupId = request.string("groupId")
        return runCatching {
                withContext(Dispatchers.IO) {
                    val groups = activeGroups(notes)
                    val titles = groups.associate { (it.id ?: "") to it.title }
                    val items = if (groupId != null) notes.items(groupId) else notes.recentItems()
                    val filtered =
                        items.filter { it.archivedAt == 0L && isTextItem(it) }.take(MAX_ITEMS)
                    val defaultGroup = pickDefaultGroup(groups)
                    okJson(
                        "defaultGroupId" to
                            (defaultGroup?.id?.let { JsonPrimitive(it) } ?: JsonNull),
                        "defaultGroupTitle" to
                            (defaultGroup?.title?.let { JsonPrimitive(it) } ?: JsonNull),
                        "groups" to groupsJson(groups),
                        "items" to
                            buildJsonArray {
                                filtered.forEach { add(itemJson(it, titles[it.groupId])) }
                            },
                    )
                }
            }
            .getOrElse { errorJson("list_failed", it.message ?: it::class.simpleName) }
    }

    private suspend fun groupsResponse(): String {
        val notes = services.sync?.notes ?: return errorJson("not_configured")
        return runCatching {
                withContext(Dispatchers.IO) {
                    val groups = activeGroups(notes)
                    okJson("groups" to groupsJson(groups))
                }
            }
            .getOrElse { errorJson("groups_failed", it.message ?: it::class.simpleName) }
    }

    private suspend fun createResponse(request: JsonObject): String {
        val notes = services.sync?.notes ?: return errorJson("not_configured")
        val text = request.string("text")?.trim()
        if (text.isNullOrEmpty()) return errorJson("empty_text")
        if (text.length > MAX_TEXT_LENGTH) return errorJson("text_too_long")
        val type = if (request.string("type") == "task") ItemType.TASK else ItemType.TEXT
        return runCatching {
                withContext(Dispatchers.IO) {
                    val requestedGroupId = request.string("groupId")?.takeIf { it.isNotBlank() }
                    val group =
                        if (requestedGroupId != null) {
                            activeGroups(notes).firstOrNull { it.id == requestedGroupId }
                                ?: return@withContext errorJson("group_not_found")
                        } else {
                            ensureDefaultGroup(notes)
                        }
                    val groupId =
                        group.id?.takeIf { it.isNotBlank() }
                            ?: return@withContext errorJson("no_group")
                    val item = notes.createItem(groupId = groupId, text = text, type = type)
                    okJson(
                        "item" to itemJson(item, group.title),
                        "groupId" to JsonPrimitive(groupId),
                    )
                }
            }
            .getOrElse { errorJson("create_failed", it.message ?: it::class.simpleName) }
    }

    private suspend fun updateResponse(request: JsonObject): String {
        val notes = services.sync?.notes ?: return errorJson("not_configured")
        val id = request.string("id") ?: return errorJson("missing_id")
        val text = request.string("text")?.trim()
        if (text.isNullOrEmpty()) return errorJson("empty_text")
        if (text.length > MAX_TEXT_LENGTH) return errorJson("text_too_long")
        return runCatching {
                withContext(Dispatchers.IO) {
                    val updated =
                        notes.updateItem(id, text) ?: return@withContext errorJson("not_found")
                    okJson("item" to itemJson(updated, groupTitle(notes, updated.groupId)))
                }
            }
            .getOrElse { errorJson("update_failed", it.message ?: it::class.simpleName) }
    }

    private suspend fun deleteResponse(request: JsonObject): String {
        val notes = services.sync?.notes ?: return errorJson("not_configured")
        val id = request.string("id") ?: return errorJson("missing_id")
        return runCatching {
                withContext(Dispatchers.IO) {
                    notes.deleteItem(id) ?: return@withContext errorJson("not_found")
                    okJson()
                }
            }
            .getOrElse { errorJson("delete_failed", it.message ?: it::class.simpleName) }
    }

    private suspend fun completeResponse(request: JsonObject): String {
        val notes = services.sync?.notes ?: return errorJson("not_configured")
        val id = request.string("id") ?: return errorJson("missing_id")
        val completed = request.bool("completed") ?: return errorJson("missing_completed")
        return runCatching {
                withContext(Dispatchers.IO) {
                    val updated =
                        notes.setItemCompleted(id, completed)
                            ?: return@withContext errorJson("not_found")
                    okJson("item" to itemJson(updated, groupTitle(notes, updated.groupId)))
                }
            }
            .getOrElse { errorJson("complete_failed", it.message ?: it::class.simpleName) }
    }

    private suspend fun activeGroups(notes: NotesStore): List<Group> {
        val dndIds = notes.dndGroups().mapNotNull { it.id }.toSet()
        return notes.activeGroups().filter { it.id !in dndIds }
    }

    private fun pickDefaultGroup(groups: List<Group>): Group? = groups.maxByOrNull { it.updatedAt }

    private suspend fun ensureDefaultGroup(notes: NotesStore): Group {
        pickDefaultGroup(activeGroups(notes))?.let {
            return it
        }
        val categoryId =
            notes.categories().firstOrNull { it.id.isNotBlank() }?.id
                ?: notes.createCategory("Notes").id
        return notes.createGroup(categoryId, "Notes")
    }

    private suspend fun groupTitle(notes: NotesStore, groupId: String): String? =
        activeGroups(notes).firstOrNull { it.id == groupId }?.title

    private fun isTextItem(item: Item): Boolean =
        item.type == ItemType.TEXT ||
            item.type == ItemType.TASK ||
            item.type == ItemType.COMPLETED_TASK

    private fun itemJson(item: Item, groupTitle: String?): JsonObject = buildJsonObject {
        put("id", item.id ?: "")
        put("groupId", item.groupId)
        put("text", item.text)
        put(
            "type",
            when (item.type) {
                ItemType.TASK -> "task"
                ItemType.COMPLETED_TASK -> "completed_task"
                ItemType.TEXT -> "text"
                else -> item.type.name.lowercase()
            },
        )
        put("completed", item.type == ItemType.COMPLETED_TASK)
        put("starred", item.starred)
        put("pinned", item.pinned)
        put("at", item.at)
        put("updatedAt", item.updatedAt)
        if (groupTitle != null) put("groupTitle", groupTitle)
    }

    private fun groupsJson(groups: List<Group>): JsonElement = buildJsonArray {
        groups.forEach { group ->
            add(
                buildJsonObject {
                    put("id", group.id ?: "")
                    put("title", group.title)
                    put("categoryId", group.categoryId)
                    put("updatedAt", group.updatedAt)
                }
            )
        }
    }

    private fun JsonObject.string(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.bool(name: String): Boolean? =
        (this[name] as? JsonPrimitive)?.booleanOrNull

    private fun okJson(vararg pairs: Pair<String, JsonElement>): String =
        buildJsonObject {
                put("ok", true)
                pairs.forEach { (key, value) -> put(key, value) }
            }
            .toString()

    private fun errorJson(code: String, message: String? = null): String =
        buildJsonObject {
                put("ok", false)
                put("error", code)
                if (message != null) put("message", message)
            }
            .toString()

    companion object {
        private const val MAX_REQUEST_BYTES = 1_000_000

        private const val MAX_TEXT_LENGTH = 10_000

        private const val MAX_ITEMS = 100
    }
}
