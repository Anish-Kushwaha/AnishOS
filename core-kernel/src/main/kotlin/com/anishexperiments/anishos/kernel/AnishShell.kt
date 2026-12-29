package com.anishexperiments.anishos.kernel

import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.OsTheme
import com.anishexperiments.anishos.protocol.RunLevel
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * POSIX-inspired command shell for AnishOS.
 * Supports command chaining (;), pipes (|), redirects (> and >>), env vars ($USER, $PWD),
 * history expansion (!!, !n), persistent aliases (/etc/aliases), script execution (sh),
 * inline crypto helpers (sha256, b64), text utilities (head/tail/wc/sort/uniq/cut/diff),
 * tree/ls -l, neofetch, cal, man, which, autocomplete, and SecOps hooks (sec ...).
 */
class AnishShell(
    private val kernel: AnishKernel,
    private val secHandler: ((List<String>) -> String)? = null
) {
    var cwd: String = "/home/anish"
        private set
    val history = ArrayList<String>()
    private val aliases = LinkedHashMap<String, String>()
    private var aliasesLoaded = false

    fun shortCwd(): String = when {
        cwd == "/home/anish" -> "~"
        cwd.startsWith("/home/anish/") -> "~" + cwd.removePrefix("/home/anish")
        else -> cwd
    }

    fun execute(rawLine: String): String {
        ensureAliasesLoaded()
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return ""

        val expandedHist = expandHistory(trimmed) ?: return "history: event not found: $trimmed"
        if (expandedHist != "history -c") {
            if (history.lastOrNull() != expandedHist) {
                history.add(expandedHist)
                if (history.size > 100) history.removeAt(0)
            }
        }

        val statements = expandedHist.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val outputs = ArrayList<String>()
        for (stmt in statements) {
            outputs.add(executeStatement(stmt, aliasDepth = 0))
        }
        return outputs.filter { it.isNotEmpty() }.joinToString("\n")
    }

    /** Returns command/alias/package/path completions for the current input prefix. */
    fun complete(rawInput: String): List<String> {
        ensureAliasesLoaded()
        val leading = rawInput.substringBeforeLast(" ", "")
        val hasSpace = rawInput.contains(" ")
        val token = if (hasSpace) rawInput.substringAfterLast(" ") else rawInput

        if (!hasSpace) {
            val pool = (BUILTIN_COMMANDS + aliases.keys).distinct().sorted()
            val matches = if (token.isBlank()) pool else pool.filter { it.startsWith(token, ignoreCase = true) }
            return matches.take(8)
        }

        val cmd = leading.trim().substringBefore(" ").lowercase()
        if (cmd == "run" || cmd == "pkg") {
            return kernel.listPackages().map { it.id }
                .filter { it.startsWith(token, ignoreCase = true) }
                .take(8)
        }
        if (cmd == "theme") {
            return OsTheme.entries.map { it.id }.filter { it.startsWith(token, ignoreCase = true) }
        }
        if (cmd == "mode") {
            return RunLevel.entries.map { it.label.lowercase() }.filter { it.startsWith(token, ignoreCase = true) }
        }
        if (cmd == "man" || cmd == "which" || cmd == "help") {
            return BUILTIN_COMMANDS.filter { it.startsWith(token, ignoreCase = true) }.take(8)
        }

        // Complete VFS paths
        val dirPart = if (token.contains("/")) token.substringBeforeLast("/") else ""
        val namePrefix = if (token.contains("/")) token.substringAfterLast("/") else token
        val searchDir = if (dirPart.isEmpty()) {
            if (token.startsWith("/")) "/" else cwd
        } else {
            kernel.vfs.normalize(dirPart, cwd)
        }
        return kernel.vfs.ls(searchDir, cwd)
            .filter { it.startsWith(namePrefix, ignoreCase = true) }
            .map { entry ->
                when {
                    dirPart.isNotEmpty() -> "$dirPart/$entry"
                    token.startsWith("/") -> "/$entry"
                    else -> entry
                }
            }
            .take(8)
    }

    private fun expandHistory(line: String): String? {
        if (line == "!!") return history.lastOrNull()
        if (line.matches(Regex("!\\d+"))) {
            val idx = line.drop(1).toIntOrNull()?.minus(1) ?: return null
            return history.getOrNull(idx)
        }
        return line
    }

    private fun executeStatement(stmt: String, aliasDepth: Int): String {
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
            val aliasVal = if (aliasDepth < 4) aliases[tokens[0]] else null
            if (aliasVal != null && tokens[0] != "alias" && tokens[0] != "unalias") {
                val rest = tokens.drop(1).joinToString(" ")
                val rewritten = if (rest.isBlank()) aliasVal else "$aliasVal $rest"
                pipeData = executeStatement(rewritten, aliasDepth + 1)
            } else {
                pipeData = runSingle(tokens, pipeData)
            }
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
            "help" -> formatHelp(args.firstOrNull())
            "man" -> formatMan(args.firstOrNull())
            "which" -> {
                val name = args.firstOrNull() ?: return "usage: which <cmd>"
                when {
                    aliases.containsKey(name) -> "$name: aliased to '${aliases[name]}'"
                    name in BUILTIN_COMMANDS -> "$name: AnishShell builtin"
                    name == "sec" -> "sec: SecOps diagnostic subsystem"
                    kernel.getPackage(name) != null -> "$name: /apps/$name.aapp"
                    else -> "which: no $name in builtins/aliases/packages"
                }
            }
            "history" -> {
                if (args.firstOrNull() == "-c") {
                    history.clear()
                    "History cleared."
                } else if (history.isEmpty()) {
                    "(no history)"
                } else {
                    history.mapIndexed { idx, cmd -> "${(idx + 1).toString().padStart(3)}  $cmd" }.joinToString("\n")
                }
            }
            "alias" -> handleAlias(args)
            "unalias" -> {
                val key = args.firstOrNull() ?: return "usage: unalias <name>"
                if (aliases.remove(key) != null) {
                    saveAliases()
                    "removed alias '$key'"
                } else "unalias: not found: $key"
            }
            "neofetch" -> formatNeofetch()
            "cal" -> formatCalendar()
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
            "unset" -> {
                val k = args.firstOrNull() ?: return "usage: unset <KEY>"
                if (kernel.env.remove(k) != null) "unset $k" else "unset: '$k' not set"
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
                val norm = kernel.vfs.normalize(target.replaceFirst("~", "/home/anish"), cwd)
                if (kernel.vfs.isDir(norm)) {
                    cwd = norm
                    cwd
                } else "cd: not a directory: $norm"
            }
            "ls" -> formatLs(args)
            "tree" -> formatTree(args.firstOrNull() ?: cwd)
            "cat" -> {
                val target = args.firstOrNull() ?: return stdin.orEmpty()
                kernel.vfs.read(target, cwd).getOrElse { "cat: ${it.message}" }
            }
            "head" -> formatHead(args, stdin)
            "tail" -> formatTail(args, stdin)
            "wc" -> formatWc(args, stdin)
            "sort" -> {
                val src = stdin ?: args.firstOrNull { !it.startsWith("-") }?.let {
                    kernel.vfs.read(it, cwd).getOrElse { err -> return "sort: ${err.message}" }
                }.orEmpty()
                val lines = src.lines()
                (if (args.contains("-r")) lines.sortedDescending() else lines.sorted()).joinToString("\n")
            }
            "uniq" -> {
                val src = stdin ?: args.firstOrNull()?.let {
                    kernel.vfs.read(it, cwd).getOrElse { err -> return "uniq: ${err.message}" }
                }.orEmpty()
                src.lines().distinct().joinToString("\n")
            }
            "cut" -> formatCut(args, stdin)
            "diff" -> formatDiff(args)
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
            "sha256" -> {
                if (args.isEmpty() && stdin == null) return "usage: sha256 <text|path>"
                val payload = if (args.size == 1 && kernel.vfs.exists(args[0], cwd) && !kernel.vfs.isDir(args[0], cwd)) {
                    kernel.vfs.read(args[0], cwd).getOrElse { return "sha256: ${it.message}" }
                } else if (args.isNotEmpty()) {
                    args.joinToString(" ")
                } else {
                    stdin.orEmpty()
                }
                AuditChain.sha256Hex(payload)
            }
            "b64" -> when (args.firstOrNull()) {
                "enc", "e" -> Base64.getEncoder().encodeToString(args.drop(1).joinToString(" ").ifEmpty { stdin.orEmpty() }.toByteArray(Charsets.UTF_8))
                "dec", "d" -> runCatching {
                    String(Base64.getDecoder().decode(args.drop(1).joinToString("").ifEmpty { stdin.orEmpty().trim() }), Charsets.UTF_8)
                }.getOrElse { "b64: invalid Base64 input" }
                else -> "usage: b64 enc|dec <text>"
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
                    .joinToString("\n") { line -> "$ $line\n${executeStatement(line, 0)}" }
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
            else -> "sh: $bin: command not found (try 'help' or 'man <cmd>')"
        }
    }

    private fun formatHelp(topic: String?): String = when (topic?.lowercase()) {
        "core" -> "Core: uname [-a], whoami, hostname, id, date, cal, uptime, free, df, env, export K=V, unset K, neofetch, history [-c], !!, !n, alias, unalias, man <cmd>, which <cmd>, clear, reboot"
        "vfs" -> "VFS : ls [-l|-a] [dir], tree [dir], cd <dir>, pwd, cat <f>, echo <txt>, touch <f>, mkdir <d>, cp <s> <d>, mv <s> <d>, rm [-f] <f>, trash [restore|empty], stat <f>, find <q>"
        "text" -> "Text: head [-n N] [f], tail [-n N] [f], wc [-l|-w|-c] [f], grep <q> [f], sort [-r] [f], uniq [f], cut -d <d> -f <n>, diff <f1> <f2>"
        "proc" -> "Proc: ps, kill <pid>, run <pkg>, svc, pkg [list|info <id>]"
        "net", "sec" -> "SecOps: sha256 <txt|f>, b64 enc|dec <txt>, calc <expr>, audit [verify|tail], net info, sec help"
        else -> buildString {
            val themes = OsTheme.entries.joinToString("|") { it.id }
            appendLine("AnishShell (${AnishProtocol.OS_NAME} ${AnishProtocol.OS_VERSION})")
            appendLine("Core: neofetch cal uname whoami id date uptime free df env export unset history alias unalias man which clear")
            appendLine("Proc: ps kill <pid> run <pkg> svc pkg [info <id>]")
            appendLine("VFS : ls [-l|-a] tree cd pwd cat cp mv rm [-f] trash touch mkdir stat find")
            appendLine("Text: head tail wc grep sort uniq cut diff   |   Pipe: |  Redirect: > >>  Chain: ;")
            appendLine("Sec : sha256 b64 calc audit [verify|tail] net sec help")
            appendLine("OS  : theme <$themes> mode <normal|focus|stealth|lockdown> lock ping")
            appendLine("Tip : help <core|vfs|text|proc|sec>  ·  !! repeats last cmd")
        }.trimEnd()
    }

    private fun formatMan(cmd: String?): String = when (cmd?.lowercase()) {
        "ls" -> "ls [-l] [-a] [dir] — List directory contents (-l shows mode, owner, size)."
        "tree" -> "tree [dir] — Display recursive AnishFS tree (max depth 3)."
        "neofetch" -> "neofetch — Show compact AnishOS system, kernel, host, and memory summary."
        "alias" -> "alias [name=cmd] — List or define command aliases persisted in /etc/aliases."
        "unalias" -> "unalias <name> — Remove a saved command alias."
        "history" -> "history [-c] — Show numbered command history (-c clears). Use !! or !n to re-run."
        "head" -> "head [-n N] [file] — Print first N lines (default 10) from file or pipe stdin."
        "tail" -> "tail [-n N] [file] — Print last N lines (default 10) from file or pipe stdin."
        "wc" -> "wc [-l|-w|-c] [file] — Count lines, words, and bytes."
        "sort" -> "sort [-r] [file] — Sort lines alphabetically (-r reverses)."
        "uniq" -> "uniq [file] — Filter out duplicate lines."
        "cut" -> "cut -d <delim> -f <index> [file] — Extract 1-based field per line."
        "diff" -> "diff <file1> <file2> — Compare two AnishFS files line by line."
        "sha256" -> "sha256 <text|file> — Compute SHA-256 hex digest of text, file, or pipe."
        "b64" -> "b64 enc|dec <text> — Base64 encode or decode text (pipe-ready)."
        "calc" -> "calc <expr> — Evaluate arithmetic/hex expression (e.g. calc (0xFF*4)+2)."
        "cal" -> "cal — Display current month calendar with today bracketed."
        "trash" -> "trash [restore <id|name> | empty] — Manage AnishFS Recycle Bin."
        "sec" -> "sec help — Access defensive SecOps tools (netprobe, posture, crypto)."
        null -> "usage: man <command> (try: man neofetch, man ls, man sha256)"
        else -> "man: no entry for '$cmd' (try 'help')"
    }

    private fun formatNeofetch(): String {
        val m = kernel.host.readMetrics()
        val uptimeMin = kernel.uptimeSec() / 60L
        val uptimeSec = kernel.uptimeSec() % 60L
        return buildString {
            appendLine("ANISH_OS ${AnishProtocol.OS_VERSION} (${AnishProtocol.OS_CODENAME})")
            appendLine("──────────────────────────────")
            appendLine("Owner   : ${AnishProtocol.OWNER_NAME}")
            appendLine("Host    : ${m.deviceModel} (${m.hostname})")
            appendLine("Kernel  : ${m.kernelRelease} · API ${m.androidApi}")
            appendLine("Arch    : ${m.cpuAbi} x${m.cpuCores}")
            appendLine("Shell   : AnishShell (${aliases.size} aliases)")
            appendLine("CWD     : ${shortCwd()}")
            appendLine("Memory  : ${m.ramUsedMb} / ${m.ramTotalMb} MB (guest ${kernel.totalRamUsedMb()} MB)")
            appendLine("Disk    : ${m.storageFreeMb} / ${m.storageTotalMb} MB free")
            appendLine("Battery : ${m.batteryPct}%${if (m.charging) " [CHG]" else ""}")
            appendLine("Theme   : ${kernel.theme.displayName} · ${kernel.runLevel.label}")
            appendLine("Procs   : ${kernel.listProcesses().size} active · up ${uptimeMin}m${uptimeSec}s")
            appendLine("ID      : 09-BX-BH")
        }.trimEnd()
    }

    private fun formatCalendar(): String {
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val monthTitle = SimpleDateFormat("MMMM yyyy", Locale.ROOT).format(cal.time)
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val startOffset = cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
        return buildString {
            appendLine("     $monthTitle")
            appendLine("Su Mo Tu We Th Fr Sa")
            append("   ".repeat(startOffset))
            for (d in 1..maxDay) {
                val cell = if (d == today) "[${d.toString().padStart(2)}]" else " ${d.toString().padStart(2)}"
                append(cell)
                val pos = (startOffset + d) % 7
                if (pos == 0 || d == maxDay) appendLine()
                else if (d != today) append(" ")
            }
        }.trimEnd()
    }

    private fun formatLs(args: List<String>): String {
        val longFmt = args.contains("-l") || args.contains("-la") || args.contains("-al")
        val showHidden = args.contains("-a") || args.contains("-la") || args.contains("-al")
        val rawTarget = args.firstOrNull { !it.startsWith("-") } ?: cwd
        val target = kernel.vfs.normalize(rawTarget.replaceFirst("~", "/home/anish"), cwd)
        val items = kernel.vfs.ls(target, cwd).filter { showHidden || !it.startsWith(".") }
        if (items.isEmpty()) return "(empty)"
        if (!longFmt) return items.joinToString("  ")
        return items.joinToString("\n") { entry ->
            if (entry.endsWith("/")) {
                "drwxr-xr-x  root   DIR  $entry"
            } else {
                val childPath = if (target == "/") "/$entry" else "$target/$entry"
                val st = kernel.vfs.stat(childPath)
                val mode = if (st?.readOnly == true) "-r--r--r--" else "-rw-r--r--"
                val owner = (st?.owner ?: "anish").padEnd(6).take(6)
                val sz = (st?.content?.length ?: 0).toString().padStart(5)
                "$mode  $owner ${sz}B  $entry"
            }
        }
    }

    private fun formatTree(rawDir: String): String {
        val root = kernel.vfs.normalize(rawDir.replaceFirst("~", "/home/anish"), cwd)
        if (!kernel.vfs.exists(root)) return "tree: not found: $root"
        val out = ArrayList<String>()
        out.add(root)
        fun walk(dir: String, prefix: String, depth: Int) {
            if (depth > 3 || out.size >= 120) return
            val entries = kernel.vfs.ls(dir).filter { !it.startsWith(".") }
            entries.forEachIndexed { idx, name ->
                if (out.size >= 120) return
                val isLast = idx == entries.lastIndex
                val branch = if (isLast) "└── " else "├── "
                out.add("$prefix$branch$name")
                if (name.endsWith("/")) {
                    val child = if (dir == "/") "/${name.dropLast(1)}" else "$dir/${name.dropLast(1)}"
                    walk(child, prefix + if (isLast) "    " else "│   ", depth + 1)
                }
            }
        }
        walk(root, "", 1)
        if (out.size >= 120) out.add("... (truncated at 120 entries)")
        return out.joinToString("\n")
    }

    private fun formatHead(args: List<String>, stdin: String?): String {
        val (n, file) = parseLineCountArgs(args, 10)
        val src = readPipeOrFile(file, stdin, "head") ?: return "head: file not found"
        return src.lines().take(n).joinToString("\n")
    }

    private fun formatTail(args: List<String>, stdin: String?): String {
        val (n, file) = parseLineCountArgs(args, 10)
        val src = readPipeOrFile(file, stdin, "tail") ?: return "tail: file not found"
        return src.lines().takeLast(n).joinToString("\n")
    }

    private fun parseLineCountArgs(args: List<String>, defaultN: Int): Pair<Int, String?> {
        var n = defaultN
        var file: String? = null
        var i = 0
        while (i < args.size) {
            val a = args[i]
            if (a == "-n" && i + 1 < args.size) {
                n = args[i + 1].toIntOrNull()?.coerceIn(1, 500) ?: defaultN
                i += 2
            } else if (a.startsWith("-n") && a.length > 2) {
                n = a.drop(2).toIntOrNull()?.coerceIn(1, 500) ?: defaultN
                i++
            } else {
                file = a
                i++
            }
        }
        return n to file
    }

    private fun formatWc(args: List<String>, stdin: String?): String {
        val file = args.firstOrNull { !it.startsWith("-") }
        val src = readPipeOrFile(file, stdin, "wc") ?: return "wc: file not found"
        val lines = if (src.isEmpty()) 0 else src.lines().size
        val words = src.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        val bytes = src.toByteArray(Charsets.UTF_8).size
        return when {
            args.contains("-l") -> "$lines"
            args.contains("-w") -> "$words"
            args.contains("-c") -> "$bytes"
            else -> "$lines lines · $words words · $bytes bytes"
        }
    }

    private fun formatCut(args: List<String>, stdin: String?): String {
        var delim = " "
        var field = 1
        var file: String? = null
        var i = 0
        while (i < args.size) {
            when (args[i]) {
                "-d" -> if (i + 1 < args.size) { delim = args[i + 1]; i += 2 } else i++
                "-f" -> if (i + 1 < args.size) { field = args[i + 1].toIntOrNull()?.coerceAtLeast(1) ?: 1; i += 2 } else i++
                else -> { file = args[i]; i++ }
            }
        }
        val src = readPipeOrFile(file, stdin, "cut") ?: return "cut: file not found"
        return src.lines().joinToString("\n") { line ->
            line.split(delim).getOrNull(field - 1).orEmpty()
        }
    }

    private fun formatDiff(args: List<String>): String {
        val f1 = args.getOrNull(0) ?: return "usage: diff <file1> <file2>"
        val f2 = args.getOrNull(1) ?: return "usage: diff <file1> <file2>"
        val a = kernel.vfs.read(f1, cwd).getOrElse { return "diff: ${it.message}" }.lines()
        val b = kernel.vfs.read(f2, cwd).getOrElse { return "diff: ${it.message}" }.lines()
        val max = maxOf(a.size, b.size)
        val diffs = ArrayList<String>()
        for (idx in 0 until max) {
            val la = a.getOrNull(idx)
            val lb = b.getOrNull(idx)
            if (la != lb) {
                if (la != null) diffs.add("${idx + 1} - $la")
                if (lb != null) diffs.add("${idx + 1} + $lb")
            }
        }
        return if (diffs.isEmpty()) "Files are identical." else diffs.joinToString("\n")
    }

    private fun readPipeOrFile(file: String?, stdin: String?, cmd: String): String? =
        if (file != null) kernel.vfs.read(file, cwd).getOrNull() else stdin ?: ""

    private fun handleAlias(args: List<String>): String {
        if (args.isEmpty()) {
            return if (aliases.isEmpty()) "(no aliases defined — try: alias ll=\"ls -l\")"
            else aliases.entries.joinToString("\n") { "alias ${it.key}='${it.value}'" }
        }
        val spec = args.joinToString(" ")
        val eq = spec.indexOf('=')
        if (eq <= 0) {
            val valStr = aliases[spec.trim()] ?: return "alias: '$spec' not found"
            return "alias $spec='$valStr'"
        }
        val k = spec.substring(0, eq).trim()
        val v = spec.substring(eq + 1).trim().trim('"', '\'')
        if (!k.matches(Regex("[A-Za-z0-9_-]{1,20}"))) return "alias: invalid name '$k'"
        aliases[k] = v
        saveAliases()
        return "alias $k='$v'"
    }

    private fun ensureAliasesLoaded() {
        if (aliasesLoaded) return
        aliasesLoaded = true
        kernel.vfs.read(ALIAS_FILE).getOrNull()?.lines()?.forEach { line ->
            val eq = line.indexOf('=')
            if (eq > 0) aliases[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
        }
    }

    private fun saveAliases() {
        val text = aliases.entries.joinToString("\n") { "${it.key}=${it.value}" }
        kernel.vfs.write(ALIAS_FILE, text, mode = "0644", owner = "anish")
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

    companion object {
        private const val ALIAS_FILE = "/etc/aliases"
        val BUILTIN_COMMANDS = listOf(
            "alias", "audit", "b64", "cal", "calc", "cat", "cd", "clear", "cp", "cut",
            "date", "df", "diff", "echo", "env", "export", "find", "free", "grep", "head",
            "help", "history", "hostname", "id", "kill", "lock", "ls", "man", "mkdir",
            "mode", "mv", "neofetch", "net", "panic", "ping", "pkg", "ps", "pwd", "reboot",
            "rm", "run", "sec", "sh", "sha256", "sort", "stat", "svc", "tail", "theme",
            "touch", "trash", "tree", "unalias", "uname", "uniq", "unset", "uptime", "wc",
            "which", "whoami"
        )
    }
}
