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

    fun findByDeviceName(context: Context, deviceName: String): LocalTv? =
        load(context).singleOrNull { it.deviceName == deviceName }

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

    fun command(tv: LocalTv, action: String): String {
        require(action == "SET_BLACK" || action == "SET_ACTIVE" || action == "GET_STATE")
        val response = request(tv.host, tv.port,
            JSONObject().put("action", action).put("token", tv.token))
        if (!response.optBoolean("ok"))
            throw IllegalStateException(response.optString("error", "COMMAND_FAILED"))

        // Do not treat a TCP reply as proof that the requested screen state
        // changed. The TV service must explicitly report its overlay state.
        if (!response.has("overlayVisible"))
            throw IllegalStateException("رد الشاشة لا يحتوي على حالة العرض؛ حدّث تطبيق MY CYBER TV.")
        val visible = response.optBoolean("overlayVisible")
        val frameVisible = response.optBoolean("activeFrameVisible")
        if (action == "SET_BLACK" && (!visible || frameVisible))
            throw IllegalStateException("وصل الأمر، لكن التلفزيون لم يؤكد ظهور القفل واختفاء إطار الجلسة.")
        if (action == "SET_ACTIVE" && (visible || !frameVisible))
            throw IllegalStateException("وصل الأمر، لكن التلفزيون لم يؤكد اختفاء القفل وظهور الإطار الشفاف.")
        if (action == "GET_STATE" && !response.has("activeFrameVisible"))
            throw IllegalStateException("رد الشاشة لا يحتوي على حالة إطار الجلسة؛ حدّث تطبيق MY CYBER TV.")
        val state = response.optString("state", if (visible) "BLACK" else if (frameVisible) "ACTIVE_FRAME" else "NO_DISPLAY_LAYER")
        return if (action == "GET_STATE") "$state • ${when { visible -> "واجهة القفل ظاهرة"; frameVisible -> "إطار الجلسة ظاهر"; else -> "لا توجد طبقة عرض مؤكدة" }}" else state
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
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 4000)
            socket.soTimeout = 5000
            val writer = PrintWriter(socket.getOutputStream(), true)
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            writer.println(payload.toString())
            val line = reader.readLine() ?: throw IllegalStateException("لم يصل رد من الشاشة.")
            if (line.length > 4096) throw IllegalStateException("رد الشاشة أكبر من المسموح.")
            return JSONObject(line)
        }
    }
}
