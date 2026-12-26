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

/**
 * POSIX/Linux-inspired virtual filesystem mounted inside AnishOS.
 * Static files live under /boot, /etc, /home/anish, /apps, /vault, /logs, /tmp.
 * Live kernel/HAL data is exposed dynamically under /proc, /sys, and /dev.
 */
class AnishVfs {
    private val nodes = ConcurrentHashMap<String, VfsNode>()
    private val dirs = ConcurrentHashMap.newKeySet<String>()
    private val virtualProviders = ConcurrentHashMap<String, () -> String>()

    init {
        listOf("/boot", "/etc", "/proc", "/sys", "/dev", "/home", "/home/anish", "/apps", "/vault", "/logs", "/tmp")
            .forEach { dirs.add(it) }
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
        if (norm.startsWith("/proc") || norm.startsWith("/sys") || norm.startsWith("/dev")) {
            return Result.failure(IllegalStateException("Read-only virtual mount: $norm"))
        }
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
                val rest = d.removePrefix(prefix)
                val seg = rest.substringBefore("/")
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
        if (norm.startsWith("/proc") || norm.startsWith("/sys") || norm.startsWith("/dev")) {
            return Result.failure(IllegalStateException("Cannot write to virtual kernel mount: $norm"))
        }
        val existing = nodes[norm]
        if (existing?.readOnly == true) {
            return Result.failure(SecurityException("Read-only file: $norm"))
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

    fun rm(path: String, cwd: String = "/"): Result<String> {
        val norm = normalize(path, cwd)
        val node = nodes[norm] ?: return Result.failure(NoSuchElementException("No such file: $norm"))
        if (node.readOnly || node.isVirtual) {
            return Result.failure(SecurityException("Cannot remove protected node: $norm"))
        }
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

    /** Serializes writable user files (excludes virtual /proc,/sys,/dev and read-only /boot). */
    fun exportPersistableSnapshot(): String {
        val map = LinkedHashMap<String, String>()
        nodes.values
            .filter { !it.isVirtual && !it.readOnly && !it.path.startsWith("/proc") && !it.path.startsWith("/sys") }
            .sortedBy { it.path }
            .forEach { map[it.path] = it.content }
        return WireCodec.encode(map)
    }

    fun importPersistableSnapshot(raw: String) {
        if (raw.isBlank()) return
        WireCodec.decode(raw).forEach { (path, content) ->
            if (!path.startsWith("/proc") && !path.startsWith("/sys") && !path.startsWith("/dev") && !path.startsWith("/boot")) {
                write(path, content, cwd = "/")
            }
        }
    }

    private fun ensureParentDirs(path: String) {
        var idx = path.indexOf('/', 1)
        while (idx != -1) {
            dirs.add(path.substring(0, idx))
            idx = path.indexOf('/', idx + 1)
        }
    }
}
