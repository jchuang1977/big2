package com.jchuang.big2.server

import com.google.gson.Gson
import com.jchuang.big2.core.*
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom

data class Seat(val token: String, val name: String, var ready: Boolean = false, val ai: Boolean = false, var resigned: Boolean = false, val avatar: Int = 0)
data class Room(val id: String, val publicRoom: Boolean, var host: Int, val seats: MutableList<Seat?>,
    var game: Game? = null, var deadline: Long = 0, var mode: String = "", var aborted: Boolean = false,
    val actions: MutableSet<String> = mutableSetOf(), var updated: Long = 0, var lastHumanSeen: Long = 0)
class Client(val token: String, val out: Channel<Reply> = Channel(Channel.CONFLATED)) {
    var away = false
    var resumeAfter = -1L
    var window = 0L
    var commands = 0
}

/** All state changes, including timeout and reconnect, run under this monitor. */
class Hub(private val dataDir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val gson = Gson()
    private val rooms = linkedMapOf<String, Room>()
    private val clients = mutableMapOf<String, Client>()
    private val random = SecureRandom()

    init {
        dataDir.mkdirs()
        dataDir.listFiles { f -> f.extension == "json" }?.forEach { file ->
            try {
                val room = gson.fromJson(file.readText(), Room::class.java)
                // A process interruption must never turn into a player loss.
                if (room.game?.winner == -1) room.aborted = true
                rooms[room.id] = room
            } catch (_: Exception) { System.err.println("Unreadable room journal; ignored") }
        }
    }

    @Synchronized fun connect(token: String): Client {
        require(token.matches(Regex("[A-Za-z0-9-]{36,80}"))) { "請重新建立訪客身份" }
        require(clients.size < 128 || token in clients) { "服務忙碌，請稍後再試" }
        clients.remove(token)?.out?.close()
        val c = Client(token)
        find(token)?.let { room ->
            val g = room.game
            if (g != null && g.winner < 0 && g.turn == seatOf(room, token)) c.resumeAfter = g.revision
        }
        clients[token] = c
        return c
    }

    @Synchronized fun disconnect(c: Client) {
        if (clients[c.token] !== c) return
        clients.remove(c.token)
        c.out.close()
        publish()
    }

    private fun find(token: String) = rooms.values.firstOrNull { r -> r.seats.any { it?.token == token && !it.resigned } }
    private fun seatOf(r: Room, token: String) = r.seats.indexOfFirst { it?.token == token }
    private fun name(c: Command) = c.name.trim().take(18).ifEmpty { "玩家" }
    private fun save(r: Room) {
        r.updated = clock()
        val tmp = File(dataDir, "${r.id}.tmp")
        tmp.writeText(gson.toJson(r))
        try { Files.move(tmp.toPath(), File(dataDir, "${r.id}.json").toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
        catch (_: java.nio.file.AtomicMoveNotSupportedException) { Files.move(tmp.toPath(), File(dataDir, "${r.id}.json").toPath(), StandardCopyOption.REPLACE_EXISTING) }
    }

    @Synchronized fun command(client: Client, c: Command): Reply {
        if (clients[client.token] !== client) return Reply("error", message = "此身份已在另一連線使用")
        if (clock() - client.window >= 1000) { client.window = clock(); client.commands = 0 }
        if (++client.commands > 12) return Reply("error", message = "操作過於頻繁，請稍候")
        if (c.protocol != PROTOCOL || c.rules != RULES) return Reply("error", message = "版本不同，請更新 App")
        try {
            when (c.type) {
                "LIST" -> return list()
                "SYNC" -> return find(client.token)?.let { Reply("snapshot", snapshot = view(it, client)) } ?: list()
                "CREATE" -> {
                    require(c.avatar in 0 until AVATAR_COUNT) { "請選擇可用頭像" }
                    require(find(client.token) == null) { "請先離開原房間" }
                    require(rooms.size < 256) { "房間已滿，請稍後再試" }
                    var id: String
                    do { id = (100000 + random.nextInt(900000)).toString() } while (id in rooms)
                    val r = Room(id, c.publicRoom, 0, mutableListOf(Seat(client.token, name(c), avatar = c.avatar), null, null, null), lastHumanSeen = clock())
                    rooms[id] = r
                    save(r)
                }
                "JOIN" -> {
                    require(c.avatar in 0 until AVATAR_COUNT) { "請選擇可用頭像" }
                    val existing = find(client.token)
                    require(existing == null || existing.id == c.roomId) { "請先離開原房間" }
                    val r = rooms[c.roomId] ?: error("找不到房間，請確認房號")
                    if (existing == null) {
                        require(r.game == null) { "本局已開始，請等待下一局" }
                        val free = r.seats.indexOfFirst { it == null }
                        require(free >= 0) { "房間已滿" }
                        r.seats[free] = Seat(client.token, name(c), avatar = c.avatar)
                        resetReady(r)
                        save(r)
                    }
                }
                "BOTS", "REMOVE_BOTS" -> {
                    val r = owned(client)
                    require(seatOf(r, client.token) == r.host && r.game == null) { "只有房主能調整等候房" }
                    r.seats.indices.forEach { i ->
                        if (c.type == "BOTS" && r.seats[i] == null) r.seats[i] = Seat("AI-$i", "電腦 ${i + 1}", true, true)
                        if (c.type == "REMOVE_BOTS" && r.seats[i]?.ai == true) r.seats[i] = null
                    }
                    resetReady(r)
                    save(r)
                }
                "READY" -> {
                    val r = owned(client)
                    require(r.game == null) { "對局已開始" }
                    r.seats[seatOf(r, client.token)]!!.ready = true
                    if (r.seats.all { it != null && it.ready } && r.seats.filterNotNull().filter { !it.ai }.all { clients[it.token]?.away == false }) {
                        r.game = Engine.newGame()
                        r.actions.clear()
                        r.aborted = false
                        r.mode = if (r.seats.any { it?.ai == true }) "online_ai" else "online_human"
                        r.deadline = clock() + 30_000
                    }
                    save(r)
                }
                "PLAY", "PASS" -> {
                    val r = owned(client)
                    val g = r.game ?: error("尚未開局")
                    val seat = seatOf(r, client.token)
                    require(!r.aborted && g.winner < 0) { "這局已結束" }
                    require(c.gameId == g.id && c.actionId.length in 16..80) { "對局資料已更新，請重新同步" }
                    if (c.actionId in r.actions) return Reply("snapshot", snapshot = view(r, client))
                    require(c.revision == g.revision && c.turnId == g.revision && g.turn == seat) { "回合已更新，請重新選牌" }
                    require(client.resumeAfter < g.revision && !client.away) { "本回合由 AI 代打，下回合接手" }
                    if (clock() >= r.deadline) {
                        r.game = Engine.auto(g)
                        r.deadline = clock() + 30_000
                        save(r); publish()
                        return Reply("error", snapshot = view(r, client), message = "已逾時，AI 已代打")
                    }
                    r.game = if (c.type == "PASS") Engine.pass(g, seat) else Engine.play(g, seat, c.cards)
                    r.actions.add(c.actionId)
                    r.deadline = clock() + 30_000
                    save(r)
                }
                "AWAY", "BACK" -> {
                    client.away = c.type == "AWAY"
                    if (c.type == "BACK") find(client.token)?.game?.let { g ->
                        if (g.winner < 0 && g.turn == seatOf(owned(client), client.token)) client.resumeAfter = g.revision
                    }
                }
                "REMATCH" -> {
                    val r = owned(client)
                    require(r.aborted || (r.game?.winner ?: -1) >= 0) { "對局尚未結束" }
                    r.seats.indices.filter { r.seats[it]?.resigned == true }.forEach { r.seats[it] = null }
                    r.game = null; r.aborted = false; r.actions.clear()
                    resetReady(r)
                    r.host = r.seats.indexOfFirst { it != null && !it.ai }
                    save(r)
                }
                "LEAVE" -> {
                    val r = owned(client)
                    val seat = seatOf(r, client.token)
                    if (r.game != null) r.seats[seat]!!.resigned = true
                    else r.seats[seat] = null
                    if (r.host == seat) r.host = r.seats.indexOfFirst { it != null && !it.ai && !it.resigned }
                    if (r.game == null) resetReady(r)
                    if (r.seats.none { it != null && !it.ai && !it.resigned }) remove(r) else save(r)
                    publish()
                    return list()
                }
                else -> return Reply("error", message = "無法識別的操作")
            }
            publish()
            return find(client.token)?.let { Reply("snapshot", snapshot = view(it, client)) } ?: list()
        } catch (e: IllegalArgumentException) { return Reply("error", snapshot = find(client.token)?.let { view(it, client) }, message = e.message ?: "無法完成操作") }
        catch (e: IllegalStateException) { return Reply("error", snapshot = find(client.token)?.let { view(it, client) }, message = e.message ?: "請重新同步") }
    }

    private fun owned(c: Client) = find(c.token) ?: error("請先加入房間")
    private fun resetReady(r: Room) = r.seats.filterNotNull().forEach { it.ready = it.ai }
    private fun remove(r: Room) { rooms.remove(r.id); File(dataDir, "${r.id}.json").delete() }
    private fun list() = Reply("rooms", rooms = rooms.values.filter { it.publicRoom && it.game == null && it.seats.any { s -> s == null } }
        .map { r -> RoomInfo(r.id, r.seats.getOrNull(r.host)?.name ?: "玩家", r.seats.count { it != null && !it.ai }, r.seats.count { it?.ai == true }, r.seats.count { it != null }) })

    private fun view(r: Room, c: Client): Snapshot {
        val g = r.game
        val you = seatOf(r, c.token)
        return Snapshot(r.id, r.publicRoom, r.host, you, r.seats.mapIndexed { i, s ->
            SeatView(s?.name ?: "等待加入", s?.ai == true, s?.ready == true, s?.let { clients[it.token]?.away == false || it.ai } ?: false,
                g?.hands?.get(i)?.size ?: 0, s != null && !s.ai && (s.resigned || clients[s.token]?.let { it.away || (g != null && it.resumeAfter >= g.revision && g.turn == i) } != false), s?.avatar ?: 0)
        }, gameId = g?.id ?: "", revision = g?.revision ?: 0, turn = g?.turn ?: -1,
            table = g?.table ?: emptyList(), hand = if (you >= 0) g?.hands?.get(you) ?: emptyList() else emptyList(),
            passed = g?.passed ?: emptySet(), opening = g?.opening ?: true, winner = g?.winner ?: -1,
            deadline = r.deadline, events = g?.events ?: emptyList(), aborted = r.aborted, roundMode = r.mode,
            myTurnControl = g == null || (!c.away && c.resumeAfter < g.revision), serverNow = clock())
    }

    private fun publish() { clients.values.forEach { c -> c.out.trySend(find(c.token)?.let { Reply("snapshot", snapshot = view(it, c)) } ?: list()) } }

    @Synchronized fun tick() {
        val now = clock()
        rooms.values.toList().forEach { r ->
            if (r.seats.any { it != null && !it.ai && !it.resigned && clients[it.token]?.away == false }) r.lastHumanSeen = now
            if (now - r.lastHumanSeen > 90_000) {
                remove(r)
                return@forEach
            }
            val g = r.game ?: return@forEach
            if (r.aborted || g.winner >= 0) return@forEach
            val s = r.seats[g.turn]!!
            val botDue = s.ai || s.resigned
            if (now >= r.deadline || (botDue && now >= r.deadline - 29_000)) {
                r.game = Engine.auto(g)
                r.deadline = now + 30_000
                save(r)
            }
        }
        publish()
    }
}
