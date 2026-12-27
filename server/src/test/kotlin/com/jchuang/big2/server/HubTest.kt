package com.jchuang.big2.server

import com.google.gson.Gson
import com.jchuang.big2.core.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.util.UUID

class HubTest {
    @Test fun avatarsAreSharedAndSurviveReconnectAndRestart() {
        val dir=Files.createTempDirectory("big2-avatar").toFile()
        val hub=Hub(dir)
        val host=hub.connect(UUID.randomUUID().toString())
        val guest=hub.connect(UUID.randomUUID().toString())
        val room=hub.command(host,Command("CREATE",avatar=8)).snapshot!!.roomId
        val joined=hub.command(guest,Command("JOIN",roomId=room,avatar=4)).snapshot!!
        assertEquals(listOf(8,4),joined.seats.take(2).map { it.avatar })
        assertEquals(joined.seats,hub.command(host,Command("SYNC")).snapshot!!.seats)
        hub.disconnect(guest)
        val returned=hub.connect(guest.token)
        assertEquals(4,hub.command(returned,Command("SYNC")).snapshot!!.seats[1].avatar)
        val restarted=Hub(dir)
        assertEquals(listOf(8,4),restarted.command(restarted.connect(host.token),Command("SYNC")).snapshot!!.seats.take(2).map { it.avatar })
        // Older clients omit this optional field and keep the first portrait.
        assertEquals(0,Gson().fromJson("{\"type\":\"CREATE\"}",Command::class.java).avatar)
        dir.deleteRecursively()
    }
    @Test fun invalidAvatarCannotCreateOrOccupyASeat() {
        val dir=Files.createTempDirectory("big2-avatar-invalid").toFile()
        val hub=Hub(dir)
        val host=hub.connect(UUID.randomUUID().toString())
        assertEquals("error",hub.command(host,Command("CREATE",avatar=-1)).type)
        assertNull(hub.command(host,Command("SYNC")).snapshot)
        val room=hub.command(host,Command("CREATE")).snapshot!!.roomId
        val guest=hub.connect(UUID.randomUUID().toString())
        assertEquals("error",hub.command(guest,Command("JOIN",roomId=room,avatar=AVATAR_COUNT)).type)
        assertEquals("等待加入",hub.command(host,Command("SYNC")).snapshot!!.seats[1].name)
        dir.deleteRecursively()
    }
    @Test fun finishedWinnerNameSurvivesTheirDeparture() {
        var now=1000L
        val dir=Files.createTempDirectory("big2-finish").toFile()
        val hub=Hub(dir){now}
        val clients=(0..3).map{hub.connect(UUID.randomUUID().toString())}
        val room=hub.command(clients[0],Command("CREATE",name="P0")).snapshot!!.roomId
        for(i in 1..3)hub.command(clients[i],Command("JOIN",roomId=room,name="P$i"))
        clients.forEach{hub.command(it,Command("READY"))}
        var snap=hub.command(clients[0],Command("SYNC")).snapshot!!
        repeat(250){
            if(snap.winner<0){
                now+=1000
                val own=hub.command(clients[snap.turn],Command("SYNC")).snapshot!!
                val move=Engine.choose(Decision(own.hand,own.table,own.opening))
                snap=hub.command(clients[own.turn],Command(if(move.isEmpty())"PASS"else"PLAY",cards=move,gameId=own.gameId,revision=own.revision,turnId=own.revision,actionId=UUID.randomUUID().toString())).snapshot!!
            }
        }
        assertTrue(snap.winner>=0)
        val winner=snap.winner
        hub.command(clients[winner],Command("LEAVE"))
        val remaining=hub.command(clients[(winner+1)%4],Command("SYNC")).snapshot!!
        assertEquals("P$winner",remaining.seats[winner].name)
        assertEquals(winner,remaining.winner)
        dir.deleteRecursively()
    }
    @Test fun allHumansDisconnectedExpiresEvenWhileBotsMove() {
        var now=1000L
        val dir=Files.createTempDirectory("big2-expire").toFile()
        val hub=Hub(dir) {now}
        val token=UUID.randomUUID().toString()
        val host=hub.connect(token)
        hub.command(host,Command("CREATE"));hub.command(host,Command("BOTS"));hub.command(host,Command("READY"))
        hub.tick()
        hub.disconnect(host)
        repeat(92){now+=1000;hub.tick()}
        val returned=hub.connect(token)
        assertNull(hub.command(returned,Command("SYNC")).snapshot)
        assertTrue(dir.listFiles { f -> f.extension=="json" }!!.isEmpty())
        dir.deleteRecursively()
    }
    @Test fun privacyReadyDedupReconnectAndRestart() {
        var now=1_000L
        val dir=Files.createTempDirectory("big2-test").toFile()
        val hub=Hub(dir) { now }
        val clients=(0..3).map { hub.connect(UUID.randomUUID().toString()) }
        var snap=hub.command(clients[0],Command("CREATE")).snapshot!!
        for(i in 1..3)hub.command(clients[i],Command("JOIN",roomId=snap.roomId,name="P$i"))
        clients.forEach { hub.command(it,Command("READY")) }
        val snaps=clients.map { hub.command(it,Command("SYNC")).snapshot!! }
        assertTrue(snaps.all { it.serverNow==now && it.deadline-it.serverNow==30_000L })
        assertTrue(snaps.all { it.hand.size==13 })
        assertEquals(52,snaps.flatMap { it.hand }.distinct().size)
        val json=Gson().toJson(snaps[0])
        assertFalse(json.contains("hands"));assertFalse(json.contains("token"))
        val actor=snaps[0].turn
        snap=snaps[actor]
        val move=Engine.choose(Decision(snap.hand,snap.table,snap.opening))
        val command=Command("PLAY",cards=move,revision=snap.revision,turnId=snap.revision,gameId=snap.gameId,actionId=UUID.randomUUID().toString())
        val after=hub.command(clients[actor],command).snapshot!!
        assertEquals(snap.revision+1,after.revision)
        assertEquals(after.revision,hub.command(clients[actor],command).snapshot!!.revision)
        assertEquals("error",hub.command(clients[(actor+2)%4],command.copy(actionId=UUID.randomUUID().toString())).type)
        val next=after.turn
        hub.disconnect(clients[next])
        val reconnect=hub.connect(clients[next].token)
        assertFalse(hub.command(reconnect,Command("SYNC")).snapshot!!.myTurnControl)
        now+=30_001;hub.tick()
        assertTrue(hub.command(reconnect,Command("SYNC")).snapshot!!.revision>after.revision)
        val restarted=Hub(dir) { now }
        val rc=restarted.connect(reconnect.token)
        assertTrue(restarted.command(rc,Command("SYNC")).snapshot!!.aborted)
        dir.deleteRecursively()
    }
    @Test fun aiConsentResetsAndRoomCannotOverfill() {
        val hub=Hub(Files.createTempDirectory("big2-room").toFile())
        val host=hub.connect(UUID.randomUUID().toString())
        val guest=hub.connect(UUID.randomUUID().toString())
        val room=hub.command(host,Command("CREATE",publicRoom=false)).snapshot!!
        assertTrue(hub.command(guest,Command("LIST")).rooms.isEmpty())
        hub.command(guest,Command("JOIN",roomId=room.roomId))
        hub.command(guest,Command("READY"))
        val fill=hub.command(host,Command("BOTS")).snapshot!!
        assertEquals(2,fill.seats.count { it.ai });assertFalse(fill.seats[1].ready)
        assertEquals("error",hub.command(guest,Command("REMOVE_BOTS")).type)
        val outsider=hub.connect(UUID.randomUUID().toString())
        assertEquals("error",hub.command(outsider,Command("JOIN",roomId=room.roomId)).type)
        hub.command(host,Command("READY"))
        assertEquals("",hub.command(host,Command("SYNC")).snapshot!!.gameId)
        assertTrue(hub.command(guest,Command("READY")).snapshot!!.gameId.isNotEmpty())
    }
}
