package com.abwbakr.citybuilder

import org.json.JSONObject
import android.os.Handler
import android.os.Looper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** TCP LAN room: host is authoritative and relays newline-delimited JSON events. */
class LanMultiplayer {
    @Volatile var onEvent: ((JSONObject) -> Unit)? = null
    @Volatile var onStatus: ((String) -> Unit)? = null
    @Volatile private var server: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var writer: PrintWriter? = null
    @Volatile private var hosting = false
    private val mainHandler = Handler(Looper.getMainLooper())
    val isHosting: Boolean get() = hosting
    private fun status(value: String) { mainHandler.post { onStatus?.invoke(value) } }
    private fun event(value: JSONObject) { mainHandler.post { onEvent?.invoke(value) } }
    private val peers = CopyOnWriteArrayList<Socket>()
    private val peerWriters = CopyOnWriteArrayList<PrintWriter>()

    fun host(port: Int = 47821) {
        close()
        thread(name = "abw-city-server") {
            try {
                val ss = ServerSocket(port)
                server = ss
                hosting = true
                status("الغرفة تعمل • المنفذ $port")
                while (!ss.isClosed) {
                    val peer = ss.accept()
                    peers.add(peer)
                    val out = PrintWriter(peer.getOutputStream(), true)
                    peerWriters.add(out)
                    status("اتصل لاعب جديد • ${peers.size} لاعب")
                    thread(name = "abw-city-peer") { readLoop(peer, true) }
                }
            } catch (e: Exception) {
                if (hosting) status("تعذر تشغيل الغرفة: ${e.localizedMessage}")
            }
        }
    }

    fun join(hostIp: String, port: Int = 47821, playerName: String = "لاعب", mode: String = "تعاوني") {
        close()
        thread(name = "abw-city-client") {
            try {
                val s = Socket(hostIp.trim(), port)
                client = s
                writer = PrintWriter(s.getOutputStream(), true)
                status("متصل بالمضيف $hostIp")
                writer?.println(JSONObject().put("type", "HELLO").put("name", playerName).put("mode", mode).toString())
                readLoop(s, false)
            } catch (e: Exception) {
                status("فشل الاتصال: ${e.localizedMessage}")
            }
        }
    }

    fun send(event: JSONObject) {
        val line = event.toString()
        if (hosting) broadcast(line) else writer?.println(line)
    }

    private fun readLoop(socket: Socket, fromPeer: Boolean) {
        try {
            val input = BufferedReader(InputStreamReader(socket.getInputStream()))
            while (true) {
                val line = input.readLine() ?: break
                val json = JSONObject(line)
                if (fromPeer) {
                    // The game layer validates and applies peer events before relaying them.
                    event(json)
                } else {
                    event(json)
                }
            }
        } catch (_: Exception) {
        } finally {
            if (fromPeer) {
                peers.remove(socket)
                peerWriters.removeIf { it.checkError() }
                status("غادر لاعب • ${peers.size} لاعب")
            } else {
                status("انقطع الاتصال بالمضيف")
            }
            try { socket.close() } catch (_: Exception) {}
        }
    }

    /** Relay a validated event from the host to every connected peer. */
    fun relay(event: JSONObject) {
        if (hosting) broadcast(event.toString())
    }

    private fun broadcast(line: String) {
        peerWriters.forEach { out ->
            try { out.println(line) } catch (_: Exception) {}
        }
    }

    fun close() {
        hosting = false
        try { server?.close() } catch (_: Exception) {}
        try { client?.close() } catch (_: Exception) {}
        peers.forEach { try { it.close() } catch (_: Exception) {} }
        peers.clear(); peerWriters.clear()
        writer = null; server = null; client = null
    }
}
