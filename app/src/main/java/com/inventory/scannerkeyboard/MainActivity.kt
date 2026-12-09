package com.inventory.scannerkeyboard

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextWatcher
import android.text.Editable
import android.os.Looper
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.SeekBar
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

/** Màn hình cài đặt Keyboard Scan - SPX. */
class MainActivity : Activity() {

    private var prefs: Prefs? = null
    private var ready = false
    private var keySound: KeySound? = null
    private val soundRows = ArrayList<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Nếu lần chạy trước bị sập, hiện nội dung lỗi để gửi cho người hỗ trợ.
        val crash = getSharedPreferences("crash", Context.MODE_PRIVATE).getString("trace", null)
        if (crash != null) {
            showText("ỨNG DỤNG ĐÃ BỊ LỖI LẦN TRƯỚC", crash, clearable = true)
            return
        }
        try {
            setContentView(R.layout.activity_main)
            setup()
            Fonts.apply(window.decorView)
            ready = true
        } catch (e: Throwable) {
            showText("LỖI KHI MỞ MÀN HÌNH", Log.getStackTraceString(e), clearable = false)
        }
    }

    private fun setup() {
        val p = Prefs(this)
        prefs = p
        findViewById<TextView>(R.id.btnCamPerm).setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        }
        findViewById<TextView>(R.id.btnEnable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<TextView>(R.id.btnPick).setOnClickListener {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }
        findViewById<TextView>(R.id.btnButtonLayout).setOnClickListener {
            startActivity(Intent(this, ButtonLayoutActivity::class.java))
        }
        findViewById<TextView>(R.id.btnTheme).setOnClickListener {
            startActivity(Intent(this, ThemeActivity::class.java))
        }
        findViewById<TextView>(R.id.btnTransfer).setOnClickListener {
            startActivity(Intent(this, TransferActivity::class.java))
        }
        setupFormats(p)
        makeCollapsible(findViewById(R.id.cardFormats), { p.collapseFormats }, { p.collapseFormats = it },
            { "Đang bật ${ScanFormats.count(p.scanFormats)}/${ScanFormats.ALL.size} loại" })
        makeCollapsible(findViewById(R.id.cardSound), { p.collapseSound }, { p.collapseSound = it },
            { if (!p.keySound) "Đang tắt" else "Kiểu ${p.keySoundType + 1} · ${p.keySoundVolume}%" })
        setupDevUnlock(p)
        setupGuide()
        setupAutoSave()
        et(R.id.etDebounce).setText(p.debounceMs.toString())
        et(R.id.etScanDelay).setText(p.scanDelayMs.toString())
        et(R.id.etVibrateMs).setText(p.vibrateMs.toString())
        et(R.id.etEnterDelay).setText(p.enterDelayMs.toString())
        et(R.id.etDimPercent).setText(p.dimPercent.toString())
        et(R.id.etCamHeight).setText(p.cameraHeightDp.toString())
        et(R.id.etIdleOff).setText(p.idleOffSec.toString())
        sw(R.id.swEnter).isChecked = p.sendEnter
        sw(R.id.swAutoStart).isChecked = p.autoStart
        sw(R.id.swBeep).isChecked = p.beep
        sw(R.id.swVibrate).isChecked = p.vibrate
        sw(R.id.swKeepOn).isChecked = p.keepScreenOn
        sw(R.id.swDim).isChecked = p.dimScreen
        setupSound(p)
        setupHaptic(p)
    }

    /** Mục "Rung khi chạm / gõ phím": công tắc + cường độ. Lưu ngay, kéo xong thì rung thử. */
    private fun setupHaptic(p: Prefs) {
        sw(R.id.swKeyHaptic).isChecked = p.keyHaptic
        sw(R.id.swKeyHaptic).setOnCheckedChangeListener { _, on ->
            p.keyHaptic = on
            if (on) Haptics.tick(this, p.keyHapticStrength)
        }
        val sb = findViewById<SeekBar>(R.id.sbHaptic)
        val tv = findViewById<TextView>(R.id.tvHaptic)
        sb.progress = p.keyHapticStrength
        tv.text = "Cường độ rung: ${p.keyHapticStrength}%"
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                val x = v.coerceAtLeast(1)
                p.keyHapticStrength = x
                tv.text = "Cường độ rung: $x%"
                if (fromUser) SeekAssist.tick(this@MainActivity)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { Haptics.tick(this@MainActivity, p.keyHapticStrength) }
        })
        SeekAssist.wrap(sb)   // nút − / + ở hai đầu thanh, mỗi lần bấm rung thử đúng cường độ mới
    }

    /** Mục "Âm thanh gõ phím": bật/tắt, 8 kiểu có nghe thử, thanh âm lượng. Lưu ngay khi thay đổi. */
    private fun setupSound(p: Prefs) {
        sw(R.id.swSuggest).isChecked = p.suggestEnabled
        sw(R.id.swSuggest).setOnCheckedChangeListener { _, on -> p.suggestEnabled = on }
        sw(R.id.swAutoLang).isChecked = p.autoLang
        sw(R.id.swAutoLang).setOnCheckedChangeListener { _, on -> p.autoLang = on }
        sw(R.id.swAutoCorrect).isChecked = p.autoCorrect
        sw(R.id.swAutoCorrect).setOnCheckedChangeListener { _, on -> p.autoCorrect = on }
        sw(R.id.swAutoAccent).isChecked = p.autoAccent
        sw(R.id.swAutoAccent).setOnCheckedChangeListener { _, on -> p.autoAccent = on }
        sw(R.id.swAutoTone).isChecked = p.autoTone
        sw(R.id.swAutoTone).setOnCheckedChangeListener { _, on -> p.autoTone = on }
        sw(R.id.swLearn).isChecked = p.learnHabits
        sw(R.id.swLearn).setOnCheckedChangeListener { _, on -> p.learnHabits = on }
        findViewById<View>(R.id.btnPersonalDict).setOnClickListener { showPersonalDictionary() }
        findViewById<View>(R.id.btnClearLearned).setOnClickListener { confirmClearLearned() }
        refreshLearnInfo()
        sw(R.id.swKeySound).isChecked = p.keySound
        sw(R.id.swKeySound).setOnCheckedChangeListener { _, on -> p.keySound = on }
        val list = findViewById<LinearLayout>(R.id.soundList)
        val d = resources.displayMetrics.density
        soundRows.clear()
        list.removeAllViews()
        // Hai cột đối xứng: mỗi ô một kiểu âm thanh, chữ căn giữa, cùng chiều cao
        KeySound.NAMES.withIndex().chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { col, (i, name) ->
                val tv = TextView(this).apply {
                    text = "▶  ${i + 1}. $name"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setSingleLine()
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text))
                    setBackgroundResource(R.drawable.bg_toggle)
                    isClickable = true
                    setPadding((8 * d).toInt(), 0, (8 * d).toInt(), 0)
                    setOnClickListener {
                        p.keySoundType = i
                        markSound(i)
                        ensureSound()?.play(i, p.keySoundVolume)
                    }
                }
                soundRows.add(tv)
                row.addView(tv, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply {
                    if (col == 0) marginEnd = (4 * d).toInt() else marginStart = (4 * d).toInt()
                })
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f).apply { marginStart = (4 * d).toInt() })
            list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (6 * d).toInt() })
        }
        markSound(p.keySoundType)
        ensureSound() // nạp sẵn để lần nghe thử đầu tiên không bị lỡ
        val sb = findViewById<SeekBar>(R.id.sbVolume)
        val tvVol = findViewById<TextView>(R.id.tvVolume)
        sb.progress = p.keySoundVolume
        tvVol.text = "Âm lượng: ${p.keySoundVolume}%"
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                p.keySoundVolume = v
                tvVol.text = "Âm lượng: $v%"
                if (fromUser) SeekAssist.tick(this@MainActivity)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { ensureSound()?.play(p.keySoundType, p.keySoundVolume) }
        })
        SeekAssist.wrap(sb) { ensureSound()?.play(p.keySoundType, p.keySoundVolume) }
    }

    // ------------------------------------------------------------------ Tùy chọn cho nhà phát triển (ẩn)
    private var logoTaps = 0
    /**
     * Danh sách loại mã được quét, chia 2 cột đối xứng: mỗi loại một ô (tên + công tắc, mô tả nhỏ bên dưới).
     * Lưu và áp dụng ngay khi gạt; luôn giữ lại ít nhất một loại.
     */
    private fun setupFormats(p: Prefs) {
        val host = findViewById<LinearLayout>(R.id.formatHost)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        host.removeAllViews()
        val switches = ArrayList<Pair<ScanFormats.Fmt, android.widget.Switch>>()
        fun refresh() {
            val mask = p.scanFormats
            switches.forEach { (f, s) ->
                val want = (mask and f.bit) != 0
                if (s.isChecked != want) {
                    val l = s.tag as? CompoundButton.OnCheckedChangeListener
                    s.setOnCheckedChangeListener(null); s.isChecked = want; s.setOnCheckedChangeListener(l)
                }
            }
        }
        fun cell(f: ScanFormats.Fmt): LinearLayout {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_cell)
                setPadding(dp(10), dp(8), dp(8), dp(8))
                minimumHeight = dp(62)
            }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(this).apply {
                text = f.name; textSize = 13f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text))
                setTypeface(null, Typeface.BOLD); setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val sw = android.widget.Switch(this).apply { isChecked = (p.scanFormats and f.bit) != 0 }
            val l = CompoundButton.OnCheckedChangeListener { _, on ->
                val cur = p.scanFormats
                val next = if (on) cur or f.bit else cur and f.bit.inv()
                if (next == 0) {
                    Toast.makeText(this, "Cần bật ít nhất một loại mã.", Toast.LENGTH_SHORT).show()
                    refresh()
                } else p.scanFormats = next
            }
            sw.tag = l
            sw.setOnCheckedChangeListener(l)
            switches.add(f to sw)
            top.addView(sw)
            c.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            c.addView(TextView(this).apply {
                text = f.desc; textSize = 11f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.muted))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
            return c
        }
        ScanFormats.ALL.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
            pair.forEachIndexed { i, f ->
                row.addView(cell(f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    .apply { if (i == 0) marginEnd = dp(4) else marginStart = dp(4) })
            }
            // Số loại lẻ: ô trống ở cột phải để cả hai cột luôn bằng nhau
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f).apply { marginStart = dp(4) })
            host.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun small(text: String, click: () -> Unit) = TextView(this).apply {
            this.text = text; textSize = 12f; gravity = Gravity.CENTER; setTextColor(android.graphics.Color.WHITE)
            setTypeface(null, Typeface.BOLD); setBackgroundResource(R.drawable.bg_btn_secondary); isClickable = true
            setOnClickListener { click() }
        }
        btns.addView(small("BẬT TẤT CẢ") { p.scanFormats = ScanFormats.ALL_MASK; refresh() },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(4) })
        btns.addView(small("CHỈ MÃ PHỔ BIẾN") { p.scanFormats = ScanFormats.ALL[0].bit or ScanFormats.ALL[1].bit or ScanFormats.ALL[4].bit; refresh() },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(4) })
        host.addView(btns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
    }

    /**
     * Biến một thẻ cài đặt thành thẻ thu gọn / mở rộng: phần tiêu đề (con đầu tiên của thẻ) thêm mũi tên ở bên phải;
     * chạm vào hàng tiêu đề để ẩn / hiện toàn bộ phần còn lại. Trạng thái được nhớ giữa các lần mở.
     */
    private fun makeCollapsible(card: LinearLayout, get: () -> Boolean, set: (Boolean) -> Unit, summary: () -> String) {
        val d = resources.displayMetrics.density
        val title = card.getChildAt(0) as TextView
        card.removeViewAt(0)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true }
        row.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val sum = TextView(this).apply {
            textSize = 11f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.muted)); setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.END
        }
        row.addView(sum, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = (10 * d).toInt(); marginEnd = (6 * d).toInt() })
        val arrow = ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_down)
            setColorFilter(ContextCompat.getColor(this@MainActivity, R.color.muted))
        }
        row.addView(arrow, LinearLayout.LayoutParams((26 * d).toInt(), (26 * d).toInt()))
        card.addView(row, 0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        fun render(collapsed: Boolean, animate: Boolean) {
            if (animate) android.transition.TransitionManager.beginDelayedTransition(card)
            for (i in 1 until card.childCount) card.getChildAt(i).visibility = if (collapsed) View.GONE else View.VISIBLE
            sum.text = if (collapsed) summary() else ""
            val rot = if (collapsed) 0f else 180f      // mũi tên xuống = đang thu gọn (chạm để mở); lên = đang mở
            if (animate) arrow.animate().rotation(rot).setDuration(180L).start() else arrow.rotation = rot
        }
        render(get(), false)
        row.setOnClickListener {
            val now = !get()
            set(now)
            render(now, true)
        }
    }

    private var lastLogoTap = 0L

    /** Nhấn liên tiếp 5 lần vào logo SPX ở góc trên bên trái để mở; nhấn thêm 5 lần để ẩn. */
    private fun setupDevUnlock(p: Prefs) {
        applyDev(p)
        findViewById<View>(R.id.imgLogo).setOnClickListener {
            val now = SystemClock.uptimeMillis()
            logoTaps = if (now - lastLogoTap <= 1200L) logoTaps + 1 else 1
            lastLogoTap = now
            if (logoTaps >= 5) {
                logoTaps = 0
                p.devUnlocked = !p.devUnlocked
                applyDev(p)
                Toast.makeText(
                    this,
                    if (p.devUnlocked) "Đã mở Tùy chọn cho nhà phát triển" else "Đã ẩn Tùy chọn cho nhà phát triển",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun applyDev(p: Prefs) {
        val host = findViewById<LinearLayout>(R.id.devHost)
        if (p.devUnlocked) {
            // Mỗi lần mở lại bảng đều dựng từ dữ liệu ĐÃ LƯU, nên ẩn / hiện bảng không thể làm mất hay đổi nội dung.
            host.removeAllViews()
            DevOptions.build(this, host, p)
            host.visibility = View.VISIBLE
        } else host.visibility = View.GONE
    }

    private fun markSound(sel: Int) {
        soundRows.forEachIndexed { i, tv -> tv.isSelected = i == sel }
    }

    private fun ensureSound(): KeySound? {
        if (keySound == null) keySound = try { KeySound(this) } catch (_: Throwable) { null }
        return keySound
    }

    override fun onDestroy() {
        autoSaveHandler.removeCallbacks(autoSaveRunnable)
        keySound?.release()
        super.onDestroy()
    }

    private fun et(id: Int) = findViewById<EditText>(id)
    private fun sw(id: Int) = findViewById<CompoundButton>(id)
    private fun num(id: Int, def: Int, lo: Int, hi: Int) =
        (et(id).text.toString().toIntOrNull() ?: def).coerceIn(lo, hi)

    // ------------------------------------------------------------------ Tự lưu cài đặt: đổi là bàn phím nhận ngay
    private val autoSaveHandler = Handler(Looper.getMainLooper())
    private val autoSaveRunnable = Runnable { if (ready) try { saveSettings() } catch (_: Throwable) { } }

    private fun scheduleSave() {
        autoSaveHandler.removeCallbacks(autoSaveRunnable)
        autoSaveHandler.postDelayed(autoSaveRunnable, 500L)
    }

    /** Công tắc lưu ngay; ô số lưu sau khi ngừng gõ nửa giây. Trước đây chỉ lưu khi thoát màn hình nên bàn phím nhận chậm. */
    private fun setupAutoSave() {
        for (id in listOf(R.id.swEnter, R.id.swAutoStart, R.id.swBeep, R.id.swVibrate, R.id.swKeepOn, R.id.swDim)) {
            sw(id).setOnCheckedChangeListener { _, _ -> autoSaveHandler.removeCallbacks(autoSaveRunnable); if (ready) saveSettings() }
        }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { scheduleSave() }
        }
        for (id in listOf(R.id.etDebounce, R.id.etScanDelay, R.id.etVibrateMs, R.id.etEnterDelay, R.id.etDimPercent, R.id.etCamHeight, R.id.etIdleOff)) {
            et(id).addTextChangedListener(watcher)
        }
    }

    // ------------------------------------------------------------------ Hướng dẫn nhanh (hình minh họa dựng khi mở)
    private fun setupGuide() {
        val btn = findViewById<TextView>(R.id.btnGuide)
        val host = findViewById<LinearLayout>(R.id.guideHost)
        btn.setOnClickListener {
            if (host.visibility == View.VISIBLE) {
                host.visibility = View.GONE
                btn.text = "XEM HƯỚNG DẪN CÓ HÌNH MINH HỌA"
            } else {
                if (host.childCount == 0) { GuidePanel.build(this, host); guideSig = currentGuideSig() }
                host.visibility = View.VISIBLE
                btn.text = "THU GỌN HƯỚNG DẪN"
            }
        }
    }

    /** Dấu hiệu giao diện + bố cục hiện tại: hình minh họa chỉ dựng lại khi dấu hiệu này đổi. */
    private var guideSig = ""
    private fun currentGuideSig(): String = Prefs(this).scanLayoutJson + "|" + ThemeStore.raw(this) + "|" + Prefs(this).keyRowDp

    /** Quay lại từ màn tùy chỉnh: chỉ dựng lại hình minh họa NẾU giao diện / bố cục đã đổi (không dựng lại vô ích, không làm trang nhảy). */
    private fun refreshGuide() {
        val host = findViewById<LinearLayout>(R.id.guideHost) ?: return
        if (host.childCount == 0) return
        val sig = currentGuideSig()
        if (sig == guideSig) return
        findViewById<StableScrollView>(R.id.mainScroll).keepScroll {
            host.removeAllViews()
            if (host.visibility == View.VISIBLE) { GuidePanel.build(this, host); guideSig = sig }
        }
    }

    override fun onResume() {
        super.onResume()
        try { refreshGuide() } catch (_: Throwable) { }
        try { refreshLearnInfo() } catch (_: Throwable) { }
        // Dữ liệu "Created by" vừa đổi từ nơi khác (Xuất / Nhập): dựng lại bảng cho khớp thay vì giữ bản cũ.
        try {
            val p = prefs
            val host = findViewById<LinearLayout>(R.id.devHost)
            if (p != null && p.devUnlocked && host.childCount > 0 && host.tag != p.creditJson) {
                host.removeAllViews(); DevOptions.build(this, host, p)
            }
        } catch (_: Throwable) { }
        if (ready) {
            try { refreshState() } catch (e: Throwable) {
                showText("LỖI KHI CẬP NHẬT TRẠNG THÁI", Log.getStackTraceString(e), clearable = false)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (ready) try { saveSettings() } catch (_: Throwable) { }
    }

    private fun saveSettings() {
        val p = prefs ?: return
        p.debounceMs = num(R.id.etDebounce, 1200, 300, 10000)
        p.scanDelayMs = num(R.id.etScanDelay, 400, 0, 5000)
        p.vibrateMs = num(R.id.etVibrateMs, 150, 0, 2000)
        p.enterDelayMs = num(R.id.etEnterDelay, 60, 0, 1000)
        p.dimPercent = num(R.id.etDimPercent, 50, 5, 100)
        p.cameraHeightDp = num(R.id.etCamHeight, 228, 120, 420)
        p.idleOffSec = num(R.id.etIdleOff, 0, 0, 3600)
        p.sendEnter = sw(R.id.swEnter).isChecked
        p.autoStart = sw(R.id.swAutoStart).isChecked
        p.beep = sw(R.id.swBeep).isChecked
        p.vibrate = sw(R.id.swVibrate).isChecked
        p.keepScreenOn = sw(R.id.swKeepOn).isChecked
        p.dimScreen = sw(R.id.swDim).isChecked
    }

    private fun refreshState() {
        val cam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        // Android 14 cấm đọc Settings.Secure.ENABLED_INPUT_METHODS nên hỏi trực tiếp InputMethodManager.
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val selected: Boolean? = try {
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.contains(packageName) == true
        } catch (_: Throwable) { null }
        fun mark(ok: Boolean?) = when (ok) { true -> "✔"; false -> "✘"; null -> "?" }
        findViewById<TextView>(R.id.tvState).text =
            "${mark(cam)} Quyền camera\n${mark(enabled)} Bàn phím đã bật\n${mark(selected)} Đang dùng bàn phím này"
    }

    /** Màn hình lỗi dựng bằng code (không dùng file layout) để luôn hiển thị được. */
    private fun showText(title: String, body: String, clearable: Boolean) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 48, 32, 32) }
        box.addView(TextView(this).apply { text = title; textSize = 18f; setTypeface(null, Typeface.BOLD) })
        box.addView(TextView(this).apply {
            text = "SAO CHÉP NỘI DUNG LỖI"; textSize = 15f; setPadding(0, 32, 0, 32)
            setOnClickListener {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("loi", body))
            }
        })
        if (clearable) box.addView(TextView(this).apply {
            text = "XÓA LỖI VÀ MỞ LẠI ỨNG DỤNG"; textSize = 15f; setPadding(0, 16, 0, 32)
            setOnClickListener {
                getSharedPreferences("crash", Context.MODE_PRIVATE).edit().clear().commit()
                recreate()
            }
        })
        box.addView(TextView(this).apply { text = body; textSize = 11f; setTextIsSelectable(true) })
        setContentView(ScrollView(this).apply { addView(box) })
    }

    // ------------------------------------------------------------------ từ điển cá nhân và dữ liệu đã học
    private fun refreshLearnInfo() {
        val m = UserDataStore.get(this)
        findViewById<TextView>(R.id.tvLearnInfo).text =
            "Từ điển cá nhân: ${m.personalWords().size} từ. Đã học ${m.wordCount} từ và ${m.bigramCount} cặp từ. Dữ liệu chỉ nằm trên máy này."
    }

    /** Danh sách từ cá nhân (do bạn thêm hoặc đã gõ nhiều lần); chọn từ cần xóa. */
    private fun showPersonalDictionary() {
        val m = UserDataStore.get(this)
        val words = m.personalWords().sorted()
        if (words.isEmpty()) {
            Toast.makeText(this, "Từ điển cá nhân đang trống. Chạm vào ô chữ trong dấu ngoặc kép trên thanh gợi ý để thêm từ.", Toast.LENGTH_LONG).show()
            return
        }
        val checked = BooleanArray(words.size)
        android.app.AlertDialog.Builder(this)
            .setTitle("Từ điển cá nhân (${words.size} từ)")
            .setMultiChoiceItems(words.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Xóa các từ đã chọn") { _, _ ->
                var n = 0
                words.forEachIndexed { i, w -> if (checked[i]) { m.remove(w); n++ } }
                UserDataStore.saveNow()
                refreshLearnInfo()
                Toast.makeText(this, "Đã xóa $n từ.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun confirmClearLearned() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Xóa toàn bộ dữ liệu đã học?")
            .setMessage("Xóa từ điển cá nhân, thói quen dùng từ và danh sách từ đã hoàn tác tự sửa. Không thể khôi phục.")
            .setPositiveButton("Xóa") { _, _ ->
                UserDataStore.deleteAll(this)
                refreshLearnInfo()
                Toast.makeText(this, "Đã xóa dữ liệu đã học.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }
}
