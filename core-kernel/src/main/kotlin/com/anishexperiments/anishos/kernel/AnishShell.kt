package com.anishexperiments.anishos.kernel

import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RunLevel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * POSIX-inspired command shell for AnishOS.
 * Supports command chaining (;), pipes (|), redirects (> and >>), env vars ($USER),
 * script execution (sh /home/anish/healthcheck.sh), and custom extension hooks (sec ...).
 */
class AnishShell(
    private val kernel: AnishKernel,
    private val secHandler: ((List<String>) -> String)? = null
) {
    var cwd: String = "/home/anish"
        private set
    val history = ArrayList<String>()

    fun execute(rawLine: String): String {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return ""
        history.add(trimmed)
        if (history.size > 100) history.removeAt(0)

        val statements = trimmed.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val outputs = ArrayList<String>()
        for (stmt in statements) {
            outputs.add(executeStatement(stmt))
        }
        return outputs.filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun executeStatement(stmt: String): String {
        // Parse output redirection (> or >>)
        var redirectPath: String? = null
        var appendMode = false
        var cmdPart = stmt
        val appendIdx = stmt.indexOf(">>")
        val writeIdx = stmt.indexOf(">")
        if (appendIdx != -1) {
            cmdPart = stmt.substring(0, appendIdx).trim()
            redirectPath = stmt.substring(appendIdx + 2).trim()
            appendMode = true
        } else if (writeIdx != -1) {
            cmdPart = stmt.substring(0, writeIdx).trim()
            redirectPath = stmt.substring(writeIdx + 1).trim()
            appendMode = false
        }

        // Execute pipe stages
        val stages = cmdPart.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        var pipeData: String? = null
        for (stage in stages) {
            val expanded = expandVars(stage)
            val tokens = tokenize(expanded)
            if (tokens.isEmpty()) continue
            pipeData = runSingle(tokens, pipeData)
        }
        val finalOut = pipeData.orEmpty()

        if (!redirectPath.isNullOrBlank()) {
            val res = if (appendMode) {
                kernel.vfs.append(redirectPath, finalOut, cwd = cwd, owner = kernel.env["USER"] ?: "anish")
            } else {
                kernel.vfs.write(redirectPath, finalOut, cwd = cwd, owner = kernel.env["USER"] ?: "anish")
            }
            return res.fold(
                onSuccess = { "-> wrote $it (${finalOut.length} bytes)" },
                onFailure = { "redirect error: ${it.message}" }
            )
        }
        return finalOut
    }

    private fun runSingle(tokens: List<String>, stdin: String?): String {
        val bin = tokens[0]
        val args = tokens.drop(1)
        return when (bin) {
            "help" -> buildString {
                appendLine("AnishShell (${AnishProtocol.OS_NAME} ${AnishProtocol.OS_VERSION})")
                appendLine("Core: uname whoami hostname id date uptime free df env export clear reboot")
                appendLine("Proc: ps kill <pid> run <pkg> svc pkg list|info <id>")
                appendLine("VFS : ls [dir] cd <dir> pwd cat <f> echo <txt> touch <f> mkdir <d> rm <f> stat <f> find <q> grep <q>")
                appendLine("OS  : theme <cyan|green|amber|red|mono> mode <normal|focus|stealth|lockdown> lock ping audit [verify|tail]")
                appendLine("Net : net info   |   Script: sh <file>   |   SecOps: sec help")
            }.trimEnd()

            "uname" -> {
                val m = kernel.host.readMetrics()
                if (args.contains("-a")) {
                    "${AnishProtocol.OS_NAME} ${m.hostname} ${AnishProtocol.OS_VERSION}-${AnishProtocol.OS_CODENAME} " +
                        "${m.kernelRelease} ${m.cpuAbi} AndroidAPI/${m.androidApi} GNU/Anish"
                } else {
                    AnishProtocol.OS_NAME
                }
            }
            "whoami" -> "${kernel.env["USER"] ?: "anish"} (${AnishProtocol.OWNER_NAME})"
            "hostname" -> kernel.host.readMetrics().hostname
            "id" -> "uid=0(anish) gid=0(enterprise) caps=ALL mode=${kernel.runLevel.label}"
            "date" -> SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.ROOT).format(Date())
            "uptime" -> {
                val m = kernel.host.readMetrics()
                "up ${kernel.uptimeSec()}s (host ${m.hostUptimeSec}s) · ${kernel.listProcesses().size} procs · runlevel ${kernel.runLevel.label}"
            }
            "free" -> {
                val m = kernel.host.readMetrics()
                "Guest RAM: ${kernel.totalRamUsedMb()} MB allocated\nHost RAM : ${m.ramUsedMb} / ${m.ramTotalMb} MB"
            }
            "df" -> {
                val m = kernel.host.readMetrics()
                "Filesystem  Size      Avail\n/data       ${m.storageTotalMb} MB  ${m.storageFreeMb} MB"
            }
            "env" -> kernel.env.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}=${it.value}" }
            "export" -> {
                val kv = args.joinToString(" ")
                val idx = kv.indexOf('=')
                if (idx <= 0) "usage: export KEY=VALUE"
                else {
                    val k = kv.substring(0, idx).trim()
                    val v = kv.substring(idx + 1).trim()
                    kernel.env[k] = v
                    "$k=$v"
                }
            }
            "ps" -> buildString {
                appendLine("PID   STATE    RAM   NAME")
                kernel.listProcesses().forEach {
                    appendLine(
                        "${it.pid.toString().padEnd(5)} ${it.state.padEnd(8)} ${(it.ramMb.toString() + "M").padEnd(5)} ${it.name}${if (it.protected) " [sys]" else ""}"
                    )
                }
            }.trimEnd()
            "svc" -> kernel.listProcesses().filter { it.protected }.joinToString("\n") { "[ACTIVE] pid=${it.pid} ${it.name}" }
            "kill" -> {
                val pid = args.firstOrNull()?.toIntOrNull() ?: return "usage: kill <pid>"
                kernel.killProcess(pid, "shell").getOrElse { "kill: ${it.message}" }
            }
            "run" -> {
                val id = args.firstOrNull() ?: return "usage: run <pkg>"
                val pkg = kernel.getPackage(id) ?: return "run: package '$id' not installed"
                if (pkg.entryType == "SCRIPT" && pkg.scriptBody.isNotBlank()) {
                    kernel.spawnProcess(id, "shell")
                    execute(pkg.scriptBody)
                } else {
                    kernel.spawnProcess(id, "shell").fold(
                        onSuccess = {
                            kernel.activeView = id
                            kernel.host.onNavigate(id)
                            "spawned pid=${it.pid} (${pkg.id}.aapp)"
                        },
                        onFailure = { "run: ${it.message}" }
                    )
                }
            }
            "pkg" -> when (args.firstOrNull()) {
                "info" -> {
                    val id = args.getOrNull(1) ?: return "usage: pkg info <id>"
                    val p = kernel.getPackage(id) ?: return "pkg: not found"
                    "${p.id}.aapp v${p.version} [${p.category}]\n${p.description}\nRAM: ${p.ramBudgetMb}MB | Caps: ${p.capabilities.joinToString(",")}"
                }
                else -> kernel.listPackages().joinToString("\n") {
                    "${it.id.padEnd(10)} v${it.version.padEnd(6)} ${if (it.system) "[CORE]" else "[USER]"} ${it.description}"
                }
            }
            "pwd" -> cwd
            "cd" -> {
                val target = args.firstOrNull() ?: "/home/anish"
                val norm = kernel.vfs.normalize(target, cwd)
                if (kernel.vfs.isDir(norm)) {
                    cwd = norm
                    cwd
                } else "cd: not a directory: $norm"
            }
            "ls" -> {
                val target = args.firstOrNull() ?: cwd
                val items = kernel.vfs.ls(target, cwd)
                if (items.isEmpty()) "(empty)" else items.joinToString("  ")
            }
            "cat" -> {
                val target = args.firstOrNull() ?: return stdin.orEmpty()
                kernel.vfs.read(target, cwd).getOrElse { "cat: ${it.message}" }
            }
            "echo" -> args.joinToString(" ")
            "touch" -> {
                val target = args.firstOrNull() ?: return "usage: touch <path>"
                kernel.vfs.write(target, "", cwd = cwd).fold({ "created $it" }, { "touch: ${it.message}" })
            }
            "mkdir" -> {
                val target = args.firstOrNull() ?: return "usage: mkdir <dir>"
                kernel.vfs.mkdir(target, cwd).fold({ "mkdir $it" }, { "mkdir: ${it.message}" })
            }
            "rm" -> {
                if (args.firstOrNull() == "-f") {
                    val target = args.getOrNull(1) ?: return "usage: rm -f <path>"
                    kernel.vfs.rm(target, cwd).fold({ "deleted $it" }, { "rm: ${it.message}" })
                } else {
                    val target = args.firstOrNull() ?: return "usage: rm <path> (moves to Trash; use rm -f to permanently delete)"
                    kernel.vfs.trash(target, cwd).fold({ "moved ${it.originalPath} -> Trash (${it.id})" }, { "rm: ${it.message}" })
                }
            }
            "cp" -> {
                val src = args.getOrNull(0) ?: return "usage: cp <src> <dst>"
                val dst = args.getOrNull(1) ?: return "usage: cp <src> <dst>"
                kernel.vfs.copy(src, dst, cwd).fold({ "copied -> $it" }, { "cp: ${it.message}" })
            }
            "mv" -> {
                val src = args.getOrNull(0) ?: return "usage: mv <src> <dst>"
                val dst = args.getOrNull(1) ?: return "usage: mv <src> <dst>"
                kernel.vfs.move(src, dst, cwd).fold({ "moved -> $it" }, { "mv: ${it.message}" })
            }
            "trash" -> when (args.firstOrNull()) {
                "restore" -> {
                    val id = args.getOrNull(1) ?: return "usage: trash restore <id|name>"
                    kernel.vfs.restoreFromTrash(id).fold({ "restored -> $it" }, { "trash: ${it.message}" })
                }
                "empty" -> "emptied ${kernel.vfs.emptyTrash()} item(s) from Trash"
                else -> {
                    val items = kernel.vfs.listTrash()
                    if (items.isEmpty()) "Trash is empty."
                    else items.joinToString("\n") { "${it.id}  <-  ${it.originalPath} (${it.sizeBytes}B)" }
                }
            }
            "calc" -> {
                val expr = args.joinToString("")
                if (expr.isBlank()) "usage: calc <expr> (e.g. calc (0xFF*4)+2)"
                else CalcEngine.evaluate(expr).fold({ CalcEngine.formatProgrammer(it) }, { "calc: ${it.message}" })
            }
            "stat" -> {
                val target = args.firstOrNull() ?: return "usage: stat <path>"
                val st = kernel.vfs.stat(target, cwd) ?: return "stat: not found: $target"
                "path=${st.path}\nmode=${st.mode} owner=${st.owner} ro=${st.readOnly} virt=${st.isVirtual}\nsize=${st.content.length} bytes"
            }
            "find" -> {
                val q = args.firstOrNull() ?: return "usage: find <pattern>"
                kernel.vfs.search(q).ifEmpty { listOf("(no matches)") }.joinToString("\n")
            }
            "grep" -> {
                val pattern = args.firstOrNull() ?: return "usage: grep <pattern> [file]"
                val source = if (args.size >= 2) kernel.vfs.read(args[1], cwd).getOrElse { return "grep: ${it.message}" } else stdin.orEmpty()
                source.lines().filter { it.contains(pattern, ignoreCase = true) }.joinToString("\n")
            }
            "sh" -> {
                val path = args.firstOrNull() ?: return "usage: sh <script.sh>"
                val script = kernel.vfs.read(path, cwd).getOrElse { return "sh: ${it.message}" }
                script.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .joinToString("\n") { line -> "$ $line\n${executeStatement(line)}" }
            }
            "theme" -> {
                val t = args.firstOrNull() ?: return "Current: ${kernel.theme.id} (${OsTheme.entries.joinToString("|") { it.id }})"
                val theme = OsTheme.fromId(t)
                kernel.setTheme(theme, "shell")
                "Theme -> ${theme.displayName}"
            }
            "mode" -> {
                val m = args.firstOrNull() ?: return "Current: ${kernel.runLevel.label}"
                val rl = RunLevel.fromLabel(m)
                kernel.setRunLevel(rl, "shell")
                "RunLevel -> ${rl.label}"
            }
            "lock" -> {
                kernel.lock("shell")
                "Vault locked."
            }
            "ping" -> {
                kernel.host.vibrateHaptic("PULSE")
                "Haptic ping dispatched."
            }
            "net" -> {
                val m = kernel.host.readMetrics()
                "host=${m.hostname}\nip=${m.localIp}\nbattery=${m.batteryPct}%"
            }
            "audit" -> when (args.firstOrNull()) {
                "verify" -> {
                    val r = kernel.audit.verify()
                    if (r.valid) "AUDIT OK · ${r.entries} entries · head=${r.headHash}"
                    else "AUDIT TAMPERED · ${r.reason}"
                }
                "tail" -> kernel.audit.recent(args.getOrNull(1)?.toIntOrNull() ?: 8).joinToString("\n")
                else -> "head=${kernel.audit.head()} · entries=${kernel.audit.recent(200).size} (use: audit verify | audit tail)"
            }
            "reboot" -> {
                kernel.boot(kernel.vfs.exportPersistableSnapshot())
                kernel.activeView = "boot"
                kernel.host.onNavigate("boot")
                "Rebooting AnishOS..."
            }
            "panic" -> {
                kernel.setRunLevel(RunLevel.LOCKDOWN, "shell")
                "PANIC LOCKDOWN ACTIVE"
            }
            "clear" -> "__CLEAR__"
            "sec" -> secHandler?.invoke(args) ?: "SecOps module not mounted."
            else -> "sh: $bin: command not found (try 'help')"
        }
    }

    private fun expandVars(input: String): String =
        Regex("\\$([A-Za-z_][A-Za-z0-9_]*)").replace(input) { match ->
            val key = match.groupValues[1]
            if (key == "PWD") cwd else kernel.env[key] ?: match.value
        }

    private fun tokenize(line: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inQuote: Char? = null
        for (ch in line) {
            when {
                inQuote != null -> {
                    if (ch == inQuote) inQuote = null else cur.append(ch)
                }
                ch == '"' || ch == '\'' -> inQuote = ch
                ch.isWhitespace() -> if (cur.isNotEmpty()) { out.add(cur.toString()); cur.clear() }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}
