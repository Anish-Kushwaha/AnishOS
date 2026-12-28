package com.anishexperiments.anishos.kernel

import com.anishexperiments.anishos.protocol.WireCodec
import java.util.concurrent.ConcurrentHashMap

data class VfsNode(
    val path: String,
    val content: String,
    val mode: String = "0644",
    val owner: String = "root",
    val readOnly: Boolean = false,
    val modifiedAtMs: Long = System.currentTimeMillis(),
    val isVirtual: Boolean = false
)

data class TrashEntry(
    val id: String,
    val originalPath: String,
    val deletedAtMs: Long,
    val sizeBytes: Int
)

/**
 * POSIX/Linux-inspired virtual filesystem mounted inside AnishOS.
 * Includes FreeDesktop.org-style Trash / Recycle Bin under
 * /home/anish/.local/share/Trash/{files,info}, plus cp/mv/rename CRUD operations.
 */
class AnishVfs {
    private val nodes = ConcurrentHashMap<String, VfsNode>()
    private val dirs = ConcurrentHashMap.newKeySet<String>()
    private val virtualProviders = ConcurrentHashMap<String, () -> String>()

    init {
        listOf(
            "/boot", "/etc", "/proc", "/sys", "/dev", "/apps", "/vault", "/logs", "/tmp",
            "/home", "/home/anish", "/home/anish/Notes", "/home/anish/Pictures",
            "/home/anish/Downloads", "/home/anish/Scripts",
            TRASH_FILES_DIR, TRASH_INFO_DIR
        ).forEach { dirs.add(it) }
    }

    fun normalize(rawPath: String, cwd: String = "/"): String {
        val combined = if (rawPath.startsWith("/")) rawPath else if (cwd == "/") "/$rawPath" else "$cwd/$rawPath"
        val stack = ArrayDeque<String>()
        for (part in combined.split("/")) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return if (stack.isEmpty()) "/" else "/" + stack.joinToString("/")
    }

    fun mountVirtual(path: String, mode: String = "0444", provider: () -> String) {
        val norm = normalize(path)
        ensureParentDirs(norm)
        virtualProviders[norm] = provider
        nodes[norm] = VfsNode(norm, "", mode = mode, owner = "kernel", readOnly = true, isVirtual = true)
    }

    fun seed(path: String, content: String, mode: String = "0644", owner: String = "root", readOnly: Boolean = false) {
        val norm = normalize(path)
        ensureParentDirs(norm)
        nodes[norm] = VfsNode(norm, content, mode = mode, owner = owner, readOnly = readOnly)
    }

    fun exists(path: String, cwd: String = "/"): Boolean {
        val norm = normalize(path, cwd)
        return norm == "/" || dirs.contains(norm) || nodes.containsKey(norm)
    }

    fun isDir(path: String, cwd: String = "/"): Boolean {
        val norm = normalize(path, cwd)
        return norm == "/" || dirs.contains(norm)
    }

    fun mkdir(path: String, cwd: String = "/"): Result<String> {
        val norm = normalize(path, cwd)
        if (isVirtualMount(norm)) return Result.failure(IllegalStateException("Read-only virtual mount: $norm"))
        ensureParentDirs("$norm/placeholder")
        dirs.add(norm)
        return Result.success(norm)
    }

    fun ls(path: String = "/", cwd: String = "/"): List<String> {
        val norm = normalize(path, cwd)
        if (nodes.containsKey(norm) && !dirs.contains(norm)) return listOf(norm)
        val prefix = if (norm == "/") "/" else "$norm/"
        val children = sortedSetOf<String>()
        dirs.forEach { d ->
            if (d != norm && d.startsWith(prefix)) {
                val seg = d.removePrefix(prefix).substringBefore("/")
                if (seg.isNotEmpty()) children.add("$seg/")
            }
        }
        nodes.keys.forEach { f ->
            if (f.startsWith(prefix)) {
                val rest = f.removePrefix(prefix)
                if (!rest.contains("/")) children.add(rest)
            }
        }
        return children.toList()
    }

    fun read(path: String, cwd: String = "/"): Result<String> {
        val norm = normalize(path, cwd)
        virtualProviders[norm]?.let { return Result.success(it()) }
        val node = nodes[norm] ?: return Result.failure(NoSuchElementException("No such file: $norm"))
        return Result.success(node.content)
    }

    fun stat(path: String, cwd: String = "/"): VfsNode? {
        val norm = normalize(path, cwd)
        val node = nodes[norm] ?: return null
        return if (node.isVirtual) node.copy(content = virtualProviders[norm]?.invoke().orEmpty()) else node
    }

    fun write(path: String, content: String, cwd: String = "/", mode: String = "0644", owner: String = "anish"): Result<String> {
        val norm = normalize(path, cwd)
        if (isVirtualMount(norm)) return Result.failure(IllegalStateException("Cannot write to virtual kernel mount: $norm"))
        if (content.toByteArray(Charsets.UTF_8).size > 128 * 1024) {
            return Result.failure(IllegalArgumentException("File exceeds 128 KB AnishFS limit: $norm"))
        }
        val existing = nodes[norm]
        if (existing?.readOnly == true) return Result.failure(SecurityException("Read-only file: $norm"))
        if (existing == null && nodes.size >= 500) {
            return Result.failure(IllegalStateException("AnishFS inode limit reached (500 files)"))
        }
        ensureParentDirs(norm)
        nodes[norm] = VfsNode(norm, content, mode = existing?.mode ?: mode, owner = existing?.owner ?: owner, readOnly = false)
        return Result.success(norm)
    }

    fun append(path: String, line: String, cwd: String = "/", owner: String = "anish"): Result<String> {
        val norm = normalize(path, cwd)
        val existing = nodes[norm]?.content.orEmpty()
        val updated = if (existing.isEmpty()) line else "$existing\n$line"
        return write(norm, updated, cwd = "/", owner = owner)
    }

    fun copy(srcPath: String, dstPath: String, cwd: String = "/"): Result<String> {
        val src = normalize(srcPath, cwd)
        val dst = normalize(dstPath, cwd)
        val content = read(src).getOrElse { return Result.failure(it) }
        return write(dst, content)
    }

    fun move(srcPath: String, dstPath: String, cwd: String = "/"): Result<String> {
        val src = normalize(srcPath, cwd)
        val dst = normalize(dstPath, cwd)
        val node = nodes[src] ?: return Result.failure(NoSuchElementException("No such file: $src"))
        if (node.readOnly || node.isVirtual) return Result.failure(SecurityException("Protected node: $src"))
        val written = write(dst, node.content, owner = node.owner, mode = node.mode).getOrElse { return Result.failure(it) }
        nodes.remove(src)
        return Result.success(written)
    }

    /** Soft-deletes a file into the FreeDesktop-style Recycle Bin. */
    fun trash(path: String, cwd: String = "/"): Result<TrashEntry> {
        val norm = normalize(path, cwd)
        if (norm.startsWith(TRASH_ROOT)) {
            return rm(norm).fold(
                onSuccess = { Result.success(TrashEntry(norm.substringAfterLast("/"), norm, System.currentTimeMillis(), 0)) },
                onFailure = { Result.failure(it) }
            )
        }
        val node = nodes[norm] ?: return Result.failure(NoSuchElementException("No such file: $norm"))
        if (node.readOnly || node.isVirtual) return Result.failure(SecurityException("Cannot trash protected node: $norm"))
        val ts = System.currentTimeMillis()
        val base = norm.substringAfterLast("/").replace(Regex("[^A-Za-z0-9._-]"), "_")
        val id = "${ts}_$base"
        write("$TRASH_FILES_DIR/$id", node.content, owner = node.owner, mode = node.mode).getOrElse { return Result.failure(it) }
        val meta = WireCodec.encode(
            mapOf(
                "orig" to norm,
                "ts" to ts.toString(),
                "size" to node.content.length.toString()
            )
        )
        write("$TRASH_INFO_DIR/$id.trashinfo", meta, owner = "trash").getOrElse { return Result.failure(it) }
        nodes.remove(norm)
        return Result.success(TrashEntry(id, norm, ts, node.content.length))
    }

    fun listTrash(): List<TrashEntry> {
        return ls(TRASH_INFO_DIR)
            .filter { it.endsWith(".trashinfo") }
            .mapNotNull { infoFile ->
                val id = infoFile.removeSuffix(".trashinfo")
                val raw = read("$TRASH_INFO_DIR/$infoFile").getOrNull() ?: return@mapNotNull null
                val m = WireCodec.decode(raw)
                TrashEntry(
                    id = id,
                    originalPath = m["orig"] ?: "/home/anish/$id",
                    deletedAtMs = m["ts"]?.toLongOrNull() ?: 0L,
                    sizeBytes = m["size"]?.toIntOrNull() ?: 0
                )
            }
            .sortedByDescending { it.deletedAtMs }
    }

    fun restoreFromTrash(idOrOriginalName: String): Result<String> {
        val entries = listTrash()
        val entry = entries.firstOrNull {
            it.id == idOrOriginalName || it.originalPath.endsWith("/$idOrOriginalName") || it.originalPath == idOrOriginalName
        } ?: return Result.failure(NoSuchElementException("Trash item not found: $idOrOriginalName"))
        val content = read("$TRASH_FILES_DIR/${entry.id}").getOrElse { return Result.failure(it) }
        write(entry.originalPath, content).getOrElse { return Result.failure(it) }
        nodes.remove("$TRASH_FILES_DIR/${entry.id}")
        nodes.remove("$TRASH_INFO_DIR/${entry.id}.trashinfo")
        return Result.success(entry.originalPath)
    }

    fun deleteTrashItem(id: String): Result<String> {
        nodes.remove("$TRASH_FILES_DIR/$id")
        nodes.remove("$TRASH_INFO_DIR/$id.trashinfo")
        return Result.success("Permanently deleted $id")
    }

    fun emptyTrash(): Int {
        val items = listTrash()
        items.forEach {
            nodes.remove("$TRASH_FILES_DIR/${it.id}")
            nodes.remove("$TRASH_INFO_DIR/${it.id}.trashinfo")
        }
        return items.size
    }

    fun rm(path: String, cwd: String = "/"): Result<String> {
        val norm = normalize(path, cwd)
        val node = nodes[norm] ?: return Result.failure(NoSuchElementException("No such file: $norm"))
        if (node.readOnly || node.isVirtual) return Result.failure(SecurityException("Cannot remove protected node: $norm"))
        nodes.remove(norm)
        return Result.success(norm)
    }

    fun allFilePaths(): List<String> = nodes.keys.sorted()

    fun search(pattern: String): List<String> {
        val lower = pattern.lowercase()
        val hits = ArrayList<String>()
        nodes.keys.sorted().forEach { path ->
            if (path.lowercase().contains(lower)) hits.add(path)
            else if (!nodes[path]!!.isVirtual && nodes[path]!!.content.lowercase().contains(lower)) hits.add(path)
        }
        return hits
    }

    fun exportPersistableSnapshot(): String {
        val map = LinkedHashMap<String, String>()
        nodes.values
            .filter { !it.isVirtual && !it.readOnly && !isVirtualMount(it.path) && !it.path.startsWith("/boot") }
            .sortedBy { it.path }
            .forEach { map[it.path] = it.content }
        return WireCodec.encode(map)
    }

    fun importPersistableSnapshot(raw: String) {
        if (raw.isBlank()) return
        WireCodec.decode(raw).forEach { (path, content) ->
            if (!isVirtualMount(path) && !path.startsWith("/boot")) {
                write(path, content, cwd = "/")
            }
        }
    }

    private fun isVirtualMount(norm: String): Boolean =
        norm.startsWith("/proc") || norm.startsWith("/sys") || norm.startsWith("/dev")

    private fun ensureParentDirs(path: String) {
        var idx = path.indexOf('/', 1)
        while (idx != -1) {
            dirs.add(path.substring(0, idx))
            idx = path.indexOf('/', idx + 1)
        }
    }

    companion object {
        const val TRASH_ROOT = "/home/anish/.local/share/Trash"
        const val TRASH_FILES_DIR = "$TRASH_ROOT/files"
        const val TRASH_INFO_DIR = "$TRASH_ROOT/info"
    }
}
