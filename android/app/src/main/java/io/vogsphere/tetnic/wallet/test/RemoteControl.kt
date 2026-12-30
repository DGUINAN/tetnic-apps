package io.vogsphere.tetnic.wallet.test

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * TEST-ONLY remote-control channel for the app.
 *
 * Bound to loopback (127.0.0.1) only. Started ONLY when BuildConfig.DEBUG && FLAVOR == "e2e"
 * (MainActivity): the e2e flavor installs as io.vogsphere.tetnic.wallet.e2e beside the real app,
 * and prod / release builds never start it. The class itself is still compiled into every build
 * (it lives in src/main); moving it to src/e2e is a follow-up so release carries no test code at all.
 *
 * Authenticated per run: a random token is generated at startup and printed to logcat.
 * The caller must include it in the `Authorization: Bearer <token>` header.
 *
 * Commands (POST /):
 *   {"cmd":"status"}                          -> {"ok":true,"screen":"<current screen>","loading":bool}
 *   {"cmd":"balances"}                        -> {"ok":true,"balances":[{asset,total,decimals,venue}]}
 *   {"cmd":"wallets"}                         -> {"ok":true,"wallets":[{id,label,address}]}
 *   {"cmd":"select","wallet":"<id>"}           -> {"ok":true,"selected":"<id>"}
 *   {"cmd":"send","currency":"<ticker>","amount":"<decimal>","to":"<address>"} -> {"ok":true,"tx":"<hash>"}
 *   {"cmd":"receive"}                         -> {"ok":true,"address":"<address>"}
 *   {"cmd":"trade","symbol":"<symbol>","side":"buy|sell","amount":"<decimal>"} -> {"ok":true,"fill":"<hash>"}
 *   {"cmd":"screen"}                          -> {"ok":true,"screen":"<current screen>"}
 */
class RemoteControl(
    private val context: Context,
    private val port: Int = 8765,
    private val onCommand: (JSONObject) -> JSONObject,
) {
    private val token: String = SecureRandom().let {
        val bytes = ByteArray(16); it.nextBytes(bytes)
        bytes.joinToString("") { "%02x".format(it) }
    }

    private var server: ServerSocket? = null
    private var running = false

    val authToken: String get() = token

    fun start() {
        if (running) return
        try {
            server = ServerSocket().apply { bind(InetSocketAddress("127.0.0.1", port)) }
            running = true
            Log.i(TAG, "RemoteControl listening on 127.0.0.1:$port (token: $token)")
            Thread { acceptLoop() }.start()
        } catch (e: Exception) {
            Log.e(TAG, "RemoteControl failed to start: ${e.message}")
        }
    }

    fun stop() {
        running = false
        server?.close()
        server = null
    }

    private fun acceptLoop() {
        while (running) {
            try {
                val socket = server?.accept() ?: break
                Thread { handle(socket) }.start()
            } catch (e: Exception) {
                if (running) Log.e(TAG, "accept error: ${e.message}")
                break
            }
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.use { s ->
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val writer = s.getOutputStream()
                // Parse HTTP request
                val requestLine = reader.readLine() ?: return
                val headers = mutableMapOf<String, String>()
                var line: String?
                while (reader.readLine().also { line = it } != null && line!!.isNotEmpty()) {
                    val idx = line!!.indexOf(':')
                    if (idx > 0) headers[line!!.substring(0, idx).trim().lowercase()] = line!!.substring(idx + 1).trim()
                }
                // Read body
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val body = if (contentLength > 0) {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = reader.read(buf, read, contentLength - read)
                        if (n < 0) break
                        read += n
                    }
                    String(buf, 0, read)
                } else ""

                val auth = headers["authorization"] ?: ""
                val expected = "Bearer $token"
                val authMatch = MessageDigest.isEqual(auth.toByteArray(), expected.toByteArray())
                val response = if (!authMatch) {
                    JSONObject().put("ok", false).put("error", "unauthorized")
                } else {
                    try {
                        val cmd = JSONObject(body)
                        onCommand(cmd)
                    } catch (e: Exception) {
                        JSONObject().put("ok", false).put("error", "bad request: ${e.message}")
                    }
                }

                val bodyStr = response.toString()
                val status = if (response.optBoolean("ok", false)) "200 OK" else "400 Bad Request"
                val responseStr = "HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bodyStr.length}\r\nConnection: close\r\n\r\n$bodyStr"
                writer.write(responseStr.toByteArray())
                writer.flush()
            }
        } catch (e: Exception) {
            Log.e(TAG, "handle error: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "RemoteControl"
    }
}
