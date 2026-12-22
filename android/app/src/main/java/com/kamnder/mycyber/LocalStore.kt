package com.kamnder.mycyber

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class LocalSession(
    val id: String,
    val deviceName: String,
    val startedAt: Long,
    val endsAt: Long?,
    val hourlyRatePiasters: Long,
    val status: String
)

class LocalStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "my_cyber_local.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE sessions (
            id TEXT PRIMARY KEY NOT NULL,
            device_name TEXT NOT NULL,
            started_at INTEGER NOT NULL,
            ends_at INTEGER,
            hourly_rate_piasters INTEGER NOT NULL,
            status TEXT NOT NULL DEFAULT 'active',
            ended_at INTEGER,
            amount_piasters INTEGER
        )""")
        db.execSQL("""CREATE TABLE devices (
            id TEXT PRIMARY KEY NOT NULL,
            name TEXT NOT NULL UNIQUE,
            type TEXT NOT NULL,
            hourly_rate_piasters INTEGER NOT NULL DEFAULT 0,
            created_at INTEGER NOT NULL
        )""")
        db.execSQL("""CREATE TABLE ledger (
            id TEXT PRIMARY KEY NOT NULL,
            session_id TEXT,
            kind TEXT NOT NULL,
            amount_piasters INTEGER NOT NULL,
            occurred_at INTEGER NOT NULL,
            description TEXT NOT NULL
        )""")
        db.execSQL("CREATE INDEX sessions_status_end ON sessions(status, ends_at)")
        db.execSQL("CREATE INDEX ledger_occurred_at ON ledger(occurred_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema upgrades are additive and must preserve shop records.
    }

    fun startSession(deviceName: String, durationMinutes: Int?, hourlyRatePiasters: Long): LocalSession {
        require(deviceName.isNotBlank())
        require(hourlyRatePiasters >= 0)
        require(durationMinutes == null || durationMinutes in 1..1440)
        val now = System.currentTimeMillis()
        val row = LocalSession(
            UUID.randomUUID().toString(), deviceName, now,
            durationMinutes?.let { now + it * 60_000L }, hourlyRatePiasters, "active"
        )
        writableDatabase.insertOrThrow("sessions", null, ContentValues().apply {
            put("id", row.id); put("device_name", row.deviceName); put("started_at", row.startedAt)
            if (row.endsAt == null) putNull("ends_at") else put("ends_at", row.endsAt)
            put("hourly_rate_piasters", row.hourlyRatePiasters); put("status", row.status)
        })
        return row
    }

    fun activeSessions(): List<LocalSession> {
        val rows = mutableListOf<LocalSession>()
        readableDatabase.query("sessions", null, "status = ?", arrayOf("active"),
            null, null, "started_at ASC").use { cursor ->
            while (cursor.moveToNext()) rows += LocalSession(
                cursor.getString(cursor.getColumnIndexOrThrow("id")),
                cursor.getString(cursor.getColumnIndexOrThrow("device_name")),
                cursor.getLong(cursor.getColumnIndexOrThrow("started_at")),
                if (cursor.isNull(cursor.getColumnIndexOrThrow("ends_at"))) null else cursor.getLong(cursor.getColumnIndexOrThrow("ends_at")),
                cursor.getLong(cursor.getColumnIndexOrThrow("hourly_rate_piasters")),
                cursor.getString(cursor.getColumnIndexOrThrow("status"))
            )
        }
        return rows
    }

    fun finishSession(sessionId: String, endedAt: Long = System.currentTimeMillis()): JSONObject? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val session = db.query("sessions", null, "id = ? AND status = 'active'",
                arrayOf(sessionId), null, null, null).use { cursor ->
                if (!cursor.moveToFirst()) return null
                LocalSession(
                    cursor.getString(cursor.getColumnIndexOrThrow("id")),
                    cursor.getString(cursor.getColumnIndexOrThrow("device_name")),
                    cursor.getLong(cursor.getColumnIndexOrThrow("started_at")),
                    if (cursor.isNull(cursor.getColumnIndexOrThrow("ends_at"))) null else cursor.getLong(cursor.getColumnIndexOrThrow("ends_at")),
                    cursor.getLong(cursor.getColumnIndexOrThrow("hourly_rate_piasters")),
                    cursor.getString(cursor.getColumnIndexOrThrow("status"))
                )
            }
            val boundedEnd = session.endsAt?.coerceAtMost(endedAt) ?: endedAt
            val elapsed = (boundedEnd - session.startedAt).coerceAtLeast(0L)
            val amount = (session.hourlyRatePiasters * elapsed / 3_600_000L)
            val changed = db.update("sessions", ContentValues().apply {
                put("status", "finished"); put("ended_at", boundedEnd); put("amount_piasters", amount)
            }, "id = ? AND status = 'active'", arrayOf(sessionId))
            if (changed != 1) return null
            db.insertOrThrow("ledger", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); put("session_id", sessionId)
                put("kind", "session_income"); put("amount_piasters", amount)
                put("occurred_at", boundedEnd); put("description", "جلسة ${session.deviceName}")
            })
            db.setTransactionSuccessful()
            return JSONObject().put("id", session.id).put("deviceName", session.deviceName)
                .put("startedAt", session.startedAt).put("endedAt", boundedEnd)
                .put("amountPiasters", amount).put("status", "finished")
        } finally { db.endTransaction() }
    }

    fun sessionsJson(): String {
        val array = JSONArray()
        readableDatabase.query("sessions", null, null, null, null, null, "started_at DESC", "200").use { cursor ->
            while (cursor.moveToNext()) {
                val item = JSONObject()
                    .put("id", cursor.getString(cursor.getColumnIndexOrThrow("id")))
                    .put("deviceName", cursor.getString(cursor.getColumnIndexOrThrow("device_name")))
                    .put("startedAt", cursor.getLong(cursor.getColumnIndexOrThrow("started_at")))
                    .put("hourlyRatePiasters", cursor.getLong(cursor.getColumnIndexOrThrow("hourly_rate_piasters")))
                    .put("status", cursor.getString(cursor.getColumnIndexOrThrow("status")))
                val endIndex = cursor.getColumnIndexOrThrow("ends_at")
                val amountIndex = cursor.getColumnIndexOrThrow("amount_piasters")
                if (!cursor.isNull(endIndex)) item.put("endsAt", cursor.getLong(endIndex))
                if (!cursor.isNull(amountIndex)) item.put("amountPiasters", cursor.getLong(amountIndex))
                array.put(item)
            }
        }
        return array.toString()
    }

    companion object {
        @Volatile private var instance: LocalStore? = null
        fun get(context: Context): LocalStore = instance ?: synchronized(this) {
            instance ?: LocalStore(context).also { instance = it }
        }
    }
}
