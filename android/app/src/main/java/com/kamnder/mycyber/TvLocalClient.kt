package com.kamnder.mycyber

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket

data class LocalTv(val deviceName: String, val host: String, val port: Int, val token: String)

object TvLocalClient {
    private const val PREFS = "mycyber_local_tvs"
    private const val DEVICES = "devices"
    private const val TV_PORT = 38888

    fun load(context: Context): List<LocalTv> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(DEVICES, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                LocalTv(item.optString("deviceName", item.optString("name", "شاشة")),
                    item.optString("host"), item.optInt("port", TV_PORT), item.optString("token"))
                    .takeIf { it.deviceName.isNotBlank() && it.host.isNotBlank() && it.token.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun findByDeviceName(context: Context, deviceName: String): LocalTv? {
        val target = deviceName.trim().replace(Regex("\\s+"), " ")
        return load(context).firstOrNull {
            it.deviceName.trim().replace(Regex("\\s+"), " ").equals(target, ignoreCase = true)
        }
    }

    fun pair(host: String, pin: String, deviceName: String): LocalTv {
        require(host.isNotBlank()) { "أدخل عنوان IP للشاشة." }
        require(deviceName.isNotBlank()) { "أدخل اسم الجهاز كما يظهر في لوحة MY CYBER." }
        require(pin.matches(Regex("^[0-9]{6}$"))) { "رمز الاقتران يجب أن يتكون من 6 أرقام." }
        val response = request(host, TV_PORT, JSONObject().put("action", "PAIR").put("pin", pin))
        if (!response.optBoolean("ok") || !response.optBoolean("paired"))
            throw IllegalStateException(response.optString("error", "PAIRING_FAILED"))
        val token = response.optString("token")
        if (token.isBlank()) throw IllegalStateException("لم يصل مفتاح الاقتران من الشاشة.")
        return LocalTv(deviceName, host, response.optInt("port", TV_PORT), token)
    }

    fun command(tv: LocalTv, action: String, sessionId: String? = null): String {
        require(action == "SET_BLACK" || action == "SET_ACTIVE" || action == "GET_STATE")
        val response = request(tv.host, tv.port,
            JSONObject().put("action", action).put("token", tv.token).apply { if (!sessionId.isNullOrBlank()) put("sessionId", sessionId) })
        if (!response.optBoolean("ok"))
            throw IllegalStateException(response.optString("error", "COMMAND_FAILED"))
        return response.optString("state", "OK")
    }

    fun save(context: Context, tv: LocalTv) {
        val all = load(context).filterNot { it.deviceName == tv.deviceName || it.host == tv.host }
        val array = JSONArray()
        (all + tv).forEach {
            array.put(JSONObject().put("deviceName", it.deviceName).put("host", it.host)
                .put("port", it.port).put("token", it.token))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(DEVICES, array.toString()).apply()
    }

    private fun request(host: String, port: Int, payload: JSONObject): JSONObject {
        // The TV service starts its TCP listener on a worker thread. On the first
        // app launch the phone can issue START before the socket has finished binding.
        // Retry connection establishment only; never resend a command after a socket
        // has connected, because SET_ACTIVE/SET_BLACK may already have been executed.
        var socket: Socket? = null
        var lastConnectError: java.io.IOException? = null
        for (attempt in 0 until 10) {
            val candidate = Socket()
            try {
                candidate.connect(InetSocketAddress(host, port), 1500)
                socket = candidate
                break
            } catch (error: java.io.IOException) {
                runCatching { candidate.close() }
                lastConnectError = error
                if (attempt < 9) {
                    try { Thread.sleep(500L) } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IllegalStateException("تم إلغاء الاتصال بالشاشة.", error)
                    }
                }
            }
        }
        val connected = socket ?: throw IllegalStateException(
            "الشاشة لم تجهز استقبال الأوامر بعد. حاول مرة أخرى.",
            lastConnectError
        )
        connected.use { activeSocket ->
            // Session commands can take several seconds while the TV switches activities and restores its overlay.
            activeSocket.soTimeout = 20000
            val writer = PrintWriter(activeSocket.getOutputStream(), true)
            val reader = BufferedReader(InputStreamReader(activeSocket.getInputStream(), Charsets.UTF_8))
            writer.println(payload.toString())
            val line = reader.readLine() ?: throw IllegalStateException("لم يصل رد من الشاشة.")
            if (line.length > 4096) throw IllegalStateException("رد الشاشة أكبر من المسموح.")
            return JSONObject(line)
        }
    }
}
