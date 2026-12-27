package com.kamnder.mycyber

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TvLockCommand(val id: String, val sessionId: String, val deviceName: String)

data class LocalSession(
    val id: String, val deviceName: String, val startedAt: Long,
    val endsAt: Long?, val hourlyRatePiasters: Long, val status: String,
    val playMode: String = "single", val shiftId: String? = null
)

class LocalStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "my_cyber_local.db", null, 11) {

    override fun onCreate(db: SQLiteDatabase) {
        createCoreTables(db)
        ensureDefaultCounters(db)
    }

    private fun createCoreTables(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS sessions (
            id TEXT PRIMARY KEY NOT NULL, device_name TEXT NOT NULL, started_at INTEGER NOT NULL,
            ends_at INTEGER, hourly_rate_piasters INTEGER NOT NULL,
            status TEXT NOT NULL DEFAULT 'active', ended_at INTEGER, amount_piasters INTEGER,
            play_mode TEXT NOT NULL DEFAULT 'single', shift_id TEXT)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS devices (
            id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL UNIQUE, type TEXT NOT NULL,
            hourly_rate_piasters INTEGER NOT NULL DEFAULT 0, multi_hourly_rate_piasters INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS ledger (
            id TEXT PRIMARY KEY NOT NULL, session_id TEXT, kind TEXT NOT NULL,
            amount_piasters INTEGER NOT NULL, occurred_at INTEGER NOT NULL, description TEXT NOT NULL, shift_id TEXT)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS drinks (
            id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL UNIQUE,
            price_piasters INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1,
            created_at INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS drink_orders (
            id TEXT PRIMARY KEY NOT NULL, drink_id TEXT, drink_name TEXT NOT NULL,
            quantity INTEGER NOT NULL, unit_price_piasters INTEGER NOT NULL,
            total_piasters INTEGER NOT NULL, session_id TEXT, occurred_at INTEGER NOT NULL, shift_id TEXT)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS inventory_items (
            id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL UNIQUE,
            price_piasters INTEGER NOT NULL, quantity INTEGER NOT NULL DEFAULT 0,
            active INTEGER NOT NULL DEFAULT 1, created_at INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS inventory_orders (
            id TEXT PRIMARY KEY NOT NULL, item_id TEXT, item_name TEXT NOT NULL,
            quantity INTEGER NOT NULL, unit_price_piasters INTEGER NOT NULL,
            total_piasters INTEGER NOT NULL, session_id TEXT NOT NULL,
            occurred_at INTEGER NOT NULL, shift_id TEXT)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS inventory_items_active ON inventory_items(active, name)")
        db.execSQL("CREATE INDEX IF NOT EXISTS inventory_orders_session ON inventory_orders(session_id)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS shop_profile (
            id INTEGER PRIMARY KEY CHECK(id=1), shop_name TEXT NOT NULL DEFAULT 'MY CYBER',
            currency TEXT NOT NULL DEFAULT 'EGP')""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS settings (
            key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS employees (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL UNIQUE, active INTEGER NOT NULL DEFAULT 1, created_at INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS shifts (id TEXT PRIMARY KEY NOT NULL, employee_id TEXT NOT NULL, employee_name TEXT NOT NULL, opened_at INTEGER NOT NULL, closed_at INTEGER, status TEXT NOT NULL DEFAULT 'open')""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS expenses (
            id TEXT PRIMARY KEY NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL,
            amount_piasters INTEGER NOT NULL, occurred_at INTEGER NOT NULL, shift_id TEXT)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS tv_lock_queue (
            id TEXT PRIMARY KEY NOT NULL, session_id TEXT NOT NULL UNIQUE, device_name TEXT NOT NULL,
            created_at INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
            status TEXT NOT NULL DEFAULT 'pending', last_error TEXT)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS tv_lock_queue_status ON tv_lock_queue(status, created_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS expenses_occurred_at ON expenses(occurred_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS expenses_shift ON expenses(shift_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS shifts_status ON shifts(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS sessions_status_end ON sessions(status, ends_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS ledger_occurred_at ON ledger(occurred_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS drink_orders_session ON drink_orders(session_id)")
        db.execSQL("INSERT OR IGNORE INTO shop_profile(id,shop_name,currency) VALUES(1,'MY CYBER','EGP')")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive migration: preserve all existing sessions, devices and ledger rows.
        createCoreTables(db)
        if (oldVersion < 10) db.execSQL("ALTER TABLE devices ADD COLUMN multi_hourly_rate_piasters INTEGER NOT NULL DEFAULT 0")
        if (oldVersion < 4) db.execSQL("ALTER TABLE sessions ADD COLUMN play_mode TEXT NOT NULL DEFAULT 'single'")
        if (oldVersion < 5) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS employees (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL UNIQUE, active INTEGER NOT NULL DEFAULT 1, created_at INTEGER NOT NULL)""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS shifts (id TEXT PRIMARY KEY NOT NULL, employee_id TEXT NOT NULL, employee_name TEXT NOT NULL, opened_at INTEGER NOT NULL, closed_at INTEGER, status TEXT NOT NULL DEFAULT 'open')""")
            db.execSQL("CREATE INDEX IF NOT EXISTS shifts_status ON shifts(status)")
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE sessions ADD COLUMN shift_id TEXT")
            db.execSQL("ALTER TABLE ledger ADD COLUMN shift_id TEXT")
            db.execSQL("ALTER TABLE drink_orders ADD COLUMN shift_id TEXT")
        }
        if (oldVersion < 7) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS expenses (
                id TEXT PRIMARY KEY NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL,
                amount_piasters INTEGER NOT NULL, occurred_at INTEGER NOT NULL, shift_id TEXT)""")
            db.execSQL("CREATE INDEX IF NOT EXISTS expenses_occurred_at ON expenses(occurred_at)")
            db.execSQL("CREATE INDEX IF NOT EXISTS expenses_shift ON expenses(shift_id)")
        }
        db.execSQL("CREATE INDEX IF NOT EXISTS sessions_shift ON sessions(shift_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS ledger_shift ON ledger(shift_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS drink_orders_shift ON drink_orders(shift_id)")
        ensureDefaultCounters(db)
    }

    private fun ensureDefaultCounters(db: SQLiteDatabase) {
        val count = db.rawQuery("SELECT COUNT(*) FROM devices", null).use { it.moveToFirst(); it.getInt(0) }
        if (count > 0) return
        val now = System.currentTimeMillis()
        for (number in 1..4) {
            val name = "PS4 $number"
            db.insertOrThrow("devices", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("name", name)
                put("type", "PlayStation 4")
                put("hourly_rate_piasters", 0L)
                put("created_at", now)
            })
        }
    }

    fun hasDevice(name: String): Boolean = readableDatabase.query(
        "devices", arrayOf("id"), "name=?", arrayOf(name.trim()), null, null, null
    ).use { it.moveToFirst() }

    fun addEmployee(name: String) {
        require(name.isNotBlank()) { "اكتب اسم الموظف." }
        writableDatabase.insertOrThrow("employees", null, ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("name", name.trim()); put("active", 1); put("created_at", System.currentTimeMillis())
        })
    }
    fun employeesJson(): String {
        val out = JSONArray()
        readableDatabase.query("employees", null, "active=1", null, null, null, "name COLLATE NOCASE ASC").use { c ->
            while (c.moveToNext()) out.put(JSONObject().put("id", c.getString(c.getColumnIndexOrThrow("id"))).put("name", c.getString(c.getColumnIndexOrThrow("name"))))
        }
        return out.toString()
    }
    fun removeEmployee(id: String) {
        val open = readableDatabase.rawQuery("SELECT COUNT(*) FROM shifts WHERE employee_id=? AND status='open'", arrayOf(id)).use { it.moveToFirst(); it.getInt(0) }
        require(open == 0) { "أغلق شيفت الموظف أولاً." }
        writableDatabase.update("employees", ContentValues().apply { put("active", 0) }, "id=?", arrayOf(id))
    }
    fun openShift(employeeId: String): JSONObject {
        val db = writableDatabase; db.beginTransaction()
        try {
            val count = db.rawQuery("SELECT COUNT(*) FROM shifts WHERE status='open'", null).use { it.moveToFirst(); it.getInt(0) }
            require(count == 0) { "يوجد شيفت مفتوح. أغلقه أولاً." }
            val name = db.query("employees", arrayOf("name"), "id=? AND active=1", arrayOf(employeeId), null, null, null).use { cur -> require(cur.moveToFirst()) { "الموظف غير موجود." }; cur.getString(0) }
            val now = System.currentTimeMillis(); val id = UUID.randomUUID().toString()
            db.insertOrThrow("shifts", null, ContentValues().apply { put("id",id); put("employee_id",employeeId); put("employee_name",name); put("opened_at",now); put("status","open") })
            db.setTransactionSuccessful()
            return JSONObject().put("id",id).put("employeeId",employeeId).put("employeeName",name).put("openedAt",now)
        } finally { db.endTransaction() }
    }
    fun closeShift(): JSONObject {
        val db = writableDatabase
        val row = db.query("shifts", null, "status='open'", null, null, null, "opened_at DESC", "1").use { cur ->
            require(cur.moveToFirst()) { "لا يوجد شيفت مفتوح." }
            JSONObject().put("id",cur.getString(cur.getColumnIndexOrThrow("id"))).put("employeeName",cur.getString(cur.getColumnIndexOrThrow("employee_name"))).put("openedAt",cur.getLong(cur.getColumnIndexOrThrow("opened_at")))
        }
        val now = System.currentTimeMillis()
        val changed = db.update("shifts", ContentValues().apply { put("closed_at",now); put("status","closed") }, "id=? AND status='open'", arrayOf(row.getString("id")))
        require(changed == 1) { "تعذر إغلاق الشيفت." }
        return row.put("closedAt",now).put("status","closed")
    }
    fun activeShiftJson(): String {
        val out = readableDatabase.query("shifts", null, "status='open'", null, null, null, "opened_at DESC", "1").use { cur ->
            if (!cur.moveToFirst()) JSONObject() else JSONObject().put("id",cur.getString(cur.getColumnIndexOrThrow("id"))).put("employeeId",cur.getString(cur.getColumnIndexOrThrow("employee_id"))).put("employeeName",cur.getString(cur.getColumnIndexOrThrow("employee_name"))).put("openedAt",cur.getLong(cur.getColumnIndexOrThrow("opened_at")))
        }
        return out.toString()
    }
    fun shiftsJson(): String {
        val out = JSONArray()
        readableDatabase.query("shifts", null, null, null, null, null, "opened_at DESC", "500").use { cur ->
            while (cur.moveToNext()) {
                val item = JSONObject().put("id",cur.getString(cur.getColumnIndexOrThrow("id"))).put("employeeName",cur.getString(cur.getColumnIndexOrThrow("employee_name"))).put("openedAt",cur.getLong(cur.getColumnIndexOrThrow("opened_at"))).put("status",cur.getString(cur.getColumnIndexOrThrow("status")))
                if (!cur.isNull(cur.getColumnIndexOrThrow("closed_at"))) item.put("closedAt",cur.getLong(cur.getColumnIndexOrThrow("closed_at")))
                out.put(item)
            }
        }
        return out.toString()
    }
    fun upsertDevice(name: String, type: String, singleRate: Long = 0L, multiRate: Long = 0L) {
        require(name.isNotBlank() && singleRate >= 0 && multiRate >= 0)
        val exists = readableDatabase.query("devices", arrayOf("id"), "name=?",
            arrayOf(name.trim()), null, null, null).use { it.moveToFirst() }
        if (exists) {
            writableDatabase.update("devices", ContentValues().apply { put("type", type) },
                "name=?", arrayOf(name.trim()))
        } else {
            writableDatabase.insertOrThrow("devices", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); put("name", name.trim())
                put("type", type); put("hourly_rate_piasters", singleRate); put("multi_hourly_rate_piasters", multiRate); put("created_at", System.currentTimeMillis())
            })
        }
    }

    fun updateDevice(oldName: String, newName: String, type: String, singleRate: Long, multiRate: Long) {
        require(oldName.isNotBlank() && newName.isNotBlank() && singleRate >= 0 && multiRate >= 0)
        val active = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sessions WHERE device_name=? AND status='active'", arrayOf(oldName)
        ).use { it.moveToFirst(); it.getInt(0) }
        require(active == 0) { "أنه الجلسة النشطة قبل تغيير اسم الجهاز." }
        val changed = writableDatabase.update("devices", ContentValues().apply {
            put("name", newName.trim()); put("type", type); put("hourly_rate_piasters", singleRate); put("multi_hourly_rate_piasters", multiRate)
        }, "name=?", arrayOf(oldName))
        require(changed == 1) { "الجهاز غير موجود." }
    }

    fun setDeviceRate(name: String, rate: Long) {
        require(rate >= 0)
        val changed = writableDatabase.update("devices", ContentValues().apply {
            put("hourly_rate_piasters", rate)
        }, "name=?", arrayOf(name))
        require(changed == 1) { "الجهاز غير موجود." }
    }

    fun deleteDevice(name: String) {
        val active = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sessions WHERE device_name=? AND status='active'", arrayOf(name)
        ).use { it.moveToFirst(); it.getInt(0) }
        require(active == 0) { "لا يمكن حذف جهاز لديه جلسة نشطة." }
        writableDatabase.delete("devices", "name=?", arrayOf(name))
    }

    fun devicesJson(): String {
        val out = JSONArray()
        readableDatabase.query("devices", null, null, null, null, null, "name ASC").use { c ->
            while (c.moveToNext()) out.put(JSONObject().put("id", c.getString(c.getColumnIndexOrThrow("id")))
                .put("name", c.getString(c.getColumnIndexOrThrow("name")))
                .put("type", c.getString(c.getColumnIndexOrThrow("type")))
                .put("hourlyRatePiasters", c.getLong(c.getColumnIndexOrThrow("hourly_rate_piasters")))
                .put("singleRatePiasters", c.getLong(c.getColumnIndexOrThrow("hourly_rate_piasters")))
                .put("multiRatePiasters", c.getLong(c.getColumnIndexOrThrow("multi_hourly_rate_piasters"))))
        }
        return out.toString()
    }

    fun startSession(deviceName: String, durationMinutes: Int?, hourlyRatePiasters: Long, playMode: String = "single"): LocalSession {
        require(deviceName.isNotBlank()); require(hourlyRatePiasters >= 0)
        require(playMode == "single" || playMode == "multi")
        require(durationMinutes == null || durationMinutes in 1..1440)
        val now = System.currentTimeMillis()
        val db = writableDatabase
        val alreadyActive = db.query("sessions", arrayOf("id"), "device_name=? AND status='active'",
            arrayOf(deviceName), null, null, null).use { it.moveToFirst() }
        require(!alreadyActive) { "يوجد مؤقّت نشط بالفعل لهذا العداد." }
        val shiftId = currentOpenShiftId(db)
        val row = LocalSession(UUID.randomUUID().toString(), deviceName, now,
            durationMinutes?.let { now + it * 60_000L }, hourlyRatePiasters, "active", playMode, shiftId)
        // A new session supersedes any delayed blackout queued by an older session
        // on this same counter. Otherwise the timer service could lock the TV
        // immediately after the new SET_ACTIVE command.
        db.update("tv_lock_queue", ContentValues().apply {
            put("status", "done")
            put("last_error", "SUPERSEDED_BY_NEW_SESSION")
        }, "device_name=? AND status='pending'", arrayOf(deviceName))
        db.insertOrThrow("sessions", null, ContentValues().apply {
            put("id", row.id); put("device_name", row.deviceName); put("started_at", row.startedAt)
            if (row.endsAt == null) putNull("ends_at") else put("ends_at", row.endsAt)
            put("hourly_rate_piasters", row.hourlyRatePiasters); put("status", row.status); put("play_mode", row.playMode)
            if (shiftId == null) putNull("shift_id") else put("shift_id", shiftId)
        })
        return row
    }

    fun activeSessions(): List<LocalSession> {
        val rows = mutableListOf<LocalSession>()
        readableDatabase.query("sessions", null, "status = ?", arrayOf("active"),
            null, null, "started_at ASC").use { c ->
            while (c.moveToNext()) rows += LocalSession(
                c.getString(c.getColumnIndexOrThrow("id")), c.getString(c.getColumnIndexOrThrow("device_name")),
                c.getLong(c.getColumnIndexOrThrow("started_at")),
                if (c.isNull(c.getColumnIndexOrThrow("ends_at"))) null else c.getLong(c.getColumnIndexOrThrow("ends_at")),
                c.getLong(c.getColumnIndexOrThrow("hourly_rate_piasters")),
                c.getString(c.getColumnIndexOrThrow("status")),
                c.getString(c.getColumnIndexOrThrow("play_mode")),
                if (c.isNull(c.getColumnIndexOrThrow("shift_id"))) null else c.getString(c.getColumnIndexOrThrow("shift_id")))
        }
        return rows
    }

    fun extendSession(sessionId: String, minutes: Int): Long {
        require(minutes in 1..1440) { "مدة التمديد من دقيقة إلى 24 ساعة." }
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val currentEnd = db.query("sessions", arrayOf("ends_at"), "id=? AND status='active'",
            arrayOf(sessionId), null, null, null).use { c ->
            require(c.moveToFirst()) { "الجلسة غير نشطة." }
            if (c.isNull(0)) null else c.getLong(0)
        }
        val newEnd = maxOf(currentEnd ?: now, now) + minutes * 60_000L
        val changed = db.update("sessions", ContentValues().apply { put("ends_at", newEnd) },
            "id=? AND status='active'", arrayOf(sessionId))
        require(changed == 1) { "تعذر تحديث المؤقّت." }
        return newEnd
    }

    fun finishSession(sessionId: String, endedAt: Long = System.currentTimeMillis()): JSONObject? {
        val db = writableDatabase; db.beginTransaction()
        try {
            val session = db.query("sessions", null, "id=? AND status='active'", arrayOf(sessionId),
                null, null, null).use { c ->
                if (!c.moveToFirst()) return null
                LocalSession(c.getString(c.getColumnIndexOrThrow("id")),
                    c.getString(c.getColumnIndexOrThrow("device_name")),
                    c.getLong(c.getColumnIndexOrThrow("started_at")),
                    if (c.isNull(c.getColumnIndexOrThrow("ends_at"))) null else c.getLong(c.getColumnIndexOrThrow("ends_at")),
                    c.getLong(c.getColumnIndexOrThrow("hourly_rate_piasters")),
                    c.getString(c.getColumnIndexOrThrow("status")),
                    c.getString(c.getColumnIndexOrThrow("play_mode")),
                    if (c.isNull(c.getColumnIndexOrThrow("shift_id"))) null else c.getString(c.getColumnIndexOrThrow("shift_id")))
            }
            val boundedEnd = session.endsAt?.coerceAtMost(endedAt) ?: endedAt
            val elapsed = (boundedEnd - session.startedAt).coerceAtLeast(0L)
            val sessionAmount = session.hourlyRatePiasters * elapsed / 3_600_000L
            val drinkAmount = db.rawQuery("SELECT COALESCE(SUM(total_piasters),0) FROM drink_orders WHERE session_id=?",
                arrayOf(sessionId)).use { it.moveToFirst(); it.getLong(0) }
            val inventoryAmount = db.rawQuery("SELECT COALESCE(SUM(total_piasters),0) FROM inventory_orders WHERE session_id=?",
                arrayOf(sessionId)).use { it.moveToFirst(); it.getLong(0) }
            val total = sessionAmount + drinkAmount + inventoryAmount
            val changed = db.update("sessions", ContentValues().apply {
                put("status", "finished"); put("ended_at", boundedEnd); put("amount_piasters", total)
            }, "id=? AND status='active'", arrayOf(sessionId))
            if (changed != 1) return null
            db.insertOrThrow("ledger", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); put("session_id", sessionId)
                put("kind", "session_income"); put("amount_piasters", sessionAmount)
                put("occurred_at", boundedEnd); put("description", "جلسة ${session.deviceName}")
                if (session.shiftId == null) putNull("shift_id") else put("shift_id", session.shiftId)
            })
            db.insertOrThrow("tv_lock_queue", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); put("session_id", session.id)
                put("device_name", session.deviceName); put("created_at", System.currentTimeMillis())
                put("attempts", 0); put("status", "pending")
            })
            db.setTransactionSuccessful()
            return JSONObject().put("id", session.id).put("deviceName", session.deviceName)
                .put("startedAt", session.startedAt).put("endedAt", boundedEnd)
                .put("sessionAmountPiasters", sessionAmount).put("drinkAmountPiasters", drinkAmount)
                .put("inventoryAmountPiasters", inventoryAmount)
                .put("amountPiasters", total).put("status", "finished")
        } finally { db.endTransaction() }
    }

    fun pendingTvLockCommands(): List<TvLockCommand> {
        val rows = mutableListOf<TvLockCommand>()
        readableDatabase.query("tv_lock_queue", arrayOf("id", "session_id", "device_name"),
            "status='pending' AND attempts < 10", null, null, null, "created_at ASC").use { c ->
            while (c.moveToNext()) rows += TvLockCommand(c.getString(0), c.getString(1), c.getString(2))
        }
        return rows
    }

    fun recordTvLockAttempt(id: String, delivered: Boolean, error: String = "") {
        val db = writableDatabase
        if (delivered) {
            db.update("tv_lock_queue", ContentValues().apply {
                put("status", "done"); putNull("last_error")
            }, "id=? AND status='pending'", arrayOf(id))
        } else {
            db.execSQL("""UPDATE tv_lock_queue
                SET attempts=attempts+1,
                    status=CASE WHEN attempts+1 >= 10 THEN 'failed' ELSE 'pending' END,
                    last_error=? WHERE id=? AND status='pending'""", arrayOf(error.take(300), id))
        }
    }

    fun resetFailedTvLockCommands() {
        writableDatabase.execSQL("UPDATE tv_lock_queue SET status='pending', attempts=0 WHERE status='failed'")
    }

    fun hasPendingTvLockCommands(): Boolean =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM tv_lock_queue WHERE status='pending' AND attempts < 10", null)
            .use { it.moveToFirst(); it.getInt(0) > 0 }

    fun addDrink(name: String, pricePiasters: Long) {
        require(name.isNotBlank() && pricePiasters >= 0)
        writableDatabase.insertOrThrow("drinks", null, ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("name", name.trim())
            put("price_piasters", pricePiasters); put("active", 1); put("created_at", System.currentTimeMillis())
        })
    }

    fun updateDrink(id: String, name: String, pricePiasters: Long) {
        require(name.isNotBlank() && pricePiasters >= 0)
        val changed = writableDatabase.update("drinks", ContentValues().apply {
            put("name", name.trim()); put("price_piasters", pricePiasters)
        }, "id=? AND active=1", arrayOf(id))
        require(changed == 1) { "المشروب غير موجود." }
    }

    fun deleteDrink(id: String) {
        val values = ContentValues().apply { put("active", 0) }
        writableDatabase.update("drinks", values, "id=?", arrayOf(id))
    }

    fun drinksJson(): String {
        val out = JSONArray()
        readableDatabase.query("drinks", null, "active=1", null, null, null, "name ASC").use { c ->
            while (c.moveToNext()) out.put(JSONObject().put("id", c.getString(c.getColumnIndexOrThrow("id")))
                .put("name", c.getString(c.getColumnIndexOrThrow("name")))
                .put("pricePiasters", c.getLong(c.getColumnIndexOrThrow("price_piasters"))))
        }
        return out.toString()
    }

    fun orderDrink(drinkId: String, quantity: Int, sessionId: String?): Long {
        require(quantity in 1..99)
        val db = writableDatabase; db.beginTransaction()
        try {
            val drink = db.query("drinks", null, "id=? AND active=1", arrayOf(drinkId), null, null, null).use { c ->
                if (!c.moveToFirst()) throw IllegalArgumentException("المشروب غير موجود.")
                c.getString(c.getColumnIndexOrThrow("name")) to c.getLong(c.getColumnIndexOrThrow("price_piasters"))
            }
            val orderShiftId = if (sessionId != null) {
                db.query("sessions", arrayOf("shift_id"), "id=? AND status='active'",
                    arrayOf(sessionId), null, null, null).use { cur ->
                    require(cur.moveToFirst()) { "الجلسة المحددة غير نشطة." }
                    if (cur.isNull(0)) null else cur.getString(0)
                }
            } else currentOpenShiftId(db)
            val total = drink.second * quantity
            val now = System.currentTimeMillis()
            db.insertOrThrow("drink_orders", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); put("drink_id", drinkId); put("drink_name", drink.first)
                put("quantity", quantity); put("unit_price_piasters", drink.second)
                put("total_piasters", total); if (sessionId == null) putNull("session_id") else put("session_id", sessionId)
                put("occurred_at", now); if (orderShiftId == null) putNull("shift_id") else put("shift_id", orderShiftId)
            })
            db.insertOrThrow("ledger", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); if (sessionId == null) putNull("session_id") else put("session_id", sessionId)
                put("kind", "drink_sale"); put("amount_piasters", total); put("occurred_at", now)
                put("description", "${drink.first} × $quantity")
                if (orderShiftId == null) putNull("shift_id") else put("shift_id", orderShiftId)
            })
            db.setTransactionSuccessful(); return total
        } finally { db.endTransaction() }
    }

    fun sessionDrinkOrdersJson(sessionId: String): String {
        val out = JSONArray()
        readableDatabase.query("drink_orders", null, "session_id=?", arrayOf(sessionId),
            null, null, "occurred_at ASC").use { c ->
            while (c.moveToNext()) {
                out.put(JSONObject()
                    .put("drinkName", c.getString(c.getColumnIndexOrThrow("drink_name")))
                    .put("quantity", c.getInt(c.getColumnIndexOrThrow("quantity")))
                    .put("unitPricePiasters", c.getLong(c.getColumnIndexOrThrow("unit_price_piasters")))
                    .put("totalPiasters", c.getLong(c.getColumnIndexOrThrow("total_piasters"))))
            }
        }
        return out.toString()
    }

    fun inventoryJson(): String {
        val out = JSONArray()
        readableDatabase.query("inventory_items", null, "active=1", null, null, null, "name COLLATE NOCASE ASC").use { c ->
            while (c.moveToNext()) out.put(JSONObject()
                .put("id", c.getString(c.getColumnIndexOrThrow("id")))
                .put("name", c.getString(c.getColumnIndexOrThrow("name")))
                .put("pricePiasters", c.getLong(c.getColumnIndexOrThrow("price_piasters")))
                .put("quantity", c.getInt(c.getColumnIndexOrThrow("quantity"))))
        }
        return out.toString()
    }

    fun addInventoryItem(name: String, pricePiasters: Long, quantity: Int) {
        require(name.isNotBlank()) { "اكتب اسم الصنف." }
        require(pricePiasters > 0L) { "سعر الصنف يجب أن يكون أكبر من صفر." }
        require(quantity >= 0) { "الكمية لا يمكن أن تكون سالبة." }
        writableDatabase.insertOrThrow("inventory_items", null, ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("name", name.trim())
            put("price_piasters", pricePiasters); put("quantity", quantity)
            put("active", 1); put("created_at", System.currentTimeMillis())
        })
    }

    fun updateInventoryItem(id: String, name: String, pricePiasters: Long, quantity: Int) {
        require(name.isNotBlank() && pricePiasters > 0L && quantity >= 0)
        val changed = writableDatabase.update("inventory_items", ContentValues().apply {
            put("name", name.trim()); put("price_piasters", pricePiasters); put("quantity", quantity)
        }, "id=? AND active=1", arrayOf(id))
        require(changed == 1) { "الصنف غير موجود." }
    }

    fun deleteInventoryItem(id: String) {
        val changed = writableDatabase.update("inventory_items", ContentValues().apply { put("active", 0) },
            "id=? AND active=1", arrayOf(id))
        require(changed == 1) { "الصنف غير موجود." }
    }

    fun orderInventoryItem(itemId: String, quantity: Int, sessionId: String): Long {
        require(quantity in 1..99) { "الكمية المطلوبة غير صحيحة." }
        require(sessionId.isNotBlank()) { "اختر جلسة نشطة." }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val item = db.query("inventory_items", arrayOf("name", "price_piasters", "quantity"),
                "id=? AND active=1", arrayOf(itemId), null, null, null).use { cur ->
                require(cur.moveToFirst()) { "الصنف غير موجود في المخزون." }
                Triple(cur.getString(0), cur.getLong(1), cur.getInt(2))
            }
            require(item.third >= quantity) { "الكمية المتاحة ${item.third} فقط، لا تكفي للطلب." }
            val shiftId = db.query("sessions", arrayOf("shift_id"), "id=? AND status='active'",
                arrayOf(sessionId), null, null, null).use { cur ->
                require(cur.moveToFirst()) { "الجلسة المحددة غير نشطة." }
                if (cur.isNull(0)) null else cur.getString(0)
            }
            val changed = db.update("inventory_items", ContentValues().apply {
                put("quantity", item.third - quantity)
            }, "id=? AND active=1 AND quantity>=?", arrayOf(itemId, quantity.toString()))
            require(changed == 1) { "تغير المخزون أثناء الطلب. حدّث القائمة وحاول مجدداً." }
            val total = item.second * quantity
            val now = System.currentTimeMillis()
            db.insertOrThrow("inventory_orders", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); put("item_id", itemId); put("item_name", item.first)
                put("quantity", quantity); put("unit_price_piasters", item.second)
                put("total_piasters", total); put("session_id", sessionId); put("occurred_at", now)
                if (shiftId == null) putNull("shift_id") else put("shift_id", shiftId)
            })
            db.insertOrThrow("ledger", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString()); put("session_id", sessionId)
                put("kind", "drink_sale"); put("amount_piasters", total); put("occurred_at", now)
                put("description", "مخزون: ${item.first} × $quantity")
                if (shiftId == null) putNull("shift_id") else put("shift_id", shiftId)
            })
            db.setTransactionSuccessful()
            return total
        } finally { db.endTransaction() }
    }

    fun sessionInventoryOrdersJson(sessionId: String): String {
        val out = JSONArray()
        readableDatabase.query("inventory_orders", null, "session_id=?", arrayOf(sessionId),
            null, null, "occurred_at ASC").use { c ->
            while (c.moveToNext()) out.put(JSONObject()
                .put("itemName", c.getString(c.getColumnIndexOrThrow("item_name")))
                .put("quantity", c.getInt(c.getColumnIndexOrThrow("quantity")))
                .put("unitPricePiasters", c.getLong(c.getColumnIndexOrThrow("unit_price_piasters")))
                .put("totalPiasters", c.getLong(c.getColumnIndexOrThrow("total_piasters"))))
        }
        return out.toString()
    }

    fun deleteInvoice(sessionId: String) = deleteInvoices(listOf(sessionId))

    fun deleteInvoices(sessionIds: Collection<String>) {
        val ids = sessionIds.distinct()
        require(ids.isNotEmpty()) { "لم يتم تحديد أي فاتورة." }
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { sessionId ->
                val status = db.query("sessions", arrayOf("status"), "id=?", arrayOf(sessionId),
                    null, null, null).use { c ->
                    require(c.moveToFirst()) { "إحدى الفواتير المحددة غير موجودة." }
                    c.getString(0)
                }
                require(status == "finished") { "لا يمكن حذف فاتورة جلسة غير منتهية." }
                db.delete("ledger", "session_id=?", arrayOf(sessionId))
                db.delete("drink_orders", "session_id=?", arrayOf(sessionId))
                db.delete("inventory_orders", "session_id=?", arrayOf(sessionId))
                db.delete("tv_lock_queue", "session_id=?", arrayOf(sessionId))
                val deleted = db.delete("sessions", "id=? AND status='finished'", arrayOf(sessionId))
                require(deleted == 1) { "تعذر حذف إحدى الفواتير المحددة." }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun sessionsJson(): String {
        val array = JSONArray()
        readableDatabase.query("sessions", null, null, null, null, null, "started_at DESC", "200").use { c ->
            while (c.moveToNext()) {
                val item = JSONObject().put("id", c.getString(c.getColumnIndexOrThrow("id")))
                    .put("deviceName", c.getString(c.getColumnIndexOrThrow("device_name")))
                    .put("startedAt", c.getLong(c.getColumnIndexOrThrow("started_at")))
                    .put("hourlyRatePiasters", c.getLong(c.getColumnIndexOrThrow("hourly_rate_piasters")))
                    .put("playMode", c.getString(c.getColumnIndexOrThrow("play_mode")))
                    .put("status", c.getString(c.getColumnIndexOrThrow("status")))
                val shiftIndex = c.getColumnIndexOrThrow("shift_id")
                if (!c.isNull(shiftIndex)) item.put("shiftId", c.getString(shiftIndex))
                val end = c.getColumnIndexOrThrow("ends_at"); val amount = c.getColumnIndexOrThrow("amount_piasters")
                if (!c.isNull(end)) item.put("endsAt", c.getLong(end))
                val ended = c.getColumnIndexOrThrow("ended_at")
                if (!c.isNull(ended)) item.put("endedAt", c.getLong(ended))
                if (!c.isNull(amount)) item.put("amountPiasters", c.getLong(amount))
                array.put(item)
            }
        }
        return array.toString()
    }

    fun addExpense(category: String, description: String, amountPiasters: Long) {
        require(category.isNotBlank()) { "اختر تصنيف المصروف." }
        require(description.isNotBlank()) { "اكتب وصف المصروف." }
        require(amountPiasters > 0L) { "قيمة المصروف يجب أن تكون أكبر من صفر." }
        val db = writableDatabase
        db.insertOrThrow("expenses", null, ContentValues().apply {
            put("id", UUID.randomUUID().toString()); put("category", category.trim())
            put("description", description.trim()); put("amount_piasters", amountPiasters)
            put("occurred_at", System.currentTimeMillis())
            val shiftId = currentOpenShiftId(db)
            if (shiftId == null) putNull("shift_id") else put("shift_id", shiftId)
        })
    }

    fun updateExpense(id: String, category: String, description: String, amountPiasters: Long) {
        require(category.isNotBlank() && description.isNotBlank() && amountPiasters > 0L)
        val changed = writableDatabase.update("expenses", ContentValues().apply {
            put("category", category.trim()); put("description", description.trim())
            put("amount_piasters", amountPiasters)
        }, "id=?", arrayOf(id))
        require(changed == 1) { "سجل المصروف غير موجود." }
    }

    fun deleteExpense(id: String) {
        val changed = writableDatabase.delete("expenses", "id=?", arrayOf(id))
        require(changed == 1) { "سجل المصروف غير موجود." }
    }

    fun expensesJson(): String {
        val out = JSONArray()
        readableDatabase.query("expenses", null, null, null, null, null, "occurred_at DESC", null).use { c ->
            while (c.moveToNext()) {
                val item = JSONObject().put("id", c.getString(c.getColumnIndexOrThrow("id")))
                    .put("category", c.getString(c.getColumnIndexOrThrow("category")))
                    .put("description", c.getString(c.getColumnIndexOrThrow("description")))
                    .put("amountPiasters", c.getLong(c.getColumnIndexOrThrow("amount_piasters")))
                    .put("occurredAt", c.getLong(c.getColumnIndexOrThrow("occurred_at")))
                if (!c.isNull(c.getColumnIndexOrThrow("shift_id"))) item.put("shiftId", c.getString(c.getColumnIndexOrThrow("shift_id")))
                out.put(item)
            }
        }
        return out.toString()
    }

    fun dailyReportJson(startAt: Long, endAt: Long): String {
        require(endAt > startAt) { "نطاق اليوم غير صحيح." }
        val db = readableDatabase
        fun sumLedger(kind: String): Long = db.rawQuery(
            "SELECT COALESCE(SUM(amount_piasters),0) FROM ledger WHERE kind=? AND occurred_at>=? AND occurred_at<?",
            arrayOf(kind, startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getLong(0) }
        val sessionIncome = sumLedger("session_income")
        val drinkIncome = sumLedger("drink_sale")
        val expenses = db.rawQuery(
            "SELECT COALESCE(SUM(amount_piasters),0) FROM expenses WHERE occurred_at>=? AND occurred_at<?",
            arrayOf(startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getLong(0) }
        val sessionCount = db.rawQuery(
            "SELECT COUNT(*) FROM sessions WHERE status='finished' AND ended_at>=? AND ended_at<?",
            arrayOf(startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getInt(0) }
        val drinkOrderCount = db.rawQuery(
            "SELECT COUNT(*) FROM drink_orders WHERE occurred_at>=? AND occurred_at<?",
            arrayOf(startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getInt(0) }
        return JSONObject().put("sessionIncome", sessionIncome).put("drinkIncome", drinkIncome)
            .put("totalIncome", sessionIncome + drinkIncome).put("expenses", expenses)
            .put("net", sessionIncome + drinkIncome - expenses)
            .put("sessionCount", sessionCount).put("drinkOrderCount", drinkOrderCount).toString()
    }

    fun monthlyReportJson(startAt: Long, endAt: Long): String {
        require(endAt > startAt) { "نطاق الشهر غير صحيح." }
        val db = readableDatabase
        fun sumLedger(kind: String): Long = db.rawQuery(
            "SELECT COALESCE(SUM(amount_piasters),0) FROM ledger WHERE kind=? AND occurred_at>=? AND occurred_at<?",
            arrayOf(kind, startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getLong(0) }
        val sessionIncome = sumLedger("session_income")
        val drinkIncome = sumLedger("drink_sale")
        val expenses = db.rawQuery(
            "SELECT COALESCE(SUM(amount_piasters),0) FROM expenses WHERE occurred_at>=? AND occurred_at<?",
            arrayOf(startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getLong(0) }
        val sessionCount = db.rawQuery(
            "SELECT COUNT(*) FROM sessions WHERE status='finished' AND ended_at>=? AND ended_at<?",
            arrayOf(startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getInt(0) }
        val drinkOrderCount = db.rawQuery(
            "SELECT COUNT(*) FROM drink_orders WHERE occurred_at>=? AND occurred_at<?",
            arrayOf(startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getInt(0) }
        val sessionBillsTotal = db.rawQuery(
            "SELECT COALESCE(SUM(amount_piasters),0) FROM sessions WHERE status='finished' AND ended_at>=? AND ended_at<?",
            arrayOf(startAt.toString(), endAt.toString())
        ).use { it.moveToFirst(); it.getLong(0) }
        return JSONObject().put("sessionIncome", sessionIncome).put("drinkIncome", drinkIncome)
            .put("totalIncome", sessionIncome + drinkIncome).put("expenses", expenses)
            .put("net", sessionIncome + drinkIncome - expenses)
            .put("sessionCount", sessionCount).put("drinkOrderCount", drinkOrderCount)
            .put("sessionBillsTotal", sessionBillsTotal).toString()
    }

    fun financeJson(): String {
        val db = readableDatabase
        fun sum(kind: String): Long = db.rawQuery("SELECT COALESCE(SUM(amount_piasters),0) FROM ledger WHERE kind=?",
            arrayOf(kind)).use { it.moveToFirst(); it.getLong(0) }
        val sessions = sum("session_income")
        val drinks = sum("drink_sale")
        val expenses = db.rawQuery("SELECT COALESCE(SUM(amount_piasters),0) FROM expenses", null).use { it.moveToFirst(); it.getLong(0) }
        return JSONObject().put("sessionIncome", sessions).put("drinkIncome", drinks)
            .put("totalIncome", sessions + drinks).put("expenses", expenses)
            .put("net", sessions + drinks - expenses).toString()
    }

    private fun currentOpenShiftId(db: SQLiteDatabase): String? =
        db.query("shifts", arrayOf("id"), "status='open'", null, null, null, "opened_at DESC", "1").use { cur ->
            if (cur.moveToFirst()) cur.getString(0) else null
        }

    fun shiftReportJson(shiftId: String): String {
        val db = readableDatabase
        fun sum(kind: String): Long = db.rawQuery(
            "SELECT COALESCE(SUM(amount_piasters),0) FROM ledger WHERE shift_id=? AND kind=?",
            arrayOf(shiftId, kind)).use { it.moveToFirst(); it.getLong(0) }
        fun count(sql: String): Int = db.rawQuery(sql, arrayOf(shiftId)).use { it.moveToFirst(); it.getInt(0) }
        val sessionIncome = sum("session_income")
        val drinkIncome = sum("drink_sale")
        val sessionCount = count("SELECT COUNT(*) FROM sessions WHERE shift_id=?")
        val orderCount = count("SELECT COUNT(*) FROM drink_orders WHERE shift_id=?")
        val closedSessions = count("SELECT COUNT(*) FROM sessions WHERE shift_id=? AND status='finished'")
        return JSONObject().put("shiftId", shiftId)
            .put("sessionIncome", sessionIncome).put("drinkIncome", drinkIncome)
            .put("totalIncome", sessionIncome + drinkIncome)
            .put("sessionCount", sessionCount).put("closedSessionCount", closedSessions)
            .put("drinkOrderCount", orderCount)
            .put("expenseTotal", db.rawQuery("SELECT COALESCE(SUM(amount_piasters),0) FROM expenses WHERE shift_id=?", arrayOf(shiftId)).use { it.moveToFirst(); it.getLong(0) })
            .put("net", sessionIncome + drinkIncome - db.rawQuery("SELECT COALESCE(SUM(amount_piasters),0) FROM expenses WHERE shift_id=?", arrayOf(shiftId)).use { it.moveToFirst(); it.getLong(0) })
            .toString()
    }

    companion object {
        @Volatile private var instance: LocalStore? = null
        fun get(context: Context): LocalStore = instance ?: synchronized(this) {
            instance ?: LocalStore(context).also { instance = it }
        }
    }
}
