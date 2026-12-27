package com.jchuang.big2.server

import com.google.gson.Gson
import com.jchuang.big2.core.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class WireTest {
    private val gson=Gson()
    private class Peer : WebSocket.Listener {
        val incoming=LinkedBlockingQueue<String>()
        private val text=StringBuilder()
        override fun onOpen(webSocket:WebSocket){webSocket.request(1)}
        override fun onText(webSocket:WebSocket,data:CharSequence,last:Boolean):java.util.concurrent.CompletionStage<*>? {
            text.append(data)
            if(last){incoming.put(text.toString());text.setLength(0)}
            webSocket.request(1);return null
        }
    }
    @Test fun fourIndependentSocketsPlayCompleteGame() {
        val dir=Files.createTempDirectory("big2-wire").toFile()
        val hub=Hub(dir)
        val server=embeddedServer(Netty,port=0,host="127.0.0.1") {
            install(WebSockets)
            routing { webSocket("/play") {
                val client=hub.connect(call.request.headers["Authorization"]!!.removePrefix("Bearer "))
                val output=launch { for(r in client.out)send(Frame.Text(gson.toJson(r))) }
                try { for(f in incoming)if(f is Frame.Text)client.out.send(hub.command(client,gson.fromJson(f.readText(),Command::class.java))) }
                finally { hub.disconnect(client);output.cancel() }
            } }
        }.start(false)
        val port=kotlinx.coroutines.runBlocking { server.resolvedConnectors().first().port }
        val peers=(0..3).map { Peer() }
        val http=HttpClient.newHttpClient()
        val sockets=peers.map { http.newWebSocketBuilder().header("Authorization","Bearer ${UUID.randomUUID()}").buildAsync(URI("ws://127.0.0.1:$port/play"),it).join() }
        fun send(seat:Int,c:Command){sockets[seat].sendText(gson.toJson(c),true).join()}
        fun next(seat:Int,predicate:(Reply)->Boolean):Reply {
            val end=System.currentTimeMillis()+8000
            while(System.currentTimeMillis()<end){
                val raw=peers[seat].incoming.poll(1,TimeUnit.SECONDS)?:continue
                val reply=gson.fromJson(raw,Reply::class.java)
                if(predicate(reply))return reply
            }
            error("Timed out waiting for peer $seat")
        }
        try {
            send(0,Command("CREATE",avatar=8))
            val room=next(0){it.snapshot!=null}.snapshot!!.roomId
            for(i in 1..3){send(i,Command("JOIN",roomId=room,avatar=i));next(i){it.snapshot?.roomId==room}}
            for(i in 0..3)send(i,Command("READY"))
            var snap=next(0){it.snapshot?.gameId?.isNotEmpty()==true}.snapshot!!
            assertEquals(listOf(8,1,2,3),snap.seats.map { it.avatar })
            var steps=0
            while(snap.winner<0 && steps++<250){
                val seat=snap.turn
                send(seat,Command("SYNC"))
                val own=next(seat){it.snapshot?.let { view -> view.gameId==snap.gameId && view.revision==snap.revision && view.you==seat } == true}.snapshot!!
                assertEquals(snap.seats[seat].count,own.hand.size)
                val move=Engine.choose(Decision(own.hand,own.table,own.opening))
                // Avoid the production rate limit while preserving true socket delivery.
                Thread.sleep(200)
                send(seat,Command(if(move.isEmpty())"PASS"else "PLAY",cards=move,gameId=own.gameId,revision=own.revision,turnId=own.revision,actionId=UUID.randomUUID().toString()))
                snap=next(seat){it.snapshot?.let { view -> view.gameId==own.gameId && view.revision>own.revision } == true}.snapshot!!
            }
            assertTrue(snap.winner>=0)
            println("WIRE_COMPLETE steps=$steps winner=${snap.winner}")
        }finally{sockets.forEach { it.sendClose(WebSocket.NORMAL_CLOSURE,"done") };server.stop(200,1000);dir.deleteRecursively()}
    }
}
