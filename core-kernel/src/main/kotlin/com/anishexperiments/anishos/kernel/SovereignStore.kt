package com.anishexperiments.anishos.kernel

import com.anishexperiments.anishos.protocol.WireCodec

data class SovereignGoal(val id: String, val title: String, val priority: String, val progress: Int)
data class SovereignHabit(val id: String, val title: String, val streak: Int, val doneToday: Boolean)
data class SovereignTask(val id: String, val title: String, val done: Boolean)
data class SovereignProject(val id: String, val name: String, val status: String, val summary: String)
data class SovereignFinance(val id: String, val label: String, val amount: Double, val type: String)

/**
 * Real persistent store for ANISH_OS Sovereign Modules (Daily Mission, Goals,
 * Habits, Task Relay / Missions, Projects, Reflections, Finances), saved inside AnishFS.
 */
class SovereignStore(private val vfs: AnishVfs) {
    private val missionPath = "/home/anish/.sovereign/daily_mission"
    private val goalsPath = "/home/anish/.sovereign/goals"
    private val habitsPath = "/home/anish/.sovereign/habits"
    private val tasksPath = "/home/anish/.sovereign/tasks"
    private val projectsPath = "/home/anish/.sovereign/projects"
    private val reflectionsPath = "/home/anish/.sovereign/reflections"
    private val financesPath = "/home/anish/.sovereign/finances"

    init {
        if (!vfs.exists(goalsPath)) {
            saveGoals(
                listOf(
                    SovereignGoal("g1", "ANISH_v2.2", "Medium", 68),
                    SovereignGoal("g2", "Security Research Lab", "High", 45)
                )
            )
        }
        if (!vfs.exists(habitsPath)) {
            saveHabits(
                listOf(
                    SovereignHabit("h1", "Deep Work (2h)", 4, false),
                    SovereignHabit("h2", "Security Practice", 7, true),
                    SovereignHabit("h3", "Ship Daily Build", 3, false)
                )
            )
        }
        if (!vfs.exists(projectsPath)) {
            saveProjects(
                listOf(
                    SovereignProject("p1", "AnishOS", "ACTIVE", "Dual-device Wear + Phone Sovereign OS"),
                    SovereignProject("p2", "ANISH ENTERPRISES", "ACTIVE", "Cybersecurity, Automation & Systems"),
                    SovereignProject("p3", "PRAXIS", "SHIPPED", "Career document operating system"),
                    SovereignProject("p4", "Noesis", "ACTIVE", "Local-first personal knowledge OS")
                )
            )
        }
        if (!vfs.exists(tasksPath)) {
            vfs.write(tasksPath, "")
        }
        if (!vfs.exists(reflectionsPath)) {
            vfs.write(reflectionsPath, "System initialized. Ready to build and ship.")
        }
        if (!vfs.exists(financesPath)) {
            saveFinances(
                listOf(
                    SovereignFinance("f1", "Cloud Hosting", 0.0, "EXPENSE")
                )
            )
        }
    }

    fun getDailyMission(): String = vfs.read(missionPath).getOrNull().orEmpty().trim()
    fun setDailyMission(mission: String) {
        vfs.write(missionPath, mission.trim(), owner = "anish")
    }

    fun getGoals(): List<SovereignGoal> = vfs.read(goalsPath).getOrNull().orEmpty()
        .lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val m = WireCodec.decode(line.replace(";;", "\n"))
            val id = m["id"] ?: return@mapNotNull null
            SovereignGoal(id, m["title"].orEmpty(), m["pri"] ?: "Medium", m["prog"]?.toIntOrNull() ?: 0)
        }

    fun saveGoals(list: List<SovereignGoal>) {
        val raw = list.joinToString("\n") { g ->
            WireCodec.encode(mapOf("id" to g.id, "title" to g.title, "pri" to g.priority, "prog" to g.progress.coerceIn(0, 100).toString())).trim().replace("\n", ";;")
        }
        vfs.write(goalsPath, raw, owner = "anish")
    }

    fun addGoal(title: String, priority: String = "Medium") {
        if (title.isBlank()) return
        saveGoals(getGoals() + SovereignGoal("g${System.currentTimeMillis() % 99999}", title.trim(), priority, 15))
    }

    fun bumpGoal(id: String, delta: Int) {
        saveGoals(getGoals().map { if (it.id == id) it.copy(progress = (it.progress + delta).coerceIn(0, 100)) else it })
    }

    fun removeGoal(id: String) {
        saveGoals(getGoals().filterNot { it.id == id })
    }

    fun getHabits(): List<SovereignHabit> = vfs.read(habitsPath).getOrNull().orEmpty()
        .lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val m = WireCodec.decode(line.replace(";;", "\n"))
            val id = m["id"] ?: return@mapNotNull null
            SovereignHabit(id, m["title"].orEmpty(), m["streak"]?.toIntOrNull() ?: 0, m["done"].toBoolean())
        }

    fun saveHabits(list: List<SovereignHabit>) {
        val raw = list.joinToString("\n") { h ->
            WireCodec.encode(mapOf("id" to h.id, "title" to h.title, "streak" to h.streak.toString(), "done" to h.doneToday.toString())).trim().replace("\n", ";;")
        }
        vfs.write(habitsPath, raw, owner = "anish")
    }

    fun toggleHabit(id: String) {
        saveHabits(getHabits().map {
            if (it.id == id) {
                val nowDone = !it.doneToday
                it.copy(doneToday = nowDone, streak = if (nowDone) it.streak + 1 else (it.streak - 1).coerceAtLeast(0))
            } else it
        })
    }

    fun addHabit(title: String) {
        if (title.isBlank()) return
        saveHabits(getHabits() + SovereignHabit("h${System.currentTimeMillis() % 99999}", title.trim(), 0, false))
    }

    fun getTasks(): List<SovereignTask> = vfs.read(tasksPath).getOrNull().orEmpty()
        .lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val m = WireCodec.decode(line.replace(";;", "\n"))
            val id = m["id"] ?: return@mapNotNull null
            SovereignTask(id, m["title"].orEmpty(), m["done"].toBoolean())
        }

    fun saveTasks(list: List<SovereignTask>) {
        val raw = list.joinToString("\n") { t ->
            WireCodec.encode(mapOf("id" to t.id, "title" to t.title, "done" to t.done.toString())).trim().replace("\n", ";;")
        }
        vfs.write(tasksPath, raw, owner = "anish")
    }

    fun addTask(title: String) {
        if (title.isBlank()) return
        saveTasks(listOf(SovereignTask("t${System.currentTimeMillis() % 99999}", title.trim(), false)) + getTasks())
    }

    fun toggleTask(id: String) {
        saveTasks(getTasks().map { if (it.id == id) it.copy(done = !it.done) else it })
    }

    fun removeTask(id: String) {
        saveTasks(getTasks().filterNot { it.id == id })
    }

    fun getProjects(): List<SovereignProject> = vfs.read(projectsPath).getOrNull().orEmpty()
        .lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val m = WireCodec.decode(line.replace(";;", "\n"))
            val id = m["id"] ?: return@mapNotNull null
            SovereignProject(id, m["name"].orEmpty(), m["status"] ?: "ACTIVE", m["sum"].orEmpty())
        }

    fun saveProjects(list: List<SovereignProject>) {
        val raw = list.joinToString("\n") { p ->
            WireCodec.encode(mapOf("id" to p.id, "name" to p.name, "status" to p.status, "sum" to p.summary)).trim().replace("\n", ";;")
        }
        vfs.write(projectsPath, raw, owner = "anish")
    }

    fun addProject(name: String, summary: String) {
        if (name.isBlank()) return
        saveProjects(getProjects() + SovereignProject("p${System.currentTimeMillis() % 99999}", name.trim(), "ACTIVE", summary.trim()))
    }

    fun getReflections(): String = vfs.read(reflectionsPath).getOrNull().orEmpty()
    fun appendReflection(entry: String) {
        if (entry.isBlank()) return
        vfs.append(reflectionsPath, entry.trim(), owner = "anish")
    }

    fun getFinances(): List<SovereignFinance> = vfs.read(financesPath).getOrNull().orEmpty()
        .lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val m = WireCodec.decode(line.replace(";;", "\n"))
            val id = m["id"] ?: return@mapNotNull null
            SovereignFinance(id, m["lbl"].orEmpty(), m["amt"]?.toDoubleOrNull() ?: 0.0, m["type"] ?: "EXPENSE")
        }

    fun saveFinances(list: List<SovereignFinance>) {
        val raw = list.joinToString("\n") { f ->
            WireCodec.encode(mapOf("id" to f.id, "lbl" to f.label, "amt" to f.amount.toString(), "type" to f.type)).trim().replace("\n", ";;")
        }
        vfs.write(financesPath, raw, owner = "anish")
    }

    fun addFinance(label: String, amount: Double, type: String) {
        if (label.isBlank()) return
        saveFinances(listOf(SovereignFinance("f${System.currentTimeMillis() % 99999}", label.trim(), amount, type)) + getFinances())
    }

    fun netBalance(): Double = getFinances().sumOf { if (it.type == "INCOME") it.amount else -it.amount }
}
