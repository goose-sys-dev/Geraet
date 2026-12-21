package com.thequartzite.turncoat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.random.Random

/*
 * Outbreak: a turn-based survival game about a werewolf / dragon infection in a small town.
 * Pure game rules here (no UI), so they can be unit-tested.
 */

// ---------------------------------------------------------------------------- the town

class Room(val id: String, val name: String, val col: Float, val row: Float, val w: Float, val h: Float,
           val outdoor: Boolean, val loot: List<String>, val tint: Long)

class Door(val a: String, val b: String, val lockable: Boolean) {
    fun other(r: String) = if (r == a) b else a
    val key get() = "$a|$b"
}

object Town {
    val rooms = listOf(
        Room("cemetery", "Cemetery", 0f, 0f, 1f, 1f, true, listOf(), 0xFFB9C4A4),
        Room("church", "Church", 1f, 0f, 1f, 1f, false, listOf("pills"), 0xFFD8CFC0),
        Room("school", "School", 2f, 0f, 1f, 1f, false, listOf("bat", "pills"), 0xFFCFD6E0),
        Room("allotments", "Allotments", 3f, 0f, 1f, 1f, true, listOf("axe"), 0xFFC2D3A0),
        Room("farm", "Farm Kitchen", 4f, 0f, 1f, 1f, false, listOf("knife", "pills"), 0xFFE0D2B8),
        Room("backlane", "Back Lane", 0f, 1f, 1f, 1f, true, listOf(), 0xFFBDBDBD),
        Room("main", "Main Street", 1f, 1f, 3f, 1f, true, listOf(), 0xFFC9C9C9),
        Room("shed", "Tool Shed", 4f, 1f, 1f, 1f, false, listOf("crowbar", "axe"), 0xFFCDBFA8),
        Room("pharmacy", "Pharmacy", 0f, 2f, 1f, 1f, false, listOf("pills", "pills", "pills", "medkit"), 0xFFD5E6E0),
        Room("square", "Town Square", 1f, 2f, 2f, 1f, true, listOf(), 0xFFD3D0C6),
        Room("diner", "Diner", 3f, 2f, 1f, 1f, false, listOf("knife"), 0xFFE6D3C3),
        Room("river", "Riverbank", 4f, 2f, 1f, 1f, true, listOf(), 0xFFA9C7D6),
        Room("clinic", "Clinic", 0f, 3f, 1f, 1f, false, listOf("medkit", "medkit", "pills"), 0xFFE3ECF1),
        Room("police", "Police Station", 1f, 3f, 1f, 1f, false, listOf("shotgun", "bat"), 0xFFC8CDDA),
        Room("garage", "Garage", 2f, 3f, 1f, 1f, false, listOf("crowbar"), 0xFFC4BBAE),
        Room("depot", "Bus Depot", 3f, 3f, 2f, 1f, false, listOf(), 0xFFD9D2A6),
    )
    val byId = rooms.associateBy { it.id }
    private fun d(a: String, b: String) = Door(a, b, !(byId[a]!!.outdoor && byId[b]!!.outdoor))
    val doors = listOf(
        d("cemetery", "church"), d("cemetery", "backlane"), d("church", "main"), d("school", "main"),
        d("allotments", "main"), d("allotments", "farm"), d("farm", "shed"), d("backlane", "main"),
        d("backlane", "pharmacy"), d("main", "shed"), d("main", "square"), d("main", "diner"), d("shed", "river"),
        d("pharmacy", "square"), d("pharmacy", "clinic"), d("square", "diner"), d("square", "police"),
        d("square", "garage"), d("diner", "river"), d("diner", "depot"), d("river", "depot"),
        d("clinic", "police"), d("police", "garage"), d("garage", "depot"),
    )
    fun doorsOf(room: String) = doors.filter { it.a == room || it.b == room }
    fun door(a: String, b: String) = doors.firstOrNull { (it.a == a && it.b == b) || (it.a == b && it.b == a) }
    const val COLS = 5f
    const val ROWS = 4f
}

// ---------------------------------------------------------------------------- items

object Items {
    val names = mapOf("pills" to "Suppression pills", "medkit" to "Med kit", "bat" to "Baseball bat", "knife" to "Kitchen knife",
        "crowbar" to "Crowbar", "axe" to "Axe", "shotgun" to "Shotgun")
    /** attack bonus while carried (best weapon counts) */
    val attack = mapOf("bat" to 1, "knife" to 1, "crowbar" to 1, "axe" to 2, "shotgun" to 3)
    fun name(id: String) = names[id] ?: id
    fun isWeapon(id: String) = id in attack
}

// ---------------------------------------------------------------------------- survivors

class Template(val id: String, val name: String, val role: String, val ability: String, val abilityText: String,
               val attack: Int, val dodge: Int, val speed: Int, val charisma: Int, val looks: String, val start: List<String> = emptyList(),
               val custom: Boolean = false, val path: String = "") {
    fun json() = buildJsonObject {
        put("id", id); put("name", name); put("role", role); put("ability", ability); put("attack", attack); put("dodge", dodge)
        put("speed", speed); put("charisma", charisma); put("looks", looks); put("path", path)
    }
    companion object {
        fun from(o: JsonObject): Template? {
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull ?: ""
            fun i(k: String) = ((o[k] as? JsonPrimitive)?.intOrNull ?: 2).coerceIn(1, 5)
            val id = s("id").ifBlank { return null }
            val ab = Cast.abilities.firstOrNull { it.first == s("ability") } ?: Cast.abilities.last()
            return Template(id, s("name").ifBlank { "Survivor" }, s("role").ifBlank { "Survivor" }, ab.first, ab.second,
                i("attack"), i("dodge"), i("speed"), i("charisma"), s("looks"), Cast.startItems(ab.first), true, s("path"))
        }
    }
}

object Cast {
    /** abilities a custom character can take (id → what it does) */
    val abilities = listOf(
        "nurse" to "Pills and med kits work half again as well on them.",
        "mechanic" to "Opens bus locks in half the time.",
        "officer" to "Starts with a shotgun. Hits harder with followers beside them.",
        "pastor" to "Monsters in their room sometimes hesitate instead of attacking.",
        "chemist" to "Always finds pills in the Pharmacy and Clinic.",
        "farmer" to "Starts with an axe. Tough: monster hits infect them less.",
        "runner" to "Too quick to pin down.",
        "charmer" to "Leads 3 followers instead of 2.",
        "teacher" to "Recruiting is much easier for them.",
        "none" to "No special ability.",
    )
    fun startItems(ability: String) = when (ability) { "officer" -> listOf("shotgun"); "farmer" -> listOf("axe"); "mechanic" -> listOf("crowbar"); "nurse" -> listOf("pills"); else -> emptyList() }
    /** characters you've made (loaded and saved by the app) */
    val custom = mutableListOf<Template>()
    val templates get() = builtin + custom
    val byId get() = templates.associateBy { it.id }
    val builtin = listOf(
        Template("marion", "Marion", "Nurse", "nurse", "Pills and med kits work half again as well on her.",
            2, 2, 2, 3, "adult woman, 30s, short auburn hair, freckles, light blue nurse scrubs, cardigan, sneakers", listOf("pills")),
        Template("dev", "Dev", "Mechanic", "mechanic", "Opens bus locks in half the time and picks door locks.",
            3, 2, 2, 2, "adult man, 40s, south asian, short black hair, stubble, grease-stained navy coveralls, work boots", listOf("crowbar")),
        Template("rosa", "Rosa", "Police officer", "officer", "Starts with a shotgun. Hits harder with followers beside her.",
            3, 3, 2, 2, "adult woman, late 30s, latina, dark hair in a low bun, police uniform, utility belt", listOf("shotgun")),
        Template("thomas", "Father Thomas", "Pastor", "pastor", "Monsters in his room sometimes hesitate instead of attacking.",
            1, 2, 2, 4, "adult man, 50s, grey hair, glasses, black clerical shirt with white collar, long coat"),
        Template("priya", "Priya", "Pharmacist", "chemist", "Always finds pills in the Pharmacy and Clinic.",
            1, 3, 3, 3, "adult woman, late 20s, long black hair in a ponytail, white lab coat, turtleneck, slacks"),
        Template("hank", "Hank", "Farmer", "farmer", "Starts with an axe. Tough: monster hits infect him less.",
            4, 1, 1, 2, "adult man, late 40s, sunburnt, thick beard, flannel shirt, denim overalls, wellington boots", listOf("axe")),
        Template("juno", "Juno", "Courier", "runner", "Too quick to pin down. Moves before anyone else.",
            2, 4, 4, 1, "adult woman, mid 20s, korean, short dyed teal hair, windbreaker, cargo shorts, cycling gloves, messenger bag"),
        Template("bea", "Bea", "Bar manager", "charmer", "The best talker in town: leads 3 followers instead of 2.",
            1, 2, 2, 4, "adult woman, early 30s, curly blonde hair, red lipstick, black vest over white shirt, rolled sleeves, jeans"),
        Template("owen", "Owen", "Teacher", "teacher", "Calm and persuasive: recruiting is much easier for him.",
            2, 2, 2, 3, "adult man, mid 30s, black, short hair, neat beard, glasses, tweed blazer, sweater vest, chinos"),
    )
}

// ---------------------------------------------------------------------------- stages

object Stages {
    val names = mapOf(
        "werewolf" to listOf("Human", "Bitten", "Changing", "Half-wolf", "Werewolf"),
        "dragon" to listOf("Human", "Marked", "Scaling", "Half-dragon", "Dragon"))
    /** prompt additions for each stage (stage 0 = just the survivor) */
    val tags = mapOf(
        "werewolf" to listOf("", "bandaged forearm, bite mark, slightly pointed ears, tired eyes",
            "pointed wolf ears, yellow eyes, slit pupils, small fangs, claws, fur on forearms",
            "wolf ears, wolf tail, furry arms, clawed hands, short wolf muzzle, yellow eyes, ripped sleeves",
            "werewolf, anthro wolf, full grey fur, wolf head, claws, digitigrade, ripped clothes, yellow eyes, snarling"),
        "dragon" to listOf("", "patch of scales on cheek, scaled hand, slit pupils",
            "small horns, slit pupils, scales on arms, sharp claws",
            "dragon horns, dragon wings, dragon tail, scaled skin, clawed hands, glowing eyes",
            "anthro dragon, dragon head, red scales, large dragon wings, dragon tail, claws, smoke from nostrils"))
    fun name(path: String, stage: Int) = names[path]?.getOrNull(stage) ?: "Stage $stage"
    const val TURNED = 4
}

// ---------------------------------------------------------------------------- actors

class Actor(
    val id: String, var kind: String /* survivor | monster */, var name: String, val template: String?,
    var path: String /* werewolf | dragon */, var room: String,
    var attack: Int, var dodge: Int, var speed: Int, var charisma: Int,
) {
    var infection = 0
    var stage = 0
    val items = mutableListOf<String>()
    var leader: String? = null          // follower of
    var stunned = 0
    var pinned = 0
    var escaped = false
    var lastPills = -10                 // round pills were last taken (gas protection)
    val isMonster get() = kind == "monster"
    val active get() = !escaped
    val ability get() = template?.let { Cast.byId[it]?.ability } ?: ""
    fun weaponBonus() = items.maxOfOrNull { Items.attack[it] ?: 0 } ?: 0

    fun json() = buildJsonObject {
        put("id", id); put("kind", kind); put("name", name); template?.let { put("template", it) }; put("path", path)
        put("room", room); put("attack", attack); put("dodge", dodge); put("speed", speed); put("charisma", charisma)
        put("infection", infection); put("stage", stage); put("items", JsonArray(items.map { JsonPrimitive(it) }))
        leader?.let { put("leader", it) }; put("stunned", stunned); put("pinned", pinned); put("escaped", escaped); put("lastPills", lastPills)
    }

    companion object {
        fun from(o: JsonObject): Actor {
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            fun i(k: String) = (o[k] as? JsonPrimitive)?.intOrNull ?: 0
            return Actor(s("id")!!, s("kind")!!, s("name")!!, s("template"), s("path") ?: "werewolf", s("room")!!,
                i("attack"), i("dodge"), i("speed"), i("charisma")).apply {
                infection = i("infection"); stage = i("stage"); leader = s("leader"); stunned = i("stunned"); pinned = i("pinned")
                escaped = s("escaped") == "true"; lastPills = i("lastPills")
                (o["items"] as? JsonArray)?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let { n -> items += n } }
            }
        }
    }
}

// ---------------------------------------------------------------------------- the game

class Outbreak(val playerId: String) {
    val actors = mutableListOf<Actor>()
    var round = 1
    val locked = mutableMapOf<String, Int>()            // door key → lock strength (0 = open)
    val loot = mutableMapOf<String, MutableList<String>>()
    val floor = mutableMapOf<String, MutableList<String>>()
    var locksOpen = 0
    var lockWork = 0                                     // progress on the current bus lock
    var gasSource: String? = null
    var gasRadius = 0
    var gasShut = false
    var gasDone = false
    var fullMoon = 0
    var blackout = 0
    var nextEvent = 6
    var over: String? = null                            // "escaped" | "turned"
    val log = mutableListOf<String>()                   // everything (with round headers)
    val roundLog = mutableListOf<String>()              // this round only (for narration)
    var banner: Pair<String, String>? = null
    var rnd: Random = Random.Default

    val player get() = actors.first { it.id == playerId }
    fun actor(id: String) = actors.firstOrNull { it.id == id }
    fun inRoom(room: String) = actors.filter { it.active && it.room == room }
    fun followers(of: Actor) = actors.filter { it.active && it.leader == of.id && !it.isMonster }
    fun maxFollowers(a: Actor) = if (a.ability == "charmer") 3 else 2
    val lockTurns get() = if (player.ability == "mechanic") 1 else 2

    private fun say(s: String) { log += s; roundLog += s }
    private fun d6() = rnd.nextInt(1, 7)

    // ---- set-up
    companion object {
        const val BUS_LOCKS = 5
        const val MAX_ITEMS = 4

        fun new(playerTemplate: String, survivors: Int, werewolves: Int, dragons: Int, rnd: Random = Random.Default): Outbreak {
            val g = Outbreak("s_$playerTemplate")
            g.rnd = rnd
            val others = Cast.templates.filter { it.id != playerTemplate }.shuffled(rnd).take((survivors - 1).coerceIn(0, 8))
            val starts = Town.rooms.filter { it.id != "depot" && it.id != "cemetery" }.map { it.id }.shuffled(rnd)
            val chosen = listOf(Cast.byId[playerTemplate] ?: Cast.builtin[0]) + others
            chosen.forEachIndexed { i, t ->
                g.actors += Actor("s_${t.id}", "survivor", t.name, t.id, t.path.ifBlank { if (rnd.nextBoolean()) "werewolf" else "dragon" },
                    if (i == 0) "square" else starts[i % starts.size], t.attack, t.dodge, t.speed, t.charisma).apply { items += t.start }
            }
            repeat(werewolves.coerceIn(0, 6)) { n ->
                g.actors += Actor("m_wolf$n", "monster", "Werewolf ${n + 1}", null, "werewolf",
                    listOf("cemetery", "river", "allotments")[n % 3], 3, 3, 3, 0)
            }
            repeat(dragons.coerceIn(0, 4)) { n ->
                g.actors += Actor("m_dragon$n", "monster", "Dragon ${n + 1}", null, "dragon",
                    listOf("farm", "cemetery", "clinic")[n % 3], 4, 1, 1, 0)
            }
            Town.rooms.forEach { g.loot[it.id] = it.loot.shuffled(rnd).toMutableList() }
            g.log += "Round 1"
            g.say("You're in the Town Square. Get to the Bus Depot, open all $BUS_LOCKS bus locks, and get out before you turn.")
            return g
        }

        fun fromJson(o: JsonObject): Outbreak {
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            fun i(k: String) = (o[k] as? JsonPrimitive)?.intOrNull ?: 0
            val g = Outbreak(s("player")!!)
            (o["actors"] as? JsonArray)?.forEach { g.actors += Actor.from(it as JsonObject) }
            g.round = i("round"); g.locksOpen = i("locksOpen"); g.lockWork = i("lockWork")
            g.gasSource = s("gasSource"); g.gasRadius = i("gasRadius"); g.gasShut = s("gasShut") == "true"; g.gasDone = s("gasDone") == "true"
            g.fullMoon = i("fullMoon"); g.blackout = i("blackout"); g.nextEvent = i("nextEvent"); g.over = s("over")
            (o["locked"] as? JsonObject)?.forEach { (k, v) -> g.locked[k] = (v as JsonPrimitive).intOrNull ?: 0 }
            fun lists(key: String, into: MutableMap<String, MutableList<String>>) =
                (o[key] as? JsonObject)?.forEach { (k, v) -> into[k] = (v as JsonArray).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toMutableList() }
            lists("loot", g.loot); lists("floor", g.floor)
            (o["log"] as? JsonArray)?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let { l -> g.log += l } }
            return g
        }
    }

    fun json(): JsonObject = buildJsonObject {
        put("player", playerId); put("actors", JsonArray(actors.map { it.json() }))
        put("round", round); put("locksOpen", locksOpen); put("lockWork", lockWork)
        gasSource?.let { put("gasSource", it) }; put("gasRadius", gasRadius); put("gasShut", gasShut); put("gasDone", gasDone)
        put("fullMoon", fullMoon); put("blackout", blackout); put("nextEvent", nextEvent); over?.let { put("over", it) }
        put("locked", JsonObject(locked.mapValues { JsonPrimitive(it.value) }))
        fun lists(m: Map<String, List<String>>) = JsonObject(m.mapValues { e -> JsonArray(e.value.map { JsonPrimitive(it) }) })
        put("loot", lists(loot)); put("floor", lists(floor))
        put("log", buildJsonArray { log.takeLast(400).forEach { add(JsonPrimitive(it)) } })
    }

    // ---- doors
    fun isLocked(a: String, b: String) = (Town.door(a, b)?.let { locked[it.key] } ?: 0) > 0
    fun exits(room: String) = Town.doorsOf(room).map { it.other(room) }

    // ---- what the player can do now
    sealed class Action(val label: String, val kind: String) {
        class Move(val to: String, label: String) : Action(label, "move")
        class Lock(val to: String, label: String) : Action(label, "lock")
        class Unlock(val to: String, label: String) : Action(label, "unlock")
        class Search : Action("Search this room", "search")
        class Take(val item: String) : Action("Pick up ${Items.name(item)}", "take")
        class Attack(val target: String, label: String) : Action(label, "attack")
        class Recruit(val target: String, label: String) : Action(label, "recruit")
        class Use(val item: String, label: String) : Action(label, "use")
        class WorkLock(label: String) : Action(label, "bus")
        class Escape : Action("Escape on the bus!", "escape")
        class ShutValve : Action("Shut the gas valve", "valve")
        class Wait : Action("Wait", "wait")
    }

    fun actions(): List<Action> {
        val p = player
        if (over != null) return emptyList()
        val out = mutableListOf<Action>()
        val here = p.room
        val monsters = inRoom(here).filter { it.isMonster }
        monsters.forEach { m ->
            out += Action.Attack(m.id, "Attack ${m.name}" + if (m.stunned > 0) " (stunned)" else "")
        }
        for (to in exits(here)) {
            val name = Town.byId[to]!!.name
            val lockedNow = isLocked(here, to)
            if (!lockedNow) out += Action.Move(to, if (p.pinned > 0) "Move to $name (you're pinned!)" else "Move to $name")
            val door = Town.door(here, to)!!
            if (door.lockable) out += if (lockedNow) Action.Unlock(to, "Unlock the door to $name") else Action.Lock(to, "Lock the door to $name")
        }
        if (here == "depot") {
            out += if (locksOpen < BUS_LOCKS) Action.WorkLock("Work on bus lock ${locksOpen + 1} of $BUS_LOCKS ($lockWork of $lockTurns turns done)")
            else Action.Escape()
        }
        if (here == "garage" && gasSource != null && !gasShut) out += Action.ShutValve()
        (floor[here] ?: emptyList()).distinct().forEach { out += Action.Take(it) }
        out += Action.Search()
        inRoom(here).filter { !it.isMonster && it.id != p.id && it.leader != p.id }.forEach { s ->
            out += Action.Recruit(s.id, "Recruit ${s.name} (${recruitChance(s)}%)")
        }
        p.items.distinct().filter { it == "pills" || it == "medkit" }.forEach {
            out += Action.Use(it, "Use ${Items.name(it)}")
        }
        out += Action.Wait()
        return out
    }

    fun recruitChance(s: Actor): Int {
        val p = player
        if (followers(p).size >= maxFollowers(p)) return 0
        var c = 30 + 12 * p.charisma - 8 * s.stage
        if (p.ability == "teacher") c += 20
        if (inRoom(p.room).any { it.isMonster }) c -= 15
        return c.coerceIn(5, 95)
    }

    // ---- a full round: the player's action, then everyone else
    /** Is this (possibly stale, e.g. a double tap) action still on offer right now? */
    fun stillValid(a: Action) = actions().any { it.kind == a.kind && it.label.substringBefore(" (") == a.label.substringBefore(" (") }

    fun play(action: Action) {
        if (over != null) return
        if (!stillValid(action)) return
        roundLog.clear()
        banner = null
        val p = player
        act(p, action)
        if (over == null) {
            val order = actors.filter { it.active && it.id != p.id && it.leader != p.id }
                .sortedByDescending { it.speed * 10 + rnd.nextInt(10) }
            for (a in order) {
                if (over != null) break
                if (!a.active) continue
                if (a.isMonster) monsterTurn(a) else if (a.leader == null) survivorTurn(a)
                if (a.isMonster && a.path == "werewolf" && fullMoon > 0 && a.active) monsterTurn(a)
            }
        }
        endOfRound()
    }

    private fun act(p: Actor, a: Action) {
        when (a) {
            is Action.Move -> {
                if (p.pinned > 0) { say("${p.name} struggles but can't break free."); return }
                move(p, a.to)
                followers(p).forEach { f -> if (f.pinned == 0) f.room = a.to }
                val names = followers(p).joinToString { it.name }
                say("${you(p)} move${s(p)} to ${Town.byId[a.to]!!.name}" + if (names.isNotEmpty()) " with $names." else ".")
                describeRoom(p)
            }
            is Action.Lock -> {
                val door = Town.door(p.room, a.to) ?: return
                locked[door.key] = 3
                say("${you(p)} lock${s(p)} the door to ${Town.byId[a.to]!!.name}.")
            }
            is Action.Unlock -> {
                val door = Town.door(p.room, a.to) ?: return
                locked[door.key] = 0
                say("${you(p)} unlock${s(p)} the door to ${Town.byId[a.to]!!.name}.")
            }
            is Action.Search -> search(p)
            is Action.Take -> {
                if (p.items.size >= MAX_ITEMS) { say("Your hands are full."); return }
                floor[p.room]?.remove(a.item); p.items += a.item
                say("${you(p)} pick${s(p)} up the ${Items.name(a.item).lowercase()}.")
            }
            is Action.Attack -> actor(a.target)?.let { attack(p, it) }
            is Action.Recruit -> actor(a.target)?.let { t ->
                if (rnd.nextInt(100) < recruitChance(t)) {
                    t.leader = p.id; t.room = p.room
                    say("${t.name} joins you.")
                    say("${t.name}: \"${listOf("Lead the way.", "Okay. I'm with you.", "Better together than alone.", "Fine. Don't make me regret it.").random(rnd)}\"")
                } else say("${t.name} won't come with you. Not yet.")
            }
            is Action.Use -> use(p, a.item)
            is Action.Escape -> {
                p.escaped = true; followers(p).forEach { it.escaped = true }
                over = "escaped"
                say("The bus roars out of the depot with ${followers(p).size + 1} aboard. You made it.")
            }
            is Action.ShutValve -> { gasShut = true; say("${you(p)} wrench${es(p)} the valve shut. The gas thins out.") }
            is Action.Wait -> say("${you(p)} wait${s(p)}.")
            is Action.WorkLock -> {
                lockWork++
                if (lockWork >= lockTurns) {
                    lockWork = 0; locksOpen++
                    say(if (locksOpen >= BUS_LOCKS) "The last bus lock clicks open. Time to go!" else "Bus lock $locksOpen of $BUS_LOCKS opens.")
                } else say("${you(p)} work${s(p)} on the bus lock.")
            }
        }
    }

    private fun you(a: Actor) = if (a.id == playerId) "You" else a.name
    private fun s(a: Actor) = if (a.id == playerId) "" else "s"
    private fun es(a: Actor) = if (a.id == playerId) "" else "es"

    private fun describeRoom(p: Actor) {
        val others = inRoom(p.room).filter { it.id != p.id && it.leader != p.id }
        if (others.isEmpty()) say("Nobody else is here.")
        else say("Here: " + others.joinToString { it.name + if (it.isMonster) " (!)" else "" } + ".")
    }

    private fun move(a: Actor, to: String) { a.room = to }

    private fun search(a: Actor) {
        if (blackout > 0) { if (a.id == playerId) say("It's pitch black. You can't find anything."); return }
        val pile = loot[a.room] ?: mutableListOf()
        var found = pile.removeFirstOrNull()
        if (found == null && a.ability == "chemist" && a.room in setOf("pharmacy", "clinic")) found = "pills"
        if (found == null) { if (a.id == playerId) say("You search ${Town.byId[a.room]!!.name}. Nothing left here."); return }
        if (a.items.size < MAX_ITEMS) {
            a.items += found
            say("${you(a)} find${s(a)} ${article(found)}.")
        } else {
            floor.getOrPut(a.room) { mutableListOf() } += found
            if (a.id == playerId) say("You find ${article(found)}, but your hands are full. It's on the floor.")
        }
    }

    private fun article(item: String) = Items.name(item).let { if (it.endsWith("s")) it.lowercase() else "a " + it.lowercase() }

    private fun use(a: Actor, item: String) {
        if (!a.items.remove(item)) return
        var amount = if (item == "pills") 35 else 60
        if (a.ability == "nurse") amount = amount * 3 / 2
        if (a.stage >= 3) amount /= 2
        a.infection = (a.infection - amount).coerceAtLeast(0)
        if (item == "pills") a.lastPills = round
        say("${you(a)} use${s(a)} ${article(item)}. Infection −$amount.")
    }

    private fun attack(a: Actor, m: Actor) {
        val helpers = followers(a).count { it.room == a.room }
        var power = a.attack + a.weaponBonus() + helpers
        if (a.ability == "officer" && helpers > 0) power += 1
        if (a.ability == "farmer" && a.items.any { it == "axe" || it == "crowbar" }) power += 1
        if (d6() + power >= d6() + m.dodge + 2) {
            val heavy = a.weaponBonus() >= 2
            m.stunned = if (heavy) 2 else 1
            if ("shotgun" in a.items && rnd.nextInt(4) == 0) { a.items.remove("shotgun"); say("${you(a)} fire${s(a)} the last shell.") }
            say("${you(a)} hit${s(a)} ${m.name}. It reels back" + if (heavy) ", badly hurt." else ".")
            // free anyone it was pinning in this room
            inRoom(a.room).forEach { if (it.pinned > 0) it.pinned = 0 }
        } else say("${you(a)} swing${s(a)} at ${m.name} and miss${es(a)}.")
    }

    // ---- monsters
    private fun monsterTurn(m: Actor) {
        if (m.stunned > 0) { m.stunned--; return }
        val prey = inRoom(m.room).filter { !it.isMonster }
        if (prey.isNotEmpty()) {
            val target = prey.minByOrNull { it.dodge + rnd.nextInt(3) }!!
            if (inRoom(m.room).any { it.ability == "pastor" && !it.isMonster } && rnd.nextInt(4) == 0) {
                say("${m.name} hesitates, as if something holds it back."); return
            }
            if (d6() + m.attack >= d6() + target.dodge + 2) {
                var dmg = (if (m.path == "dragon") 22 else 15) + rnd.nextInt(10)
                if (target.ability == "farmer") dmg = dmg * 2 / 3
                if (fullMoon > 0) dmg += 5
                say("${m.name} ${if (m.path == "dragon") "rakes" else "bites"} ${if (target.id == playerId) "you" else target.name}. Infection +$dmg.")
                infect(target, dmg)
                if (m.path == "werewolf" && target.ability != "runner" && target.active) {
                    target.pinned = 1
                    if (target.id == playerId) say("${m.name} has you pinned. You can't leave this round.")
                }
            } else say("${m.name} lunges at ${if (target.id == playerId) "you" else target.name} and misses.")
            return
        }
        // hunt: one step towards the nearest survivor
        val step = nextStep(m.room) { r -> actors.any { it.active && !it.isMonster && it.room == r } } ?: run {
            exits(m.room).randomOrNull(rnd)
        } ?: return
        val door = Town.door(m.room, step)!!
        val lock = locked[door.key] ?: 0
        if (lock > 0) {
            locked[door.key] = lock - 1
            if (lock - 1 == 0) say("${m.name} smashes through the door between ${Town.byId[m.room]!!.name} and ${Town.byId[step]!!.name}.")
            else if (player.room == step || player.room == m.room) say("Something slams against the door to ${Town.byId[if (player.room == step) m.room else step]!!.name}.")
            return
        }
        val from = m.room
        m.room = step
        if (step == player.room) say("${m.name} bursts in from ${Town.byId[from]!!.name}!")
    }

    /** First room on the shortest path (ignoring locks) to a room matching goal. */
    private fun nextStep(start: String, goal: (String) -> Boolean): String? {
        val prev = mutableMapOf<String, String>()
        val queue = ArrayDeque(listOf(start))
        val seen = mutableSetOf(start)
        while (queue.isNotEmpty()) {
            val r = queue.removeFirst()
            if (r != start && goal(r)) {
                var cur = r
                while (prev[cur] != start) cur = prev[cur] ?: return null
                return cur
            }
            for (n in exits(r)) if (seen.add(n)) { prev[n] = r; queue += n }
        }
        return null
    }

    // ---- other survivors
    private fun survivorTurn(a: Actor) {
        if (a.stunned > 0) { a.stunned--; return }
        val danger = inRoom(a.room).filter { it.isMonster && it.stunned == 0 }
        if (danger.isNotEmpty()) {
            if (a.weaponBonus() >= 2 && rnd.nextBoolean()) { attack(a, danger.first()); return }
            if (a.pinned == 0) {
                val out = exits(a.room).filter { !isLocked(a.room, it) && inRoom(it).none { m -> m.isMonster } }
                out.randomOrNull(rnd)?.let { to ->
                    val seen = a.room == player.room
                    a.room = to
                    if (seen) say("${a.name} flees to ${Town.byId[to]!!.name}.")
                    return
                }
            }
        }
        if (a.infection >= 50 && a.items.any { it == "pills" || it == "medkit" }) { use(a, if ("medkit" in a.items) "medkit" else "pills"); return }
        if ((loot[a.room]?.isNotEmpty() == true) && rnd.nextInt(3) > 0) { search(a); return }
        if (rnd.nextInt(3) == 0) {
            exits(a.room).filter { !isLocked(a.room, it) }.randomOrNull(rnd)?.let { to ->
                val wasHere = a.room == player.room
                a.room = to
                if (wasHere) say("${a.name} leaves for ${Town.byId[to]!!.name}.")
                else if (to == player.room) say("${a.name} comes in from the corridor.")
            }
        }
    }

    // ---- infection
    private fun infect(t: Actor, amount: Int) {
        t.infection += amount
        while (t.infection >= 100 && t.active && !t.isMonster) {
            t.infection -= 100
            t.stage++
            when (t.stage) {
                1 -> t.speed += 1
                2 -> { t.attack += 1; t.charisma = (t.charisma - 1).coerceAtLeast(0) }
                3 -> { t.attack += 1; t.dodge += 1; t.charisma = (t.charisma - 1).coerceAtLeast(0) }
            }
            if (t.stage >= Stages.TURNED) {
                turn(t)
            } else {
                banner = (if (t.id == playerId) "STAGE ${t.stage}" else "${t.name.uppercase()}") to
                    "${if (t.id == playerId) "You're" else t.name + " is"} now ${Stages.name(t.path, t.stage).lowercase()}."
                say("${if (t.id == playerId) "You" else t.name} reach${if (t.id == playerId) "" else "es"} stage ${t.stage}: ${Stages.name(t.path, t.stage)}.")
            }
        }
    }

    private fun turn(t: Actor) {
        t.infection = 0
        if (t.id == playerId) {
            over = "turned"
            banner = "TURNED" to "You've become a ${Stages.name(t.path, Stages.TURNED).lowercase()}."
            say("The change takes you completely. You're a ${Stages.name(t.path, Stages.TURNED).lowercase()} now.")
            return
        }
        t.kind = "monster"; t.leader = null
        t.attack = if (t.path == "dragon") 4 else 3; t.dodge = if (t.path == "dragon") 1 else 3; t.speed = if (t.path == "dragon") 1 else 3
        actors.filter { it.leader == t.id }.forEach { it.leader = null }
        banner = "${t.name.uppercase()} TURNED" to "${t.name} is a ${Stages.name(t.path, Stages.TURNED).lowercase()} now."
        say("${t.name} has fully turned. ${t.name} is hunting with the others now.")
    }

    // ---- end of round: creeping infection, gas, events
    private fun endOfRound() {
        val p = player
        actors.filter { it.active && !it.isMonster && it.stage >= 1 }.forEach {
            infect(it, (if (fullMoon > 0) 6 else 3) + it.stage)
        }
        gasSource?.let { src ->
            if (!gasShut) {
                gasRadius++
                val reach = roomsWithin(src, gasRadius)
                actors.filter { it.active && !it.isMonster && it.room in reach && round - it.lastPills > 3 }.forEach {
                    infect(it, 6)
                    if (it.id == playerId) say("Monster gas stings your lungs. Infection +6.")
                }
            } else if (!gasDone) { gasDone = true; gasSource = null }
        }
        actors.forEach { if (it.pinned > 0 && !it.isMonster) it.pinned-- }
        if (fullMoon > 0) { fullMoon--; if (fullMoon == 0) say("The full moon slips behind the clouds.") }
        if (blackout > 0) { blackout--; if (blackout == 0) say("The power flickers back on.") }
        if (over == null && round >= nextEvent) event()
        if (over == null && p.stage >= Stages.TURNED) over = "turned"
        round++
        log += ""
        log += "Round $round"
    }

    fun roomsWithin(src: String, radius: Int): Set<String> {
        var frontier = setOf(src); val all = mutableSetOf(src)
        repeat(radius) { frontier = frontier.flatMap { exits(it) }.filter { all.add(it) }.toSet() }
        return all
    }

    private fun event() {
        nextEvent = round + 5 + rnd.nextInt(4)
        val options = mutableListOf("supply", "blackout", "arrival")
        if (!gasDone && gasSource == null) options += "gas"
        if (round >= 10 && fullMoon == 0) options += "moon"
        when (options.random(rnd)) {
            "gas" -> {
                gasSource = "garage"; gasRadius = 0; gasShut = false
                banner = "MONSTER GAS" to "Monster gas is pouring out of the valve in the Garage. Shut the valve to stop it spreading. Suppression pills keep it out of you."
                say("MONSTER GAS: gas is pouring out of the valve in the Garage. Shut the valve to stop it spreading.")
            }
            "supply" -> {
                val room = Town.rooms.filter { !it.outdoor }.random(rnd)
                floor.getOrPut(room.id) { mutableListOf() }.addAll(listOf("pills", "medkit"))
                banner = "SUPPLY DROP" to "A supply crate crashed into the ${room.name}: pills and a med kit."
                say("SUPPLY DROP in ${room.name}.")
            }
            "blackout" -> {
                blackout = 3
                banner = "BLACKOUT" to "The power's out. Searching won't find anything for 3 rounds."
                say("BLACKOUT: the power is out.")
            }
            "moon" -> {
                fullMoon = 3
                banner = "FULL MOON" to "Werewolves move twice as fast and infection creeps quicker for 3 rounds."
                say("FULL MOON: the werewolves are frenzied.")
            }
            else -> {
                val n = actors.count { it.isMonster } + 1
                val path = if (rnd.nextInt(3) == 0) "dragon" else "werewolf"
                actors += Actor("m_new$round", "monster", if (path == "dragon") "Dragon $n" else "Werewolf $n", null, path, "cemetery",
                    if (path == "dragon") 4 else 3, if (path == "dragon") 1 else 3, if (path == "dragon") 1 else 3, 0)
                banner = "SOMETHING'S COMING" to "A ${path} has come out of the Cemetery."
                say("A new $path prowls out of the Cemetery.")
            }
        }
    }

    // ---- summary for the status line
    fun turnOrder(): List<Actor> = actors.filter { it.active && (it.room == player.room) }.sortedByDescending { it.speed }
}
