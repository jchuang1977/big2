package com.jchuang.big2.server

import com.google.gson.Gson
import com.jchuang.big2.core.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.routing.*
import io.ktor.server.response.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import java.io.File
import java.time.Duration

fun main() {
    val hub = Hub(File(System.getenv("BIG2_DATA") ?: "server-data"))
    val gson = Gson()
    embeddedServer(Netty, host = System.getenv("BIG2_BIND") ?: "127.0.0.1", port = (System.getenv("PORT") ?: "8787").toInt()) {
        install(WebSockets) { pingPeriod = Duration.ofSeconds(10); timeout = Duration.ofSeconds(20); maxFrameSize = 16 * 1024 }
        val ticker = launch(Dispatchers.Default) { while (isActive) { delay(500); hub.tick() } }
        environment.monitor.subscribe(ApplicationStopping) { ticker.cancel() }
        routing {
            get("/health") { call.respondText("Big2 ready") }
            webSocket("/play") {
                val token = call.request.headers["Authorization"]?.removePrefix("Bearer ") ?: ""
                val client = try { hub.connect(token) } catch (_: IllegalArgumentException) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid visitor")); return@webSocket
                }
                val sender = launch { for (reply in client.out) send(Frame.Text(gson.toJson(reply))) }
                try {
                    client.out.trySend(hub.command(client, Command("SYNC")))
                    for (frame in incoming) if (frame is Frame.Text) {
                        val cmd = try { gson.fromJson(frame.readText(), Command::class.java) } catch (_: Exception) { null }
                        if (cmd == null) { send(Frame.Text(gson.toJson(Reply("error", message = "訊息格式錯誤")))); continue }
                        val reply = hub.command(client, cmd)
                        client.out.send(reply)
                    }
                } finally { hub.disconnect(client); sender.cancel() }
            }
        }
    }.start(wait = true)
}
