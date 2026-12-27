package com.kamnder.mycyber

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import java.util.concurrent.Executors

/** Fully native MY CYBER controller. No WebView, website, Firebase or cloud account is used. */
class MainActivity : Activity() {
    private val store by lazy { LocalStore.get(this) }
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var employeeStrip: LinearLayout
    private var currentTab = "home"
    private val navButtons = linkedMapOf<String, LinearLayout>()
    private var selectedPlayMode = "single"
    private var activeSessionManagementDialog: AlertDialog? = null
    private val securityPrefs by lazy { getSharedPreferences("my_cyber_security", MODE_PRIVATE) }
    private var statsMonthOffset = 0
    private var cardSequence = 0
    private val cardPalette = listOf(
        Color.rgb(20, 72, 112), Color.rgb(18, 91, 82), Color.rgb(76, 51, 125),
        Color.rgb(128, 62, 42), Color.rgb(22, 83, 112), Color.rgb(112, 48, 77),
        Color.rgb(34, 91, 65), Color.rgb(105, 82, 35), Color.rgb(48, 65, 119)
    )
    private val durationOptions = listOf(
        "0.25 ساعة • ربع ساعة (15 دقيقة)" to 15,
        "0.50 ساعة • نصف ساعة (30 دقيقة)" to 30,
        "0.75 ساعة • 45 دقيقة" to 45,
        "1.00 ساعة • ساعة كاملة" to 60,
        "1.25 ساعة • ساعة و15 دقيقة" to 75,
        "1.50 ساعة • ساعة ونصف" to 90,
        "1.75 ساعة • ساعة و45 دقيقة" to 105,
        "2.00 ساعة • ساعتان" to 120,
        "2.50 ساعة • ساعتان ونصف" to 150,
        "3.00 ساعات" to 180,
        "4.00 ساعات" to 240,
        "5.00 ساعات" to 300,
        "6.00 ساعات" to 360,
        "8.00 ساعات" to 480,
        "10.00 ساعات" to 600,
        "12.00 ساعة" to 720,
        "24.00 ساعة" to 1440
    )
    private var sessionReceiverRegistered = false
    private val sessionFinishedReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            if (intent?.action != SessionTimerService.ACTION_SESSION_FINISHED) return
            val device = intent.getStringExtra("deviceName").orEmpty()
            render()
            intent.getStringExtra("sessionId")?.takeIf { it.isNotBlank() }?.let { showInvoiceDialog(it) }
            toast(if (device.isBlank()) "انتهت الجلسة وتم تسجيل الفاتورة." else "انتهت جلسة $device وتم تسجيل فاتورتها.")
        }
    }

    private val bg = Color.rgb(10, 13, 28)
    private val panel = Color.rgb(25, 30, 55)
    private val muted = Color.rgb(173, 184, 211)
    private val white = Color.rgb(248, 249, 255)
    private val accent = Color.rgb(0, 224, 190)
    private val blue = Color.rgb(55, 133, 255)
    private val violet = Color.rgb(160, 105, 255)
    private val orange = Color.rgb(255, 177, 74)
    private val danger = Color.rgb(244, 92, 112)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(12, 17, 26)
        window.navigationBarColor = Color.rgb(12, 17, 26)
        buildShell()
        val finishedFilter = android.content.IntentFilter(SessionTimerService.ACTION_SESSION_FINISHED)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(sessionFinishedReceiver, finishedFilter, android.content.Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(sessionFinishedReceiver, finishedFilter)
        }
        sessionReceiverRegistered = true
        render()
        store.resetFailedTvLockCommands()
        if (store.activeSessions().isNotEmpty() || store.hasPendingTvLockCommands())
            SessionTimerService.start(this@MainActivity)
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized) render()
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        header.addView(label("MY CYBER", 25, white, true))
        header.addView(label("تعالى العب GAME", 22, accent, true))
        header.addView(label("نظام إدارة المحل • يعمل محلياً على هذا الهاتف", 12, muted))
        status = label("●  النظام جاهز • اتصال محلي", 12, accent)
        header.addView(status)
        root.addView(header)
        employeeStrip = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(2)) }
        root.addView(employeeStrip)
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(12))
        }
        navButtons.clear()
        listOf(Triple("الرئيسية", "home", "home"), Triple("الجلسات", "sessions", "timer"),
            Triple("الأجهزة", "devices", "device"), Triple("المشروبات", "drinks", "drink"),
            Triple("المخزون", "inventory", "inventory"), Triple("الفواتير", "history", "invoice"), Triple("المصروفات", "expenses", "invoice"),
            Triple("الإحصائيات", "stats", "stats"), Triple("الموظفون", "employees", "employees"), Triple("الإعدادات", "settings", "settings"))
            .forEach { (title, key, iconKind) ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(3), dp(7), dp(3), dp(6))
                    val navColors = listOf(Color.rgb(16, 91, 150), Color.rgb(20, 112, 105), Color.rgb(91, 65, 157),
                        Color.rgb(155, 82, 30), Color.rgb(26, 113, 139), Color.rgb(145, 55, 90),
                        Color.rgb(35, 105, 75), Color.rgb(95, 80, 35), Color.rgb(55, 77, 130), Color.rgb(125, 55, 145))
                    val navIndex = navButtons.size.coerceIn(0, navColors.lastIndex)
                    background = shape(navColors[navIndex], 17).apply { setStroke(dp(2), Color.argb(210, 120, 220, 255)) }
                    elevation = dp(if (currentTab == key) 11 else 6).toFloat()
                    addView(GlowIconView(this@MainActivity, iconKind), LinearLayout.LayoutParams(dp(30), dp(30)))
                    addView(label(title, 13, white, true).apply { gravity = Gravity.CENTER })
                    setOnClickListener { currentTab = key; updateNavSelection(); render() }
                }
                navButtons[key] = tile
                nav.addView(tile, LinearLayout.LayoutParams(dp(108), dp(100)).apply { marginEnd = dp(9) })
            }
        val navScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(nav, android.view.ViewGroup.LayoutParams(-2, -2))
        }
        val scroll = ScrollView(this).apply { setFillViewport(true) }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(navScroll)
        root.addView(label("KAMNDER  •  LOCAL MODE", 10, muted).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0)
        })
        setContentView(root)
    }

    private fun render() {
        cardSequence = 0
        updateNavSelection()
        renderEmployeeStrip()
        content.removeAllViews()
        when (currentTab) {
            "home" -> renderHome()
            "sessions" -> renderSessions()
            "devices" -> renderDevices()
            "drinks" -> renderDrinks()
            "inventory" -> renderInventory()
            "history" -> renderHistory()
            "expenses" -> renderExpenses()
            "stats" -> renderStats()
            "settings" -> renderSettings()
            "employees" -> renderEmployees()
            else -> renderHome()
        }
    }

    private fun renderEmployeeStrip() {
        employeeStrip.removeAllViews()
        val employees = parse(store.employeesJson())
        val active = org.json.JSONObject(store.activeShiftJson())
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(label("الموظفون", 12, muted, true))
        for (i in 0 until employees.length()) {
            val item = employees.getJSONObject(i)
            val id = item.optString("id"); val name = item.optString("name")
            val selected = active.optString("employeeId") == id
            row.addView(button((if (selected) "● " else "") + name, if (selected) accent else panel) {
                val current = org.json.JSONObject(store.activeShiftJson())
                if (current.optString("id").isNotBlank()) toast("يوجد شيفت مفتوح باسم " + current.optString("employeeName"))
                else runCatching { store.openShift(id); toast("تم فتح شيفت " + name); render() }.onFailure { toast(it.message ?: "تعذر فتح الشيفت.") }
            }, LinearLayout.LayoutParams(-2, dp(42)).apply { marginStart = dp(5) })
        }
        row.addView(button("＋", violet) { addEmployeeDialog() }, LinearLayout.LayoutParams(dp(48), dp(42)))
        employeeStrip.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        if (active.optString("id").isNotBlank()) {
            val info = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            info.addView(label("الشيفت: " + active.optString("employeeName") + " • فتح " + clock(active.optLong("openedAt")), 12, accent, true), LinearLayout.LayoutParams(0, -2, 1f))
            info.addView(button("إغلاق الشيفت", danger) { runCatching { val closed = store.closeShift(); toast("تم إغلاق شيفت " + closed.optString("employeeName")); render() }.onFailure { toast(it.message ?: "تعذر الإغلاق.") } })
            employeeStrip.addView(info)
        } else employeeStrip.addView(label("لا يوجد شيفت مفتوح حالياً", 11, muted))
    }
    private fun addEmployeeDialog() {
        val name = field("اسم الموظف")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(name) }
        val dialog = AlertDialog.Builder(this).setTitle("إضافة موظف").setView(box).setNegativeButton("إلغاء", null).setPositiveButton("حفظ", null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            runCatching { store.addEmployee(name.text.toString()); dialog.dismiss(); render() }.onFailure { toast(it.message ?: "تعذر إضافة الموظف.") }
        } }
        dialog.show()
    }
    private fun renderEmployees() {
        section("إدارة الموظفين والشيفتات")
        card { addView(label("حسابات الموظفين", 17, white, true)); addView(label("اختر اسم الموظف من الشريط أعلى الشاشة لفتح الشيفت. بدون كلمة مرور أو مواعيد ثابتة.", 13, muted)); addView(button("＋ إضافة موظف", accent) { addEmployeeDialog() }) }
        val employees = parse(store.employeesJson())
        for (i in 0 until employees.length()) {
            val item = employees.getJSONObject(i)
            card { addView(label(item.optString("name"), 16, white, true)); addView(button("حذف الموظف", panel) { runCatching { store.removeEmployee(item.optString("id")); render() }.onFailure { toast(it.message ?: "تعذر الحذف.") } }) }
        }
        section("سجل الشيفتات")
        val shifts = parse(store.shiftsJson())
        if (shifts.length() == 0) card { addView(label("لا توجد شيفتات مسجلة بعد.", 13, muted)) }
        for (i in 0 until shifts.length()) {
            val item = shifts.getJSONObject(i)
            val report = org.json.JSONObject(store.shiftReportJson(item.optString("id")))
            card {
                addView(label(item.optString("employeeName"), 16, white, true))
                addView(label("فتح: " + clock(item.optLong("openedAt")), 12, muted))
                addView(label(if (item.optString("status") == "open") "مفتوح حالياً" else "إغلاق: " + clock(item.optLong("closedAt")), 12, accent))
                addView(label("الجلسات: ${report.optInt("sessionCount")}  •  الطلبات: ${report.optInt("drinkOrderCount")}", 12, muted))
                addView(label("دخل الجلسات: ${money(report.optLong("sessionIncome"))}", 13, white))
                addView(label("دخل المشروبات: ${money(report.optLong("drinkIncome"))}", 13, blue))
                addView(label("إجمالي الإيراد: ${money(report.optLong("totalIncome"))}", 14, accent, true))
                addView(label("المصروفات: ${money(report.optLong("expenseTotal"))}", 13, orange))
                addView(label("صافي الشيفت: ${money(report.optLong("net"))}", 16, accent, true))
                addView(label("الجلسات المنتهية: ${report.optInt("closedSessionCount")} من ${report.optInt("sessionCount")}", 11, muted))
            }
        }
    }
    private fun renderHome() {
        section("لوحة العدادات")
        val devices = parse(store.devicesJson())
        val activeByDevice = store.activeSessions().associateBy { it.deviceName }
        val grid = GridLayout(this).apply {
            columnCount = if (resources.displayMetrics.widthPixels / resources.displayMetrics.density >= 600f) 3 else 2
            useDefaultMargins = false
            alignmentMode = GridLayout.ALIGN_BOUNDS
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        for (i in 0 until devices.length()) {
            val item = devices.getJSONObject(i)
            val name = item.optString("name")
            val type = item.optString("type")
            val session = activeByDevice[name]
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(9), dp(8), dp(9), dp(8))
                background = shape(if (session == null) Color.rgb(25, 48, 58) else Color.rgb(34, 48, 77), 17)
                elevation = dp(2).toFloat()
                isClickable = true
                isFocusable = true
            }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            head.addView(GlowIconView(this, "device"), LinearLayout.LayoutParams(dp(24), dp(24)))
            head.addView(label(name, 13, white, true).apply { gravity = Gravity.CENTER })
            tile.addView(head)
            val gauge = SessionGaugeView(this).apply { showSession(name, session?.startedAt, session?.endsAt) }
            tile.addView(gauge, LinearLayout.LayoutParams(-1, dp(132)))
            tile.addView(label(if (session == null) "متاح" else if (session.endsAt == null) "OPEN" else "نشط",
                12, if (session == null) accent else orange, true).apply { gravity = Gravity.CENTER })
            tile.setOnClickListener { editLocalDeviceDialog(name, type) }
            val counterColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            counterColumn.addView(tile, LinearLayout.LayoutParams(-1, dp(206)))
            counterColumn.addView(button(if (session == null) "بدء الجلسة" else "إدارة الجلسة", if (session == null) Color.rgb(24, 164, 92) else blue) {
                showCounterDialog(name, type)
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
            val params = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
                .apply { width = 0; height = dp(274); setMargins(dp(6), dp(6), dp(6), dp(6)) }
            grid.addView(counterColumn, params)
        }
        if (devices.length() == 0) card { addView(label("لا توجد عدادات بعد. أضف أول عداد للبدء.", 14, muted)) }
        else content.addView(grid, LinearLayout.LayoutParams(-1, -2))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        actions.addView(button("＋ عداد", violet) { addLocalDeviceDialog() },
            LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(6) })
        actions.addView(button("ربط شاشة", blue) { pairingDialog() },
            LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginStart = dp(6) })
        content.addView(actions)
        content.addView(label("اضغط على أي مربع لفتح إعدادات العداد أو التحكم في جلسته.", 11, muted))
    }

    private fun showCounterDialog(deviceName: String, deviceType: String) {
        val active = store.activeSessions().firstOrNull { it.deviceName == deviceName }
        if (active != null) { showActiveCounterDialog(deviceName, active); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(18), dp(18), dp(18), dp(14)) }
        lateinit var dialog: AlertDialog
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val singleCardColor = Color.rgb(16, 91, 150)
        val multiCardColor = Color.rgb(91, 65, 157)
        row.addView(choiceTile("single", singleCardColor, "سنجل", "لاعب واحد", 17, 11) { dialog.dismiss(); showDurationChoiceDialog(deviceName, "single") }, LinearLayout.LayoutParams(0, dp(164), 1f).apply { marginEnd = dp(8) })
        row.addView(choiceTile("multi", multiCardColor, "ملتي", "لاعبان أو أكثر", 17, 11) { dialog.dismiss(); showDurationChoiceDialog(deviceName, "multi") }, LinearLayout.LayoutParams(0, dp(164), 1f).apply { marginStart = dp(8) })
        box.addView(row)
        dialog = AlertDialog.Builder(this).setTitle(deviceName).setView(box).setNegativeButton("إغلاق", null).create()
        dialog.setOnShowListener { applyDarkDialog(dialog) }; dialog.show()
    }
    private fun findDevice(deviceName: String): org.json.JSONObject? {
        val rows = parse(store.devicesJson())
        return (0 until rows.length()).map { rows.getJSONObject(it) }.firstOrNull { it.optString("name") == deviceName }
    }
    private fun choiceTile(icon: String, tint: Int, title: String, subtitle: String, titleSize: Int = 21, subtitleSize: Int = 13, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(8))
            background = shape(tint, 18).apply { setStroke(dp(2), Color.argb(230, 235, 250, 255)) }
            elevation = dp(12).toFloat(); contentDescription = title + " " + subtitle
            addView(GlowIconView(this@MainActivity, icon, Color.WHITE), LinearLayout.LayoutParams(dp(54), dp(54)))
            addView(label(title, titleSize, Color.WHITE, true).apply { gravity = Gravity.CENTER; maxLines = 1; includeFontPadding = false })
            addView(label(subtitle, subtitleSize, Color.rgb(235, 255, 248), true).apply { gravity = Gravity.CENTER; maxLines = 2; includeFontPadding = false })
            setOnClickListener { onClick() }
        }
    }
    private fun showDurationChoiceDialog(deviceName: String, playMode: String) {
        val device = findDevice(deviceName) ?: return
        val rate = if (playMode == "multi") device.optLong("multiRatePiasters") else device.optLong("singleRatePiasters", device.optLong("hourlyRatePiasters"))
        if (rate <= 0L) {
            toast("حدد سعر " + (if (playMode == "multi") "الملتي" else "السنجل") + " من تعديل بيانات العداد أولاً.")
            editLocalDeviceDialog(deviceName, device.optString("type")); return
        }
        lateinit var dialog: AlertDialog
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(10)) }
        box.addView(label("سعر الساعة: " + money(rate), 14, accent, true))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(choiceTile("timer", accent, "وقت محدد", "اختيار مدة الجلسة", 17, 11) { dialog.dismiss(); showFixedDurationDialog(deviceName, playMode, rate) }, LinearLayout.LayoutParams(0, dp(142), 1f).apply { marginEnd = dp(8) })
        row.addView(choiceTile("open", orange, "وقت مفتوح", "بدون مؤقت", 17, 11) { dialog.dismiss(); startConfiguredSession(deviceName, null, rate, playMode) }, LinearLayout.LayoutParams(0, dp(142), 1f).apply { marginStart = dp(8) })
        box.addView(row)
        val captions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        captions.addView(label("وقت محدد", 12, white, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        captions.addView(label("وقت مفتوح", 12, white, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(captions)
        dialog = AlertDialog.Builder(this).setTitle(deviceName).setView(box).setNegativeButton("رجوع", null).create()
        dialog.setOnShowListener { applyDarkDialog(dialog) }; dialog.show()
    }
    private fun showFixedDurationDialog(deviceName: String, playMode: String, rate: Long) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val picker = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, durationOptions.map { it.first }); setSelection(3) }
        val mins = listOf(30, 60, 120); val names = listOf("نصف ساعة", "ساعة", "ساعتان")
        val tints = listOf(accent, blue, violet, orange); val tiles = mutableListOf<LinearLayout>()
        val grid = GridLayout(this).apply { columnCount = 4; useDefaultMargins = false; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        fun selectPreset(value: Int) { tiles.forEachIndexed { i, tile -> val chosen = mins[i] == value
            tile.background = shape(Color.rgb(25, 35, 57), 13).apply { setStroke(dp(if (chosen) 2 else 1), if (chosen) tints[i] else Color.rgb(55, 68, 95)) } } }
        mins.forEachIndexed { i, minute ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = shape(Color.rgb(25, 35, 57), 13)
                addView(GlowIconView(this@MainActivity, "timer_$minute"), LinearLayout.LayoutParams(dp(32), dp(32)))
                addView(label(names[i], 10, white, true))
                setOnClickListener { picker.setSelection(durationOptions.indexOfFirst { it.second == minute }.coerceAtLeast(0)); selectPreset(minute) }
            }
            tiles.add(tile)
            grid.addView(tile, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0; height = dp(76); setMargins(dp(2), dp(3), dp(2), dp(3)) })
        }
        picker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { selectPreset(durationOptions.getOrNull(position)?.second ?: -1) }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        selectPreset(60); box.addView(grid); box.addView(picker)
        val dialog = AlertDialog.Builder(this).setTitle("اختيار المدة").setView(box).setNegativeButton("رجوع", null).setPositiveButton("بدء", null).create()
        dialog.setOnShowListener { applyDarkDialog(dialog); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val selected = durationOptions.getOrNull(picker.selectedItemPosition)?.second
            if (selected == null) { toast("اختر مدة صحيحة."); return@setOnClickListener }
            dialog.dismiss(); startConfiguredSession(deviceName, selected, rate, playMode)
        } }
        dialog.show()
    }
    private fun startConfiguredSession(deviceName: String, minutes: Int?, rate: Long, playMode: String) {
        runCatching {
            val startedSession = store.startSession(deviceName, minutes, rate, playMode)
            SessionTimerService.start(this@MainActivity)
            io.execute {
                val tv = TvLocalClient.findByDeviceName(this@MainActivity, deviceName)
                if (tv == null) {
                    runOnUiThread {
                        toast("بدأت الجلسة، لكن لا توجد شاشة مقترنة بالعداد: $deviceName")
                        render()
                    }
                    return@execute
                }
                var delivered = false
                var lastError = "تعذر إرسال أمر بدء الجلسة."
                for (attempt in 0..2) {
                    if (delivered) break
                    try {
                        TvLocalClient.command(tv, "SET_ACTIVE", startedSession.id)
                        delivered = true
                    } catch (error: Exception) {
                        lastError = error.message ?: error.javaClass.simpleName
                        val networkFailure = error is java.net.SocketException ||
                            error is java.net.SocketTimeoutException ||
                            error is java.net.ConnectException
                        if (!networkFailure || attempt == 2) break
                        try { Thread.sleep(1000L * (attempt + 1)) }
                        catch (_: InterruptedException) { Thread.currentThread().interrupt(); break }
                    }
                }
                runOnUiThread {
                    if (delivered) toast("بدأت الجلسة ونفّذت الشاشة أمر الفتح.")
                    else toast("بدأت الجلسة، لكن الشاشة لم تنفّذ الأمر: $lastError")
                    render()
                }
            }
        }.onFailure { toast(it.message ?: "تعذر بدء الجلسة.") }
    }
    private fun showActiveCounterDialog(deviceName: String, session: LocalSession) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(4)) }
        box.addView(label(if (session.endsAt == null) "جلسة مفتوحة • OPEN" else "جلسة نشطة • " + if (session.playMode == "multi") "ملتي" else "سنجل", 13, orange, true))
        box.addView(SessionGaugeView(this).apply { showSession(deviceName, session.startedAt, session.endsAt) }, LinearLayout.LayoutParams(-1, dp(190)))
        box.addView(label("بداية الجلسة: " + clock(session.startedAt), 12, muted))
        box.addView(label("سعر الساعة: " + money(session.hourlyRatePiasters), 12, muted))
        box.addView(sessionDrinkControls(session.id))
        box.addView(button("＋ تمديد الوقت", blue) { extendSessionDialog(session.id) })
        box.addView(button("إنهاء الجلسة وإظهار الفاتورة", danger) { finishSessionAndBlackout(session.id, deviceName) })
        val dialog = AlertDialog.Builder(this).setTitle(deviceName).setView(ScrollView(this).apply { addView(box) }).setPositiveButton("إغلاق", null).create()
        activeSessionManagementDialog = dialog
        dialog.setOnDismissListener { if (activeSessionManagementDialog === dialog) activeSessionManagementDialog = null }
        dialog.setOnShowListener { applyDarkDialog(dialog) }; dialog.show()
    }

    private fun chooseDurationButtons(fixed: Button, open: Button, picker: Spinner, isOpen: Boolean) {
        fixed.background = shape(if (isOpen) panel else accent, 13)
        fixed.setTextColor(if (isOpen) muted else Color.rgb(8, 25, 27))
        open.background = shape(if (isOpen) violet else panel, 13)
        open.setTextColor(if (isOpen) Color.WHITE else muted)
        picker.visibility = if (isOpen) View.GONE else View.VISIBLE
    }
    private fun renderSessions() {
        section("إدارة الجلسات والمؤقّت")
        val active = store.activeSessions()
        if (active.isEmpty()) {
            card { addView(label("لا توجد جلسات نشطة حالياً.", 14, muted)) }
        }
        active.forEach { session ->
            card {
                addView(label(session.deviceName, 18, white, true))
                addView(label(if (session.playMode == "multi") "◎ ملتي" else "◉ سنجل", 12, violet))
                addView(label(if (session.endsAt == null) "جلسة مفتوحة • بلا موعد إغلاق" else "موعد الإغلاق: ${clock(session.endsAt)}", 13, orange))
                addView(label("بداية الجلسة: ${clock(session.startedAt)}", 12, muted))
                val gauge = SessionGaugeView(this@MainActivity).apply {
                    showSession(session.deviceName, session.startedAt, session.endsAt)
                }
                addView(gauge, LinearLayout.LayoutParams(-1, dp(190)))
                addView(sessionDrinkControls(session.id))
                addView(button("تمديد المؤقّت", blue) { extendSessionDialog(session.id) })
                addView(button("إنهاء الجلسة وإظلام الشاشة", danger) {
                    finishSessionAndBlackout(session.id, session.deviceName)
                })
            }
        }
        section("سجل الجلسات")
        val rows = parse(store.sessionsJson())
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            card {
                addView(label(row.optString("deviceName"), 15, white, true))
                addView(label(if (row.optString("status") == "active") "نشطة" else "منتهية", 12,
                    if (row.optString("status") == "active") accent else muted))
                if (row.has("endsAt")) addView(label("النهاية: ${clock(row.optLong("endsAt"))}", 12, muted))
                if (row.has("amountPiasters")) addView(label("الفاتورة: ${money(row.optLong("amountPiasters"))}", 13, white))
                if (row.optString("status") == "finished") addView(sessionInvoiceLines(row.optString("id")))
            }
        }
    }

    private fun extendSessionDialog(sessionId: String) {
        val picker = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                durationOptions.map { it.first })
            setSelection(1)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(label("اختر مدة الإضافة بالساعات العشرية", 13, muted))
            addView(picker)
        }
        AlertDialog.Builder(this).setTitle("تمديد وقت الجلسة")
            .setMessage("تُضاف المدة إلى الوقت المتبقي. في جلسة OPEN يبدأ العد التنازلي من لحظة التمديد.")
            .setView(box).setNegativeButton("إلغاء", null)
            .setPositiveButton("تمديد", null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val value = durationOptions.getOrNull(picker.selectedItemPosition)?.second
                        if (value == null) {
                            toast("اختر مدة صحيحة للتمديد."); return@setOnClickListener
                        }
                        runCatching {
                            val end = store.extendSession(sessionId, value)
                            SessionTimerService.start(this)
                            dialog.dismiss()
                            toast("تم تمديد الجلسة حتى ${clock(end)}.")
                            render()
                        }.onFailure { toast(it.message ?: "تعذر تمديد الجلسة.") }
                    }
                }
                dialog.show()
            }
    }

    private fun finishSessionAndBlackout(sessionId: String, deviceName: String) {
        val result = store.finishSession(sessionId)
        if (result == null) { toast("الجلسة انتهت بالفعل."); render(); return }
        SessionTimerService.start(this@MainActivity)
        render()
        showInvoiceDialog(sessionId)

        // Ending a session must also command its paired TV to show the black lock screen.
        // Keep the network call off the UI thread so the invoice remains responsive.
        io.execute {
            val tv = TvLocalClient.findByDeviceName(this@MainActivity, deviceName)
            val outcome = if (tv == null) {
                Result.failure< String >(IllegalStateException("لا توجد شاشة مقترنة بهذا الجهاز."))
            } else {
                runCatching { TvLocalClient.command(tv, "SET_BLACK", sessionId) }
            }
            runOnUiThread {
                if (outcome.isSuccess) {
                    toast("انتهت الجلسة وتم إرسال أمر الشاشة السوداء.")
                } else {
                    toast("انتهت الجلسة، لكن الشاشة لم تنفّذ الإظلام: " +
                        (outcome.exceptionOrNull()?.message ?: "فشل تنفيذ الأمر"))
                }
            }
        }
    }

    private fun showInvoiceDialog(sessionId: String) {
        val row = parse(store.sessionsJson()).let { rows ->
            (0 until rows.length()).map { rows.getJSONObject(it) }.firstOrNull { it.optString("id") == sessionId }
        } ?: return
        val orders = parse(store.sessionDrinkOrdersJson(sessionId))
        val inventoryOrders = parse(store.sessionInventoryOrdersJson(sessionId))
        val total = row.optLong("amountPiasters")
        val drinksTotal = (0 until orders.length()).sumOf { orders.getJSONObject(it).optLong("totalPiasters") }
        val inventoryTotal = (0 until inventoryOrders.length()).sumOf { inventoryOrders.getJSONObject(it).optLong("totalPiasters") }
        val sessionTotal = (total - drinksTotal - inventoryTotal).coerceAtLeast(0L)
        val started = row.optLong("startedAt")
        val ended = row.optLong("endedAt", System.currentTimeMillis())
        val minutes = (ended - started).coerceAtLeast(0L) / 60_000L
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = shape(Color.rgb(18, 25, 45), 18)
        }
        val dateTime = java.text.SimpleDateFormat("dd/MM/yyyy  hh:mm a", java.util.Locale("ar"))
        val durationText = (minutes / 60).toString() + " ساعة و " + (minutes % 60) + " دقيقة"
        box.addView(label("تفاصيل الجلسة", 16, accent, true))
        box.addView(label("الجهاز: " + row.optString("deviceName"), 15, white, true))
        box.addView(label("نوع اللعب: " + if (row.optString("playMode") == "multi") "ملتي" else "سنجل", 13, violet, true))
        box.addView(label("تاريخ ووقت البداية: " + dateTime.format(java.util.Date(started)), 12, muted))
        box.addView(label("تاريخ ووقت النهاية: " + dateTime.format(java.util.Date(ended)), 12, muted))
        box.addView(label("المدة الفعلية: " + durationText, 13, blue, true))
        box.addView(label("سعر الساعة: " + money(row.optLong("hourlyRatePiasters")), 12, muted))
        box.addView(label("تكلفة وقت اللعب: " + money(sessionTotal), 15, accent, true))
        box.addView(label("تفاصيل المشروبات والطلبات", 15, orange, true))
        if (orders.length() == 0) box.addView(label("لا توجد طلبات مسجلة لهذه الجلسة.", 12, muted))
        for (i in 0 until orders.length()) {
            val item = orders.getJSONObject(i)
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = shape(Color.rgb(34, 43, 67), 12)
            }
            line.addView(label(item.optString("drinkName"), 14, white, true))
            line.addView(label("الكمية: " + item.optInt("quantity") + "  ×  سعر الوحدة: " + money(item.optLong("unitPricePiasters")), 12, muted))
            line.addView(label("إجمالي الصنف: " + money(item.optLong("totalPiasters")), 13, blue, true))
            box.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        box.addView(label("إجمالي المشروبات: " + money(drinksTotal), 13, blue, true))
        box.addView(label("أصناف المخزون", 15, violet, true))
        if (inventoryOrders.length() == 0) box.addView(label("لا توجد أصناف من المخزون في هذه الفاتورة.", 12, muted))
        for (i in 0 until inventoryOrders.length()) {
            val item = inventoryOrders.getJSONObject(i)
            box.addView(label(item.optString("itemName") + " × " + item.optInt("quantity") +
                " • " + money(item.optLong("unitPricePiasters")) + " = " + money(item.optLong("totalPiasters")), 12, white))
        }
        box.addView(label("إجمالي المخزون: " + money(inventoryTotal), 13, violet, true))
        box.addView(label("الإجمالي النهائي: " + money(total), 21, orange, true))
        val invoiceDialog = AlertDialog.Builder(this).setTitle("فاتورة " + row.optString("deviceName"))
            .setView(ScrollView(this).apply { setBackgroundColor(Color.rgb(18,25,45)); addView(box) })
            .setPositiveButton("تم", null).create()
        invoiceDialog.setOnShowListener {
            applyDarkDialog(invoiceDialog)
            invoiceDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                invoiceDialog.dismiss()
                closeSessionManagementAfterInvoice()
            }
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (!isFinishing && invoiceDialog.isShowing) {
                    invoiceDialog.dismiss()
                    closeSessionManagementAfterInvoice()
                }
            }, 12_000L)
        }
        invoiceDialog.show()
    }
    private fun closeSessionManagementAfterInvoice() {
        activeSessionManagementDialog?.dismiss()
        activeSessionManagementDialog = null
    }

    private fun renderDevices() {
        section("الأجهزة والشاشات")
        card {
            addView(label("إدارة الأجهزة", 18, white, true))
            addView(label("أضف جهاز لعب عادي بدون شاشة، أو اربط شاشة ذكية عند الحاجة. الربط اختياري تماماً.", 13, muted))
            addView(button("＋ إضافة جهاز عادي", violet) { addLocalDeviceDialog() })
            addView(button("▣ ربط شاشة MY CYBER TV (اختياري)", blue) { pairingDialog() })
        }
        val paired = TvLocalClient.load(this)
        paired.forEach { tv ->
            card {
                addView(label(tv.deviceName, 17, white, true))
                addView(label("IP: ${tv.host}  •  منفذ محلي", 12, muted))
                val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button("إظهار", panel) { requestProtectedAction("screen_show_password_hash", "كلمة مرور إظهار الشاشات") { sendTv(tv, "SET_ACTIVE") } }, LinearLayout.LayoutParams(0, dp(42), 1f))
                row.addView(button("شاشة سوداء", panel) { sendTv(tv, "SET_BLACK") }, LinearLayout.LayoutParams(0, dp(42), 1f))
                row.addView(button("فحص", panel) { sendTv(tv, "GET_STATE") }, LinearLayout.LayoutParams(0, dp(42), 1f))
                addView(row)
            }
        }
        if (paired.isEmpty()) card { addView(label("لا توجد شاشات مقترنة بعد.", 14, muted)) }
        section("الأجهزة المسجلة")
        val devices = parse(store.devicesJson())
        for (i in 0 until devices.length()) {
            val d = devices.getJSONObject(i)
            val deviceName = d.optString("name")
            val deviceType = d.optString("type")
            card {
                val head = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                head.addView(GlowIconView(this@MainActivity, "device"),
                    LinearLayout.LayoutParams(dp(58), dp(58)).apply { marginEnd = dp(12) })
                val info = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                info.addView(label(deviceName, 18, white, true))
                info.addView(label(deviceType, 12, violet))
                info.addView(label("جهاز محلي • لا يحتاج شاشة مقترنة", 11, muted))
                head.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                addView(head)
                val actions = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                actions.addView(button("تعديل البيانات", blue) {
                    editLocalDeviceDialog(deviceName, deviceType)
                }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
                actions.addView(button("حذف الجهاز", danger) {
                    runCatching { store.deleteDevice(deviceName); toast("تم حذف الجهاز."); render() }
                        .onFailure { toast(it.message ?: "تعذر الحذف.") }
                }, LinearLayout.LayoutParams(0, dp(46), 1f))
                addView(actions)
            }
        }
    }

    private fun addLocalDeviceDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val name = field("اسم الجهاز (مثلاً PS4 1)")
        val singleRate = field("سعر ساعة السنجل بالجنيه")
        val multiRate = field("سعر ساعة الملتي بالجنيه")
        val types = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("PlayStation 4", "PlayStation 5", "جهاز آخر"))
        }
        box.addView(label("اسم الجهاز", 13, muted)); box.addView(name)
        box.addView(label("سعر السنجل", 13, muted)); box.addView(singleRate)
        box.addView(label("سعر الملتي", 13, muted)); box.addView(multiRate)
        box.addView(label("نوع الجهاز", 13, muted)); box.addView(types)
        val dialog = AlertDialog.Builder(this).setTitle("إضافة جهاز للمحل").setView(box)
            .setNegativeButton("إلغاء", null).setPositiveButton("إضافة الجهاز", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text.toString().trim()
                if (n.isBlank()) { toast("اكتب اسم الجهاز أولاً."); return@setOnClickListener }
                val kind = types.selectedItem?.toString() ?: "جهاز"
                val single = singleRate.text.toString().trim().toDoubleOrNull()
                val multi = multiRate.text.toString().trim().toDoubleOrNull()
                if (single == null || multi == null || single < 0 || multi < 0) { toast("أدخل سعري السنجل والملتي بشكل صحيح."); return@setOnClickListener }
                runCatching { store.upsertDevice(n, kind, (single * 100).toLong(), (multi * 100).toLong())
                    dialog.dismiss()
                    toast("تمت إضافة الجهاز محلياً دون الحاجة لربط شاشة.")
                    render()
                }.onFailure { toast(it.message ?: "تعذرت إضافة الجهاز.") }
            }
        }
        dialog.show()
    }

    private fun editLocalDeviceDialog(oldName: String, oldType: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val name = field("اسم الجهاز").apply { setText(oldName) }
        val currentDevices = parse(store.devicesJson())
        val currentDevice = (0 until currentDevices.length()).map { currentDevices.getJSONObject(it) }.firstOrNull { it.optString("name") == oldName }
        val singleRate = field("سعر ساعة السنجل بالجنيه").apply {
            setText(String.format(java.util.Locale.US, "%.2f", (currentDevice?.optLong("singleRatePiasters") ?: currentDevice?.optLong("hourlyRatePiasters") ?: 0L) / 100.0))
        }
        val multiRate = field("سعر ساعة الملتي بالجنيه").apply {
            setText(String.format(java.util.Locale.US, "%.2f", (currentDevice?.optLong("multiRatePiasters") ?: 0L) / 100.0))
        }
        val options = listOf("PlayStation 4", "PlayStation 5", "جهاز آخر")
        val types = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options)
            setSelection(options.indexOf(oldType).coerceAtLeast(0))
        }
        box.addView(label("اسم الجهاز", 13, muted)); box.addView(name)
        box.addView(label("سعر السنجل", 13, muted)); box.addView(singleRate)
        box.addView(label("سعر الملتي", 13, muted)); box.addView(multiRate)
        box.addView(label("نوع الجهاز", 13, muted)); box.addView(types)
        val dialog = AlertDialog.Builder(this).setTitle("تعديل بيانات الجهاز").setView(box)
            .setNegativeButton("إلغاء", null).setPositiveButton("حفظ التعديلات", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = name.text.toString().trim()
                if (newName.isBlank()) { toast("اسم الجهاز مطلوب."); return@setOnClickListener }
                val single = singleRate.text.toString().trim().toDoubleOrNull()
                val multi = multiRate.text.toString().trim().toDoubleOrNull()
                if (single == null || multi == null || single < 0 || multi < 0) { toast("أدخل سعري السنجل والملتي بشكل صحيح."); return@setOnClickListener }
                runCatching {
                    store.updateDevice(oldName, newName, types.selectedItem?.toString() ?: oldType, (single * 100).toLong(), (multi * 100).toLong())
                    dialog.dismiss(); toast("تم تحديث الجهاز وأسعار السنجل والملتي."); render()
                }.onFailure { toast(it.message ?: "تعذر تحديث الجهاز.") }
            }
        }
        dialog.show()
    }

    private fun pairingDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = field("اسم العداد المراد ربط الشاشة به (مثلاً PS4 1)")
        val host = field("عنوان IP للشاشة")
        val pin = field("رمز الاقتران المكوّن من 6 أرقام")
        box.addView(name); box.addView(host); box.addView(pin)
        val dialog = AlertDialog.Builder(this).setTitle("ربط شاشة بعداد موجود").setView(box)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("اقتران", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text.toString().trim(); val h = host.text.toString().trim(); val p = pin.text.toString().trim()
                if (n.isBlank() || h.isBlank() || !p.matches(Regex("^[0-9]{6}$"))) { toast("أكمل البيانات ورمز الاقتران."); return@setOnClickListener }
                if (!store.hasDevice(n)) { toast("العداد غير موجود. اختر اسماً من لوحة العدادات أولاً."); return@setOnClickListener }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                io.execute {
                    val result = runCatching { TvLocalClient.pair(h, p, n).also { TvLocalClient.save(this, it) } }
                    runOnUiThread {
                        dialog.dismiss()
                        result.onSuccess {
                            toast("تم ربط الشاشة بالعداد $n. أوامر بدء وإنهاء الجلسة ستُرسل لهذه الشاشة."); render()
                        }.onFailure { toast(it.message ?: "فشل الاقتران.") }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun sendTv(tv: LocalTv, action: String) {
        status.text = "جارٍ الاتصال بالشاشة..."
        io.execute {
            val result = runCatching { TvLocalClient.command(tv, action) }
            runOnUiThread {
                status.text = if (result.isSuccess) "الشاشة: ${result.getOrNull()}" else "تعذّر الاتصال بالشاشة"
                toast(if (result.isSuccess) "تم تنفيذ الأمر." else result.exceptionOrNull()?.message ?: "فشل الاتصال.")
            }
        }
    }

    private fun renderInventory() {
        section("مخزون البضائع")
        card {
            addView(label("إدارة أصناف المحل", 18, white, true))
            addView(label("كل صنف له اسم وسعر وكمية. الإضافة والتعديل والحذف محمية بكلمة مرور المخزون.", 13, muted))
            addView(button("＋ إضافة بضاعة جديدة", accent) { inventoryItemDialog() })
        }
        val items = parse(store.inventoryJson())
        if (items.length() == 0) card { addView(label("المخزون فارغ. أضف أول صنف للمحل.", 14, muted)) }
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            card {
                addView(label(item.optString("name"), 17, white, true))
                addView(label("السعر: " + money(item.optLong("pricePiasters")) +
                    "  •  الكمية المتاحة: " + item.optInt("quantity"), 14,
                    if (item.optInt("quantity") > 0) accent else danger, true))
                val actions = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
                actions.addView(button("تعديل", blue) {
                    inventoryItemDialog(item.optString("id"), item.optString("name"),
                        item.optLong("pricePiasters"), item.optInt("quantity"))
                }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(5) })
                actions.addView(button("حذف", danger) {
                    withInventoryPassword {
                        runCatching {
                            store.deleteInventoryItem(item.optString("id"))
                            toast("تم حذف الصنف من قائمة المخزون.")
                            render()
                        }.onFailure { toast(it.message ?: "تعذر حذف الصنف.") }
                    }
                }, LinearLayout.LayoutParams(0, dp(44), 1f))
                addView(actions)
            }
        }
    }

    private fun inventoryItemDialog(id: String? = null, currentName: String = "",
        currentPrice: Long = 0L, currentQuantity: Int = 0) {
        val name = field("اسم البضاعة")
        val price = field("السعر بالجنيه")
        val quantity = field("الكمية الموجودة")
        if (id != null) {
            name.setText(currentName)
            price.setText(String.format(java.util.Locale.US, "%.2f", currentPrice / 100.0))
            quantity.setText(currentQuantity.toString())
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
            addView(name); addView(price); addView(quantity)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (id == null) "إضافة بضاعة للمخزون" else "تعديل بيانات البضاعة")
            .setView(box).setNegativeButton("إلغاء", null)
            .setPositiveButton(if (id == null) "إضافة" else "حفظ", null).create()
        dialog.setOnShowListener {
            applyDarkDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p = price.text.toString().trim().toDoubleOrNull()
                val q = quantity.text.toString().trim().toIntOrNull()
                if (name.text.isBlank() || p == null || p <= 0.0 || q == null || q < 0) {
                    toast("أدخل الاسم والسعر الصحيح والكمية غير السالبة.")
                    return@setOnClickListener
                }
                withInventoryPassword {
                    runCatching {
                        if (id == null) store.addInventoryItem(name.text.toString(), (p * 100).toLong(), q)
                        else store.updateInventoryItem(id, name.text.toString(), (p * 100).toLong(), q)
                        dialog.dismiss()
                        toast(if (id == null) "تمت إضافة البضاعة للمخزون." else "تم تحديث بيانات البضاعة.")
                        render()
                    }.onFailure { toast(it.message ?: "تعذر حفظ بيانات المخزون.") }
                }
            }
        }
        dialog.show()
    }

    private fun renderDrinks() {
        section("إدارة المشروبات")
        card {
            addView(label("قائمة المشروبات والأسعار", 18, white, true))
            addView(button("＋  إضافة مشروب", accent) { drinkDialog() })
        }
        val drinks = parse(store.drinksJson())
        if (drinks.length() == 0) card { addView(label("القائمة فارغة. أضف المشروبات وأسعارها.", 14, muted)) }
        for (i in 0 until drinks.length()) {
            val d = drinks.getJSONObject(i)
            card {
                val drinkHeader = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                addView(GlowIconView(this@MainActivity, "drink_$i"), LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(10) })
                drinkHeader.addView(label(d.optString("name"), 17, white, true), LinearLayout.LayoutParams(0, -2, 1f))
                addView(drinkHeader)
                addView(label("السعر  •  ${money(d.optLong("pricePiasters"))}", 13, muted))
                addView(button("✎  تعديل الاسم والسعر", blue) { editDrinkDialog(d.optString("id"), d.optString("name"), d.optLong("pricePiasters")) })
                addView(button("⌫  حذف من القائمة", panel) { store.deleteDrink(d.optString("id")); render() })
                addView(button("＋  تسجيل طلب", panel) { orderDialog(d.optString("id"), d.optString("name")) })
            }
        }
    }

    private fun drinkDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = field("اسم المشروب"); val price = field("السعر بالجنيه")
        box.addView(name); box.addView(price)
        AlertDialog.Builder(this).setTitle("إضافة مشروب").setView(box)
            .setNegativeButton("إلغاء", null).setPositiveButton("حفظ", null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val p = price.text.toString().toDoubleOrNull()
                        if (name.text.isBlank() || p == null || p < 0) { toast("أدخل الاسم والسعر بشكل صحيح."); return@setOnClickListener }
                        runCatching { store.addDrink(name.text.toString(), (p * 100).toLong()); dialog.dismiss(); render() }
                            .onFailure { toast(it.message ?: "تعذر الحفظ.") }
                    }
                }
                dialog.show()
            }
    }

    private fun editDrinkDialog(id: String, currentName: String, currentPrice: Long) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = field("اسم المشروب").apply { setText(currentName) }
        val price = field("السعر بالجنيه").apply { setText((currentPrice / 100.0).toString()) }
        box.addView(name); box.addView(price)
        AlertDialog.Builder(this).setTitle("تعديل المشروب").setView(box)
            .setNegativeButton("إلغاء", null).setPositiveButton("حفظ التعديل", null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val p = price.text.toString().toDoubleOrNull()
                        if (name.text.isBlank() || p == null || p < 0) {
                            toast("أدخل الاسم والسعر بشكل صحيح."); return@setOnClickListener
                        }
                        runCatching {
                            store.updateDrink(id, name.text.toString(), (p * 100).toLong())
                            dialog.dismiss(); toast("تم تحديث بيانات المشروب."); render()
                        }.onFailure { toast(it.message ?: "تعذر تعديل المشروب.") }
                    }
                }
                dialog.show()
            }
    }

    private fun orderDialog(drinkId: String, drinkName: String) {
        var quantity = 1
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val quantityLabel = label("1", 24, white, true).apply { gravity = Gravity.CENTER }
        val quantityRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        quantityRow.addView(button("−", danger) { quantity = (quantity - 1).coerceAtLeast(1); quantityLabel.text = quantity.toString() }, LinearLayout.LayoutParams(dp(64), dp(48)))
        quantityRow.addView(quantityLabel, LinearLayout.LayoutParams(dp(90), dp(48)))
        quantityRow.addView(button("+", accent) { quantity = (quantity + 1).coerceAtMost(99); quantityLabel.text = quantity.toString() }, LinearLayout.LayoutParams(dp(64), dp(48)))
        val active = store.activeSessions()
        val labels = listOf("بيع مباشر") + active.map { it.deviceName }
        val session = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, labels) }
        box.addView(label("المشروب: " + drinkName, 14, muted))
        box.addView(label("الكمية", 12, muted)); box.addView(quantityRow)
        box.addView(label("إضافة الطلب إلى", 12, muted)); box.addView(session)
        AlertDialog.Builder(this).setTitle("تسجيل طلب").setView(box)
            .setNegativeButton("إلغاء", null).setPositiveButton("تأكيد الطلب", null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val index = session.selectedItemPosition
                        val sessionId = if (index == 0) null else active.getOrNull(index - 1)?.id
                        runCatching {
                            val total = store.orderDrink(drinkId, quantity, sessionId)
                            dialog.dismiss(); toast("تم تسجيل الطلب: " + money(total)); render()
                        }.onFailure { toast(it.message ?: "تعذر تسجيل الطلب.") }
                    }
                }
                dialog.show()
            }
    }
    private fun sessionDrinkControls(sessionId: String): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(label("طلبات المشروبات لهذه الجلسة", 13, blue, true))
        val orders = parse(store.sessionDrinkOrdersJson(sessionId))
        if (orders.length() == 0) box.addView(label("لم تُطلب مشروبات بعد.", 11, muted))
        else for (i in 0 until orders.length()) {
            val item = orders.getJSONObject(i)
            box.addView(label(item.optString("drinkName") + " × " + item.optInt("quantity") + " • " + money(item.optLong("totalPiasters")), 12, white))
        }
        val drinks = parse(store.drinksJson())
        if (drinks.length() == 0) {
            box.addView(label("أضف المشروبات من قسم المشروبات أولاً.", 11, muted))
            box.addView(inventorySessionControls(sessionId))
            return box
        }
        var selectedDrinkIndex = 0
        val drinkTiles = mutableListOf<LinearLayout>()
        val drinkGrid = GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        fun updateDrinkSelection() {
            drinkTiles.forEachIndexed { index, tile ->
                val selected = index == selectedDrinkIndex
                val tint = drinkTint(index)
                tile.background = shape(if (selected) Color.rgb(38, 55, 78) else Color.rgb(20, 27, 45), 16).apply {
                    setStroke(dp(if (selected) 2 else 1), if (selected) tint else Color.rgb(55, 68, 95))
                }
                tile.elevation = dp(if (selected) 5 else 1).toFloat()
                if (tile.childCount > 2) {
                    (tile.getChildAt(1) as? TextView)?.setTextColor(if (selected) white else muted)
                    (tile.getChildAt(2) as? TextView)?.setTextColor(tint)
                }
            }
        }
        for (i in 0 until drinks.length()) {
            val drink = drinks.getJSONObject(i)
            val tint = drinkTint(i)
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(9), dp(7), dp(9))
                background = shape(Color.rgb(20, 27, 45), 16)
                addView(GlowIconView(this@MainActivity, "drink_$i"), LinearLayout.LayoutParams(dp(48), dp(48)))
                addView(label(drink.optString("name"), 12, muted, true).apply { gravity = Gravity.CENTER; maxLines = 1 })
                addView(label(money(drink.optLong("pricePiasters")), 11, tint, true).apply { gravity = Gravity.CENTER })
                setOnClickListener { selectedDrinkIndex = i; updateDrinkSelection() }
            }
            drinkTiles.add(tile)
            drinkGrid.addView(tile, GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply { width = 0; height = dp(112); setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }
        updateDrinkSelection()
        var quantity = 1
        val quantityLabel = label("1", 22, white, true).apply { gravity = Gravity.CENTER }
        val quantityRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        quantityRow.addView(button("−", danger) { quantity = (quantity - 1).coerceAtLeast(1); quantityLabel.text = quantity.toString() }, LinearLayout.LayoutParams(dp(58), dp(44)))
        quantityRow.addView(quantityLabel, LinearLayout.LayoutParams(dp(76), dp(44)))
        quantityRow.addView(button("+", accent) { quantity = (quantity + 1).coerceAtMost(99); quantityLabel.text = quantity.toString() }, LinearLayout.LayoutParams(dp(58), dp(44)))
        box.addView(label("اختر المشروب", 11, muted, true))
        box.addView(drinkGrid)
        box.addView(label("الكمية", 11, muted)); box.addView(quantityRow)
        box.addView(button("＋ إضافة للفاتورة", blue) {
            val drinkId = drinks.optJSONObject(selectedDrinkIndex)?.optString("id").orEmpty()
            runCatching {
                val total = store.orderDrink(drinkId, quantity, sessionId)
                toast("أُضيف المشروب للفاتورة: " + money(total))
                render()
            }.onFailure { toast(it.message ?: "تعذر إضافة المشروب للجلسة.") }
        })
        box.addView(inventorySessionControls(sessionId))
        return box
    }

    private fun inventorySessionControls(sessionId: String): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(label("إضافة صنف من المخزون إلى الفاتورة", 13, violet, true))
        val items = parse(store.inventoryJson())
        if (items.length() == 0) {
            box.addView(label("المخزون فارغ. أضف الأصناف من قسم المخزون أولاً.", 11, muted))
            return box
        }
        val available = (0 until items.length()).map { items.getJSONObject(it) }
            .filter { it.optInt("quantity") > 0 }
        if (available.isEmpty()) {
            box.addView(label("لا توجد كميات متاحة حالياً في المخزون.", 11, danger))
            return box
        }
        val picker = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                available.map { it.optString("name") + " • " + money(it.optLong("pricePiasters")) + " • المتاح " + it.optInt("quantity") })
        }
        var quantity = 1
        val quantityLabel = label("1", 22, white, true).apply { gravity = Gravity.CENTER }
        val quantityRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        quantityRow.addView(button("−", danger) { quantity = (quantity - 1).coerceAtLeast(1); quantityLabel.text = quantity.toString() },
            LinearLayout.LayoutParams(dp(58), dp(44)))
        quantityRow.addView(quantityLabel, LinearLayout.LayoutParams(dp(76), dp(44)))
        quantityRow.addView(button("+", accent) {
            val max = available.getOrNull(picker.selectedItemPosition)?.optInt("quantity") ?: 1
            quantity = (quantity + 1).coerceAtMost(max.coerceAtLeast(1))
            quantityLabel.text = quantity.toString()
        }, LinearLayout.LayoutParams(dp(58), dp(44)))
        box.addView(picker); box.addView(quantityRow)
        box.addView(button("＋ إضافة الصنف للفاتورة", violet) {
            val item = available.getOrNull(picker.selectedItemPosition) ?: return@button
            runCatching {
                val total = store.orderInventoryItem(item.optString("id"), quantity, sessionId)
                toast("تمت إضافة الصنف وخصم الكمية من المخزون: " + money(total))
                render()
            }.onFailure { toast(it.message ?: "تعذرت إضافة الصنف.") }
        })
        return box
    }

    private fun sessionInvoiceLines(sessionId: String): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val orders = parse(store.sessionDrinkOrdersJson(sessionId))
        val inventoryOrders = parse(store.sessionInventoryOrdersJson(sessionId))
        if (orders.length() > 0) {
            box.addView(label("تفاصيل المشروبات في الفاتورة", 12, blue, true))
            for (i in 0 until orders.length()) {
                val item = orders.getJSONObject(i)
                box.addView(label("${item.optString("drinkName")} × ${item.optInt("quantity")} = ${money(item.optLong("totalPiasters"))}", 12, muted))
            }
        }
        if (inventoryOrders.length() > 0) {
            box.addView(label("أصناف المخزون", 12, violet, true))
            for (i in 0 until inventoryOrders.length()) {
                val item = inventoryOrders.getJSONObject(i)
                box.addView(label(item.optString("itemName") + " × " + item.optInt("quantity") +
                    " = " + money(item.optLong("totalPiasters")), 12, muted))
            }
        }
        return box
    }

    private fun renderExpenses() {
        section("سجل المصروفات")
        val finance = org.json.JSONObject(store.financeJson())
        card {
            addView(label("إجمالي المصروفات", 13, muted))
            addView(label(money(finance.optLong("expenses")), 24, orange, true))
            addView(label("صافي المحل", 13, muted))
            addView(label(money(finance.optLong("net")), 21, accent, true))
            addView(button("＋  تسجيل مصروف جديد", orange) { expenseDialog() })
        }
        val rows = parse(store.expensesJson())
        if (rows.length() == 0) card { addView(label("لا توجد مصروفات مسجلة بعد.", 13, muted)) }
        for (i in 0 until rows.length()) {
            val item = rows.getJSONObject(i)
            card {
                addView(label(item.optString("category"), 15, orange, true))
                addView(label(item.optString("description"), 14, white))
                addView(label(money(item.optLong("amountPiasters")), 18, white, true))
                addView(label(java.text.SimpleDateFormat("yyyy/MM/dd • hh:mm a", java.util.Locale("ar")).format(java.util.Date(item.optLong("occurredAt"))), 11, muted))
                addView(button("✎  تعديل المصروف", blue) { expenseDialog(item) })
                addView(button("⌫  حذف المصروف", panel) {
                    AlertDialog.Builder(this@MainActivity).setTitle("حذف المصروف؟")
                        .setMessage("سيتم حذف السجل من حسابات المصروفات والصافي.")
                        .setNegativeButton("إلغاء", null).setPositiveButton("حذف") { _, _ ->
                            runCatching { store.deleteExpense(item.optString("id")); render() }
                                .onFailure { toast(it.message ?: "تعذر حذف المصروف.") }
                        }.show()
                })
            }
        }
    }

    private fun expenseDialog(existing: org.json.JSONObject? = null) {
        val categories = listOf("كهرباء", "إيجار", "صيانة", "مشتريات", "رواتب", "إنترنت واتصالات", "نظافة", "أخرى")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val category = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, categories)
            val index = categories.indexOf(existing?.optString("category") ?: "").takeIf { it >= 0 } ?: 0
            setSelection(index)
        }
        val description = field("وصف المصروف / الجهة").apply { setText(existing?.optString("description") ?: "") }
        val amount = field("المبلغ بالجنيه").apply { setText(existing?.let { (it.optLong("amountPiasters") / 100.0).toString() } ?: "") }
        box.addView(label("تصنيف المصروف", 12, muted)); box.addView(category)
        box.addView(description); box.addView(amount)
        val dialog = AlertDialog.Builder(this).setTitle(if (existing == null) "تسجيل مصروف" else "تعديل المصروف")
            .setView(box).setNegativeButton("إلغاء", null).setPositiveButton("حفظ", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = amount.text.toString().trim().toDoubleOrNull()
                if (description.text.isBlank() || value == null || value <= 0) {
                    toast("أدخل وصفاً ومبلغاً أكبر من صفر."); return@setOnClickListener
                }
                runCatching {
                    if (existing == null) store.addExpense(category.selectedItem.toString(), description.text.toString(), (value * 100).toLong())
                    else store.updateExpense(existing.optString("id"), category.selectedItem.toString(), description.text.toString(), (value * 100).toLong())
                    dialog.dismiss(); toast("تم حفظ المصروف على الهاتف."); render()
                }.onFailure { toast(it.message ?: "تعذر حفظ المصروف.") }
            }
        }
        dialog.show()
    }

    private fun renderHistory() {
        section("الفواتير اليومية")
        val todayStart = dayStart(0)
        val today = org.json.JSONObject(store.dailyReportJson(todayStart, todayStart + 24L * 60L * 60L * 1000L))
        card {
            addView(label("أرباح اليوم", 17, white, true))
            addView(label(money(today.optLong("net")), 30, accent, true))
            addView(label("الإيرادات: " + money(today.optLong("totalIncome")) + " • المصروفات: " + money(today.optLong("expenses")), 13, muted))
            addView(label("عدد الفواتير: " + today.optInt("sessionCount"), 13, muted))
        }
        renderSelectedInvoiceDeleteAction()
        val sessions = parse(store.sessionsJson())
        val finished = (0 until sessions.length()).map { sessions.getJSONObject(it) }.filter { it.optString("status") == "finished" && it.optLong("endedAt") > 0L }
        for (offset in 0..30) {
            val start = dayStart(offset)
            val end = start + 24L * 60L * 60L * 1000L
            val dayRows = finished.filter { it.optLong("endedAt") >= start && it.optLong("endedAt") < end }
            if (dayRows.isEmpty() && offset > 0) continue
            val report = org.json.JSONObject(store.dailyReportJson(start, end))
            section(dayTitle(offset) + " • " + dayRows.size + " فاتورة")
            card {
                addView(label("صافي اليوم", 13, muted))
                addView(label(money(report.optLong("net")), 25, if (report.optLong("net") >= 0) accent else danger, true))
                addView(label("الإيرادات: " + money(report.optLong("totalIncome")) + " • المصروفات: " + money(report.optLong("expenses")), 13, muted))
            }
            dayRows.forEach { item ->
                card {
                    addView(label(item.optString("deviceName"), 16, white, true))
                    addView(label("قيمة الفاتورة: " + money(item.optLong("amountPiasters")), 17, orange, true))
                    addView(label("وقت الانتهاء: " + clock(item.optLong("endedAt")), 12, muted))
                    addView(button("عرض الفاتورة كاملة", blue) { showInvoiceDialog(item.optString("id")) })
                    addView(invoiceSelectionControl(item.optString("id")))
                }
            }
            if (dayRows.isEmpty()) card { addView(label("لا توجد فواتير مسجلة اليوم حتى الآن.", 13, muted)) }
        }
    }

    private val selectedInvoiceIds = linkedSetOf<String>()

    private fun invoiceSelectionControl(sessionId: String): CheckBox = CheckBox(this).apply {
        text = "تحديد هذه الفاتورة للحذف"
        setTextColor(muted)
        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        isChecked = selectedInvoiceIds.contains(sessionId)
        setOnCheckedChangeListener { _, checked ->
            if (checked) selectedInvoiceIds.add(sessionId) else selectedInvoiceIds.remove(sessionId)
            render()
        }
    }

    private fun renderSelectedInvoiceDeleteAction() {
        if (selectedInvoiceIds.isEmpty()) return
        card {
            addView(label("تم تحديد ${selectedInvoiceIds.size} فاتورة", 14, white, true))
            addView(button("حذف المحدد 🔒", danger) { confirmSelectedInvoiceDelete() })
            addView(button("إلغاء التحديد", panel) { selectedInvoiceIds.clear(); render() })
        }
    }

    private fun confirmSelectedInvoiceDelete() {
        val ids = selectedInvoiceIds.toList()
        if (ids.isEmpty()) {
            toast("حدد فاتورة واحدة على الأقل أولاً.")
            return
        }
        val password = EditText(this).apply {
            hint = "كلمة مرور الحذف"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), 0)
            addView(label("سيتم حذف ${ids.size} فاتورة نهائياً من السجلات والإيرادات. أدخل كلمة المرور للمتابعة.", 13, muted))
            addView(password)
        }
        val dialog = AlertDialog.Builder(this).setTitle("تأكيد حذف الفواتير المحددة")
            .setView(box).setNegativeButton("إلغاء", null).setPositiveButton("حذف المحدد", null).create()
        dialog.setOnShowListener {
            applyDarkDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(danger)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (passwordHash(password.text.toString()) != storedInvoicePasswordHash()) {
                    password.error = "كلمة المرور غير صحيحة"
                    return@setOnClickListener
                }
                runCatching {
                    store.deleteInvoices(ids)
                    selectedInvoiceIds.clear()
                    dialog.dismiss()
                    toast("تم حذف ${ids.size} فاتورة وسجلاتها من الإيرادات.")
                    render()
                }.onFailure { toast(it.message ?: "تعذر حذف الفواتير المحددة.") }
            }
        }
        dialog.show()
    }

    private fun renderStats() {
        section("إحصائيات الشهر")
        val month = java.util.Calendar.getInstance()
        month.add(java.util.Calendar.MONTH, statsMonthOffset)
        month.set(java.util.Calendar.DAY_OF_MONTH, 1)
        month.set(java.util.Calendar.HOUR_OF_DAY, 0); month.set(java.util.Calendar.MINUTE, 0)
        month.set(java.util.Calendar.SECOND, 0); month.set(java.util.Calendar.MILLISECOND, 0)
        val start = month.timeInMillis
        val endCalendar = month.clone() as java.util.Calendar
        endCalendar.add(java.util.Calendar.MONTH, 1)
        val end = endCalendar.timeInMillis
        val monthName = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale("ar")).format(month.time)
        val todayStart = dayStart(0)
        val todayReport = org.json.JSONObject(store.dailyReportJson(todayStart, todayStart + 24L * 60L * 60L * 1000L))
        card {
            addView(label("فواتير اليوم • " + dayTitle(0), 17, white, true))
            addView(label(money(todayReport.optLong("net")), 30, accent, true))
            addView(label("إجمالي الإيرادات: " + money(todayReport.optLong("totalIncome")), 14, muted))
            addView(label("المصروفات: " + money(todayReport.optLong("expenses")) + " • عدد الفواتير: " + todayReport.optInt("sessionCount"), 13, muted))
            addView(button("فتح فواتير اليوم", blue) { currentTab = "history"; render() })
        }
        val report = org.json.JSONObject(store.monthlyReportJson(start, end))
        val sessionsIncome = report.optLong("sessionIncome")
        val drinksIncome = report.optLong("drinkIncome")
        val expensesTotal = report.optLong("expenses")
        val totalIncome = sessionsIncome + drinksIncome
        val net = totalIncome - expensesTotal
        val monthNav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        monthNav.addView(button("الشهر السابق  ‹", blue) { statsMonthOffset--; render() },
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(5) })
        monthNav.addView(label(monthName, 15, white, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        monthNav.addView(button("›  التالي", violet) { if (statsMonthOffset < 0) statsMonthOffset++; render() },
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(5) })
        content.addView(monthNav)
        metricCard("إجمالي الإيرادات", money(totalIncome), "stats")
        val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        metrics.addView(metricTile("دخل الجلسات", money(sessionsIncome), accent), LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(6) })
        metrics.addView(metricTile("دخل المشروبات", money(drinksIncome), blue), LinearLayout.LayoutParams(0,-2,1f))
        content.addView(metrics)
        val costs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        costs.addView(metricTile("المصروفات", money(expensesTotal), orange), LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(6) })
        costs.addView(metricTile("صافي الشهر", money(net), if (net >= 0) accent else danger), LinearLayout.LayoutParams(0,-2,1f))
        content.addView(costs)
        val sessionCount = report.optInt("sessionCount")
        val average = if (sessionCount == 0) 0L else report.optLong("sessionBillsTotal") / sessionCount
        val count = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        count.addView(metricTile("جلسات منتهية", sessionCount.toString(), violet), LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(6) })
        count.addView(metricTile("طلبات مشروبات", report.optInt("drinkOrderCount").toString(), blue), LinearLayout.LayoutParams(0,-2,1f))
        content.addView(count)
        card {
            addView(label("متوسط الفاتورة", 13, muted))
            addView(label(money(average), 23, white, true))
            addView(label("الإحصائيات محسوبة من سجلات الشهر المحدد فقط.", 11, muted))
        }
        section("جلسات هذا الشهر")
        renderSelectedInvoiceDeleteAction()
        val rows = parse(store.sessionsJson())
        val finished = (0 until rows.length()).map { rows.getJSONObject(it) }
            .filter { it.optString("status") == "finished" && it.optLong("endedAt") >= start && it.optLong("endedAt") < end }
        finished.take(50).forEach { item -> card {
            addView(label(item.optString("deviceName"),15,white,true))
            addView(label("قيمة الفاتورة: " + money(item.optLong("amountPiasters")),14,orange,true))
            addView(label("بدأت: " + fullDate(item.optLong("startedAt")),11,muted))
            if (item.has("endedAt")) addView(label("انتهت: " + fullDate(item.optLong("endedAt")),11,muted))
            addView(button("عرض الفاتورة كاملة", blue) { showInvoiceDialog(item.optString("id")) })
            addView(invoiceSelectionControl(item.optString("id")))
        } }
        if (finished.isEmpty()) card { addView(label("لا توجد جلسات منتهية في هذا الشهر حتى الآن.",13,muted)) }
    }

    private fun renderSettings() {
        section("إعدادات النظام")
        card {
            addView(GlowIconView(this@MainActivity,"settings"),LinearLayout.LayoutParams(dp(52),dp(52)))
            addView(label("MY CYBER • الوضع المحلي",18,white,true))
            addView(label("تطبيق Android أصلي دون WebView أو حساب سحابي. البيانات محفوظة محلياً على الهاتف.",13,muted))
        }
        val deviceCount=parse(store.devicesJson()).length()
        val drinkCount=parse(store.drinksJson()).length()
        val inventoryCount=parse(store.inventoryJson()).length()
        val tvCount=TvLocalClient.load(this).size
        val sessionCount=parse(store.sessionsJson()).length()
        card {
            addView(label("حالة البيانات المحلية",16,white,true))
            addView(label("الأجهزة: $deviceCount",13,muted))
            addView(label("المشروبات: $drinkCount",13,muted))
            addView(label("أصناف المخزون: $inventoryCount",13,muted))
            addView(label("الشاشات المقترنة: $tvCount",13,muted))
            addView(label("سجلات الجلسات: $sessionCount",13,muted))
            addView(label("الحفظ يتم مباشرة على الهاتف.",11,accent))
        }
        card {
            addView(label("حماية الفواتير",16,white,true))
            addView(label("كلمة مرور حذف الفواتير مستقلة عن كلمات المرور الأخرى.",13,muted))
            addView(button("تغيير كلمة مرور حذف الفواتير",blue) { changeInvoicePasswordDialog() })
        }
        card {
            addView(label("حماية إظهار الشاشات",16,white,true))
            addView(label("سيُطلب إدخال كلمة المرور في كل مرة تضغط فيها على إظهار لأي شاشة.",13,muted))
            addView(button("تغيير كلمة مرور إظهار الشاشات",violet) {
                changeProtectedPasswordDialog("screen_show_password_hash", "تغيير كلمة مرور إظهار الشاشات")
            })
        }
        card {
            addView(label("حماية المخزون",16,white,true))
            addView(label("إضافة صنف أو تعديل بياناته أو حذفه تتطلب كلمة مرور مستقلة عن كلمة مرور الفواتير.",13,muted))
            addView(button("تغيير كلمة مرور المخزون",accent) {
                changeProtectedPasswordDialog("inventory_password_hash", "تغيير كلمة مرور المخزون")
            })
            addView(button("فتح المخزون",violet) { currentTab="inventory"; render() })
        }
        card {
            addView(label("الشاشات الذكية",16,white,true))
            addView(label("الاتصال عبر Wi-Fi المحلية أو نقطة اتصال الهاتف، ولا يتطلب إنترنت. ربط الشاشة اختياري.",13,muted))
            addView(button("إدارة الأجهزة والشاشات",violet) { currentTab="devices"; render() })
        }
        card { addView(label("المطور KAMNDER",13,muted,true)) }
    }

    private fun passwordHash(value: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { byte -> "%02x".format(byte) }

    private fun storedInvoicePasswordHash(): String =
        securityPrefs.getString("invoice_delete_password_hash", null) ?: passwordHash("omer123")

    private fun storedProtectedPasswordHash(key: String): String =
        securityPrefs.getString(key, null) ?: passwordHash("omer123")

    private fun requestProtectedAction(key: String, title: String, action: () -> Unit) {
        val password = EditText(this).apply {
            hint = "كلمة المرور"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), 0)
            addView(password)
        }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(box)
            .setNegativeButton("إلغاء", null).setPositiveButton("تأكيد", null).create()
        dialog.setOnShowListener {
            applyDarkDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (passwordHash(password.text.toString()) != storedProtectedPasswordHash(key)) {
                    password.error = "كلمة المرور غير صحيحة"
                    return@setOnClickListener
                }
                dialog.dismiss()
                action()
            }
        }
        dialog.show()
    }

    private fun withInventoryPassword(action: () -> Unit) {
        requestProtectedAction("inventory_password_hash", "تأكيد كلمة مرور المخزون", action)
    }

    private fun changeProtectedPasswordDialog(key: String, title: String) {
        fun passwordField(hintText: String) = EditText(this).apply {
            hint = hintText
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val oldPassword = passwordField("كلمة المرور الحالية")
        val newPassword = passwordField("كلمة المرور الجديدة")
        val confirmPassword = passwordField("تأكيد كلمة المرور الجديدة")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
            addView(oldPassword); addView(newPassword); addView(confirmPassword)
        }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(box)
            .setNegativeButton("إلغاء", null).setPositiveButton("حفظ", null).create()
        dialog.setOnShowListener {
            applyDarkDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val oldValue = oldPassword.text.toString()
                val newValue = newPassword.text.toString()
                when {
                    passwordHash(oldValue) != storedProtectedPasswordHash(key) -> oldPassword.error = "كلمة المرور الحالية غير صحيحة"
                    newValue.length < 4 -> newPassword.error = "اجعل كلمة المرور 4 أحرف أو أكثر"
                    newValue != confirmPassword.text.toString() -> confirmPassword.error = "تأكيد كلمة المرور غير مطابق"
                    else -> {
                        securityPrefs.edit().putString(key, passwordHash(newValue)).apply()
                        dialog.dismiss()
                        toast("تم تغيير كلمة المرور وحفظها على هذا الهاتف.")
                    }
                }
            }
        }
        dialog.show()
    }

    private fun changeInvoicePasswordDialog() {
        fun passwordField(hintText: String) = EditText(this).apply {
            hint = hintText
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val oldPassword = passwordField("كلمة المرور الحالية")
        val newPassword = passwordField("كلمة المرور الجديدة")
        val confirmPassword = passwordField("تأكيد كلمة المرور الجديدة")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
            addView(oldPassword); addView(newPassword); addView(confirmPassword)
        }
        val dialog = AlertDialog.Builder(this).setTitle("تغيير كلمة مرور الفواتير")
            .setView(box).setNegativeButton("إلغاء", null).setPositiveButton("حفظ", null).create()
        dialog.setOnShowListener {
            applyDarkDialog(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val oldValue = oldPassword.text.toString()
                val newValue = newPassword.text.toString()
                val confirmValue = confirmPassword.text.toString()
                when {
                    passwordHash(oldValue) != storedInvoicePasswordHash() -> oldPassword.error = "كلمة المرور القديمة غير صحيحة"
                    newValue.length < 4 -> newPassword.error = "اجعل كلمة المرور 4 أحرف أو أكثر"
                    newValue != confirmValue -> confirmPassword.error = "تأكيد كلمة المرور غير مطابق"
                    else -> {
                        securityPrefs.edit().putString("invoice_delete_password_hash", passwordHash(newValue)).apply()
                        dialog.dismiss()
                        toast("تم تغيير كلمة المرور وحفظها على هذا الهاتف.")
                    }
                }
            }
        }
        dialog.show()
    }

    private fun metricCard(title:String,value:String,icon:String) {
        card {
            addView(GlowIconView(this@MainActivity,icon),LinearLayout.LayoutParams(dp(42),dp(42)))
            addView(label(title,12,muted))
            addView(label(value,24,white,true))
        }
    }

    private fun metricTile(title:String,value:String,tint:Int): LinearLayout = LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        setPadding(dp(13),dp(14),dp(13),dp(14))
        background=shape(panel,18).apply { setStroke(dp(1),Color.argb(145,Color.red(tint),Color.green(tint),Color.blue(tint))) }
        addView(label(title,11,muted)); addView(label(value,16,tint,true))
    }

    private fun drinkTint(index: Int): Int = listOf(
        Color.rgb(45, 190, 255), Color.rgb(255, 104, 130), Color.rgb(255, 177, 74),
        Color.rgb(82, 220, 160), Color.rgb(174, 125, 255), Color.rgb(255, 128, 205)
    )[index.mod(6)]

    private fun applyDarkDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(shape(Color.rgb(24, 31, 53), 20))
        val titleId = resources.getIdentifier("alertTitle", "id", "android")
        if (titleId != 0) dialog.findViewById<TextView>(titleId)?.setTextColor(white)
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach { which ->
            dialog.getButton(which)?.setTextColor(if (which == AlertDialog.BUTTON_POSITIVE) accent else muted)
        }
    }

    private fun fullDate(time: Long) =
        java.text.SimpleDateFormat("dd/MM/yyyy hh:mm a", java.util.Locale("ar")).format(java.util.Date(time))

    private fun updateNavSelection() {
        navButtons.forEach { (key, view) ->
            val selected = key == currentTab
            val navColors = listOf(Color.rgb(16, 91, 150), Color.rgb(20, 112, 105), Color.rgb(91, 65, 157),
                Color.rgb(155, 82, 30), Color.rgb(26, 113, 139), Color.rgb(145, 55, 90),
                Color.rgb(35, 105, 75), Color.rgb(95, 80, 35), Color.rgb(55, 77, 130), Color.rgb(125, 55, 145))
            val index = navButtons.keys.indexOf(key).coerceIn(0, navColors.lastIndex)
            view.background = shape(navColors[index], 17).apply { setStroke(dp(2), Color.argb(210, 120, 220, 255)) }
            view.elevation = dp(if (selected) 11 else 6).toFloat()
            if (view.childCount > 1 && view.getChildAt(1) is TextView) {
                (view.getChildAt(1) as TextView).setTextColor(white)
            }
        }
    }

    private fun updateModeButtons(single: Button, multi: Button, mode: String) {
        val isSingle = mode == "single"
        single.background = shape(if (isSingle) accent else Color.rgb(20, 28, 48), 14)
        multi.background = shape(if (!isSingle) accent else Color.rgb(20, 28, 48), 14)
        single.setTextColor(if (isSingle) Color.rgb(8, 25, 27) else white)
        multi.setTextColor(if (!isSingle) Color.rgb(8, 25, 27) else white)
    }

    private fun section(text: String) {
        val kind = when {
            text.contains("جلس") || text.contains("تشغيل") -> "timer"
            text.contains("جهاز") || text.contains("شاشة") -> "device"
            text.contains("مشروب") -> "drink"
            text.contains("إيراد") || text.contains("سجل") -> "stats"
            else -> "invoice"
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(12), 0, dp(8))
        }
        row.addView(GlowIconView(this, kind), LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) })
        row.addView(label(text, 17, white, true), LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(row)
    }
    private fun card(build: LinearLayout.() -> Unit) {
        val tint = cardPalette[cardSequence.mod(cardPalette.size)]
        cardSequence++
        val glow = Color.rgb((Color.red(tint) + 75).coerceAtMost(255), (Color.green(tint) + 75).coerceAtMost(255), (Color.blue(tint) + 75).coerceAtMost(255))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(15), dp(16), dp(15))
            background = shape(tint, 22).apply { setStroke(dp(2), Color.argb(220, Color.red(glow), Color.green(glow), Color.blue(glow))) }
            elevation = dp(10).toFloat()
        }
        box.build()
        val lp = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        content.addView(box, lp)
    }
    private fun label(text: String, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size.toFloat(); setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.RIGHT; setPadding(0, dp(4), 0, dp(4))
    }
    private fun field(hintText: String) = EditText(this).apply {
        hint = hintText; setHintTextColor(Color.rgb(145, 157, 190)); setTextColor(white); textSize = 16f
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        setSingleLine(true); minHeight = dp(54)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = shape(Color.rgb(31, 38, 64), 15).apply { setStroke(dp(1), Color.rgb(86, 105, 157)) }
    }
    private fun button(text: String, color: Int, action: () -> Unit) = Button(this).apply {
        val visualColor = when {
            text.contains("إنهاء") || text.contains("حذف") || text.contains("إظلام") -> danger
            text.contains("بدء") || text.contains("إضافة") || text.contains("اقتران") || text.contains("تأكيد") -> accent
            text.contains("فحص") || text.contains("تمديد") -> blue
            text.contains("تسجيل") || text.contains("حفظ") -> violet
            text.contains("إظهار") -> blue
            else -> if (color == accent) accent else Color.rgb(43, 58, 77)
        }
        this.text = text
        isAllCaps = false
        textSize = 13.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (visualColor == orange) Color.rgb(20, 25, 32) else Color.WHITE)
        minHeight = dp(48)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        elevation = dp(2).toFloat()
        background = shape(visualColor, 14).apply { setStroke(dp(1), Color.argb(115, 225, 240, 255)) }
        setOnClickListener { action() }
    }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun parse(value: String) = JSONArray(value)
    private fun dayStart(daysAgo: Int): Long {
        val calendar = java.util.Calendar.getInstance()
        calendar.add(java.util.Calendar.DAY_OF_YEAR, -daysAgo)
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0); calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0); calendar.set(java.util.Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
    private fun dayTitle(daysAgo: Int): String {
        val calendar = java.util.Calendar.getInstance()
        calendar.add(java.util.Calendar.DAY_OF_YEAR, -daysAgo)
        val date = java.text.SimpleDateFormat("dd MMMM yyyy", java.util.Locale("ar")).format(calendar.time)
        return when (daysAgo) { 0 -> "اليوم • " + date; 1 -> "أمس • " + date; else -> date }
    }
    private fun money(piasters: Long) = String.format("%.2f ج.م", piasters / 100.0)
    private fun clock(time: Long) = java.text.SimpleDateFormat("hh:mm a", java.util.Locale("ar")).format(java.util.Date(time))
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        if (sessionReceiverRegistered) {
            runCatching { unregisterReceiver(sessionFinishedReceiver) }
            sessionReceiverRegistered = false
        }
        io.shutdown()
        super.onDestroy()
    }
}
