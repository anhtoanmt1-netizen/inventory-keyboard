package com.inventory.scannerkeyboard

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Bảng GÕ PHÍM: dựng các hàng phím, gõ chữ / ký hiệu, Telex tiếng Việt, Shift / CAPS, phím Xóa, Enter và phím Space
 * (vuốt ngang để dịch con trỏ), cùng nhận diện Việt - Anh theo từng từ và thanh gợi ý từ.
 *
 * Từ đang soạn do [CompositionManager] quản lý (chuỗi phím thô tách riêng khỏi chữ hiển thị); [LanguageDetector] quyết định
 * chuyển Telex hay giữ nguyên tiếng Anh; [SuggestionEngine] đưa gợi ý lên [SuggestionBar]. Hiệu ứng chạm, âm thanh, rung,
 * chiều cao và việc nhập từ khóa tìm kiếm Clipboard vẫn do service đảm nhiệm và được gọi lại qua [Host].
 */
class TypingController(
    private val svc: InputMethodService,
    private val prefs: Prefs,
    private val host: Host
) {
    /** Trạng thái và thao tác của service mà controller cần. */
    interface Host {
        fun inputConnection(): InputConnection?
        /** Gửi một phím hệ thống (Enter, Xóa, mũi tên trái / phải). */
        fun sendKey(code: Int)
        fun panelType(): LinearLayout
        fun styleKb(): PanelStyle
        fun spaceStyle(): SpaceStyle
        fun rowHeightPx(): Int
        // --- Đang nhập từ khóa tìm kiếm Clipboard bằng chính bàn phím này ---
        fun searching(): Boolean
        fun searchAppend(s: String)
        fun searchBackspace()
        fun endSearch()
        // --- Giao diện dùng chung ---
        fun updateHeightBar()
        fun pressEffect(v: View, sound: Boolean)
        fun bindRepeat(v: View, sound: Boolean, action: () -> Unit)
        fun touchDown(v: View, e: MotionEvent)
        fun touchUp(v: View)
        fun keyClick()
        fun keyHaptic()
        /** Bảng Gõ phím đang hiện (không phải đang nhập từ khóa tìm kiếm Clipboard). */
        fun typingVisible(): Boolean
    }

    private var layer = 0       // 0 chữ, 1 ký hiệu, 2 ký hiệu phụ
    private var shift = 0       // 0 thường, 1 hoa một lần, 2 CAPS LOCK
    private val letterKeys = ArrayList<Pair<TextView, Char>>()
    private var shiftKey: ImageView? = null
    private var spaceView: TextView? = null

    /** Các phím đang có trên bảng gõ, để áp font / màu chữ và hiệu ứng chạm. */
    val keyViews = ArrayList<View>()

    // --- Gõ tiếng Việt (Telex), nhận diện Việt - Anh và gợi ý từ ---
    private var vn = true                 // mặc định tiếng Việt mỗi khi bàn phím được tạo
    private var lastComposeAt = 0L
    @Volatile private var lexicon: Lexicon? = null
    @Volatile private var user: UserModel? = null     // từ điển cá nhân và thói quen (chỉ trên máy)
    private val detector = LanguageDetector { lexicon }
    private val autoCorrect = AutoCorrectEngine({ lexicon }, { user })
    private val engine = SuggestionEngine(detector, { user }, autoCorrect) { lexicon }
    private val undo = AutoCorrectUndo()
    private var learnPolicyOk = false      // ô nhập cho phép học (không phải mật khẩu / email / URL / số / không cá nhân hóa)
    private val tracker = ContextTracker(detector)
    private val comp = CompositionManager(detector)
    private var bar: SuggestionBar? = null
    private var arranged: List<Suggestion?> = listOf(null, null, null)
    private var passwordField = false      // ô mật khẩu: không soạn Telex, không gợi ý, không lưu gì
    private var noSuggestions = false      // ô nhập yêu cầu không gợi ý
    private val handler = Handler(Looper.getMainLooper())
    private val delayedRefresh = Runnable { refreshSuggestions() }

    init {
        LexiconLoader.loadAsync(svc.assets) { lex ->
            lexicon = lex
            handler.post { refreshSuggestions() }
        }
        UserDataStore.loadAsync(svc) { m ->
            user = m
            handler.post { refreshSuggestions() }
        }
    }

    private fun dp(v: Int) = (v * svc.resources.displayMetrics.density).toInt()

    /** Sang ô nhập khác hoặc bàn phím ẩn: bỏ từ đang gõ dở. */
    fun resetTelex() { comp.reset() }

    /** Bắt đầu một ô nhập mới: nhận biết ô mật khẩu và quên ngữ cảnh cũ. */
    fun onStartInput(info: EditorInfo?) {
        val t = info?.inputType ?: 0
        val cls = t and InputType.TYPE_MASK_CLASS
        val variation = t and InputType.TYPE_MASK_VARIATION
        passwordField = (cls == InputType.TYPE_CLASS_TEXT &&
            (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        noSuggestions = cls == InputType.TYPE_CLASS_TEXT && (t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        learnPolicyOk = LearningPolicy.allowed(t, info?.imeOptions ?: 0) && !passwordField
        undo.clear()
        comp.reset()
        tracker.reset()
        syncBar()
    }

    /** Người dùng chạm sang chỗ khác trong ô nhập → kết thúc từ đang gõ dở. */
    fun onSelectionChanged(newSelStart: Int, newSelEnd: Int, candidatesEnd: Int) {
        if (!comp.isEmpty && SystemClock.elapsedRealtime() - lastComposeAt > 150 &&
            (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        ) {
            comp.reset()
            host.inputConnection()?.finishComposingText()
        }
        if (comp.isEmpty) { tracker.markStale(); scheduleRefresh() }
    }

    /** Nền phía sau các phím + font / màu chữ của bảng Bàn phím. */
    fun applyText() {
        val styleKb = host.styleKb()
        val spaceStyle = host.spaceStyle()
        for (k in keyViews) if (k is TextView) {
            if (k === spaceView) SpaceRender.styleLabel(k, styleKb, spaceStyle, vn) else ThemeRender.styleText(k, styleKb)
        }
        bar?.style(styleKb)
    }

    /** Thao tác thật của từng loại phím trên bảng Gõ phím (bản xem trước không có phần này). */
    private val keyBinder = object : KeyBinder {
        override fun onChar(v: View, c: Char, letter: Boolean) { v.setOnClickListener { typeChar(c, letter) }; host.pressEffect(v, true) }
        override fun onLayer(v: View, target: Int) { v.setOnClickListener { layer = target; build() }; host.pressEffect(v, true) }
        override fun onShift(v: View) { v.setOnClickListener { toggleShift() }; host.pressEffect(v, true) }
        override fun onVn(v: View) { v.setOnClickListener { finishComposing(); vn = !vn; build() }; host.pressEffect(v, true) }
        override fun onSymbol(v: View, s: String) { v.setOnClickListener { type(s) }; host.pressEffect(v, true) }
        override fun onEnter(v: View) {
            v.setOnClickListener {
                if (host.searching()) host.endSearch() else {
                    undo.clear()
                    if (!comp.isEmpty) learnWord(comp.decision.display, false, comp.ctx)
                    finishComposing()
                    host.sendKey(KeyEvent.KEYCODE_ENTER)
                    tracker.markStale(); scheduleRefresh()
                }
            }
            host.pressEffect(v, true)
        }
        override fun onDelete(v: View) { host.bindRepeat(v, true) { handleDelete() } }
        override fun onSpace(v: View) { bindSpace(v) }
    }

    /** Dựng (hoặc dựng lại) các hàng phím theo bảng, ngôn ngữ và Shift hiện tại. */
    fun build() {
        ensureBar()
        val b = TypePanelBuilder(svc, host.styleKb(), host.spaceStyle(), host.rowHeightPx(), vn, layer, shift, keyBinder)
        b.build(host.panelType())
        keyViews.clear(); keyViews.addAll(b.keyViews)
        letterKeys.clear(); letterKeys.addAll(b.letterKeys)
        shiftKey = b.shiftKey
        spaceView = b.spaceView
        applyText()
        refreshShift()
        host.updateHeightBar()
    }

    private fun typeChar(c: Char, letter: Boolean) {
        val ch = if (letter && shift > 0) c.uppercaseChar() else c
        if (letter && !host.searching() && !passwordField && composeLetters()) telexKey(ch) else type(ch.toString())
        if (letter && shift == 1) { shift = 0; refreshShift() }
    }

    /**
     * Chữ cái có đi qua bộ soạn từ không. Chế độ Việt luôn có (cần cho Telex). Chế độ tiếng Anh (tắt nút VN) chỉ soạn khi
     * gợi ý hoặc tự sửa đang bật và ô nhập cho phép; nếu không thì gõ thẳng từng ký tự như trước (an toàn cho ứng dụng không hỗ trợ
     * vùng soạn, ví dụ ô dòng lệnh).
     */
    private fun composeLetters(): Boolean = vn || (!noSuggestions && (prefs.suggestEnabled || prefs.autoCorrect))

    private fun telexKey(ch: Char) {
        val ic = host.inputConnection() ?: return
        undo.clear()
        if (comp.isEmpty) {
            // Bắt đầu một từ mới: lấy ngữ cảnh câu (đọc ô nhập một lần mỗi từ, và chỉ khi vị trí con trỏ đã thay đổi)
            if (tracker.stale) tracker.setFromText(ic.getTextBeforeCursor(60, 0))
            comp.ctx = tracker.current()
            comp.auto = prefs.autoLang
            comp.telexEnabled = vn          // chế độ tiếng Anh: giữ nguyên chuỗi gõ, không áp Telex
        }
        val d = comp.push(ch)
        ic.setComposingText(d.display, 1)
        lastComposeAt = SystemClock.elapsedRealtime()
        refreshSuggestions()
    }

    /** Chèn văn bản thường (kết thúc từ Telex đang gõ dở trước). */
    private fun type(s: String) {
        if (host.searching()) { host.searchAppend(s); return }
        undo.clear()
        val ic = host.inputConnection()
        if (ic != null && !comp.isEmpty && isSeparator(s)) {
            // Chốt từ bằng dấu cách / dấu câu: học từ này và (nếu thật sự chắc chắn) tự sửa lỗi
            val dec = comp.decision
            val ctx = comp.ctx
            var corr: Correction? = null
            if (correctionAllowed()) {
                if (prefs.autoCorrect || prefs.autoAccent) {
                    corr = autoCorrect.evaluate(dec.display, dec, ctx, prefs.autoCorrect, prefs.autoAccent, comp.raw, vn)
                }
                if (corr == null && vn && prefs.autoTone) corr = autoCorrect.evaluateTone(dec.display, dec, ctx)
            }
            learnWord(corr?.corrected ?: dec.display, false, ctx)
            if (corr != null) {
                ic.commitText(corr.corrected + s, 1)      // thay vùng đang soạn bằng từ đã sửa cùng dấu phân cách
                comp.reset()
                tracker.append(corr.corrected + s)
                undo.remember(corr.original, corr.corrected, s)
                refreshSuggestions()
                return
            }
        }
        finishComposing()
        host.inputConnection()?.commitText(s, 1)
        tracker.append(s)
        // Chữ cái gõ trực tiếp (chế độ tiếng Anh) không cần tính gợi ý từng ký tự; dấu cách và dấu câu thì dự đoán từ kế tiếp
        if (s.isNotEmpty() && !s[0].isLetterOrDigit()) refreshSuggestions() else showSuggestions(emptyList())
    }

    /** Chốt từ đang gõ dở (giữ nguyên chữ đã hiện). */
    fun finishComposing() {
        if (!comp.isEmpty) {
            val word = comp.decision.display
            comp.reset()
            host.inputConnection()?.finishComposingText()
            tracker.append(word)
        }
    }

    /** Xóa: nếu đang gõ dở một từ Telex thì bỏ phím cuối của từ đó, ngược lại xóa ký tự như bình thường. */
    fun handleDelete() {
        if (host.searching()) { host.searchBackspace(); return }
        if (!comp.isEmpty) {
            comp.backspace()
            host.inputConnection()?.setComposingText(comp.decision.display, 1)
            lastComposeAt = SystemClock.elapsedRealtime()
            refreshSuggestions()
        } else {
            if (tryUndoCorrection()) return
            host.sendKey(KeyEvent.KEYCODE_DEL)
            tracker.markStale()
            scheduleRefresh()
        }
    }

    // =====================================================================
    //  TỰ SỬA LỖI, HỌC THÓI QUEN, TỪ ĐIỂN CÁ NHÂN
    // =====================================================================
    private fun isSeparator(s: String): Boolean =
        s.length == 1 && (s[0].isWhitespace() || ".,;:!?)".indexOf(s[0]) >= 0)

    private fun correctionAllowed(): Boolean =
        !passwordField && !noSuggestions && lexicon != null && (prefs.autoCorrect || prefs.autoAccent || prefs.autoTone)

    /** Ghi nhận một từ vừa được chốt (kèm hai từ đứng trước để học cặp từ). Không học nếu ô nhập không cho phép hoặc người dùng tắt. */
    private fun learnWord(word: String, strong: Boolean, ctx: TextCtx) {
        if (!learnPolicyOk || !prefs.learnHabits) return
        val m = user ?: return
        val w = word.lowercase()
        val prev1 = if (ctx.start) "<s>" else ctx.prev.lastOrNull()
        val prev2 = if (!ctx.start && ctx.prev.size >= 2) ctx.prev[ctx.prev.size - 2] else null
        m.learn(w, prev1, prev2, strong, autoCorrect.inLexicon(w))
        UserDataStore.scheduleSave()
    }

    /**
     * Xóa lùi ngay sau một lần tự sửa: khôi phục đúng chữ người dùng đã gõ (giữ nguyên dấu cách / dấu câu, không nhảy con trỏ)
     * và ghi nhớ để từ đó không bị tự sửa nữa. Chỉ làm khi chữ trước con trỏ đúng là "từ đã sửa + dấu phân cách".
     */
    private fun tryUndoCorrection(): Boolean {
        val rec = undo.pending ?: return false
        val ic = host.inputConnection()
        if (ic == null) { undo.clear(); return false }
        val n = undo.deleteCount()
        if (!undo.canUndo(ic.getTextBeforeCursor(n, 0))) { undo.clear(); return false }
        val restore = undo.restoreText()
        ic.beginBatchEdit()
        ic.deleteSurroundingText(n, 0)
        ic.commitText(restore, 1)
        ic.endBatchEdit()
        undo.clear()
        val m = user
        if (m != null) {
            val w = rec.original.lowercase()
            m.reject(w)                                              // không bao giờ tự sửa từ này nữa
            if (learnPolicyOk && prefs.learnHabits) m.learn(w, null, null, true, autoCorrect.inLexicon(w))
            UserDataStore.scheduleSave()
        }
        tracker.markStale()
        scheduleRefresh()
        return true
    }

    /** Ghi dữ liệu đã học ra file ngay (gọi khi bàn phím ẩn). */
    fun flushUserData() { UserDataStore.saveNow() }

    // =====================================================================
    //  THANH GỢI Ý
    // =====================================================================
    /** Tạo thanh gợi ý (nếu chưa có hoặc khung nhìn bàn phím đã được tạo lại) ngay phía trên bảng Gõ phím. */
    private fun ensureBar() {
        val panel = host.panelType()
        val parent = panel.parent as? ViewGroup ?: return
        val cur = bar
        if (cur != null && cur.view.parent === parent) return
        if (cur != null) (cur.view.parent as? ViewGroup)?.removeView(cur.view)
        val nb = SuggestionBar(svc) { pickSuggestion(it) }
        parent.addView(
            nb.view, parent.indexOfChild(panel),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
        )
        bar = nb
        syncBar()
    }

    private fun suggestionsOn(): Boolean =
        prefs.suggestEnabled && !passwordField && !noSuggestions && host.typingVisible()

    /** Ẩn / hiện thanh gợi ý theo bảng đang dùng và cài đặt; gọi khi đổi bảng, vào / thoát tìm kiếm, đổi cài đặt. */
    fun syncBar() {
        val b = bar ?: return
        val on = suggestionsOn()
        b.setVisible(on)
        if (on) refreshSuggestions() else b.show(emptyList())
    }

    private fun scheduleRefresh() {
        handler.removeCallbacks(delayedRefresh)
        handler.postDelayed(delayedRefresh, 120L)
    }

    private fun showSuggestions(list: List<Suggestion>) {
        arranged = SuggestionEngine.arrange(list)
        bar?.show(arranged.map { it?.label ?: "" })
    }

    /** Tính lại gợi ý: đang soạn từ thì hoàn thiện từ / biến thể dấu, đang ở ranh giới giữa hai từ thì dự đoán từ kế tiếp. */
    private fun refreshSuggestions() {
        if (bar == null) return
        if (!suggestionsOn() || lexicon == null) { showSuggestions(emptyList()); return }
        if (!comp.isEmpty) {
            showSuggestions(engine.forComposing(comp.raw, comp.decision, comp.ctx, 3, vn))
            return
        }
        val ic = host.inputConnection()
        if (tracker.stale && ic != null) tracker.setFromText(ic.getTextBeforeCursor(60, 0))
        if (!tracker.atWordBoundary()) { showSuggestions(emptyList()); return }
        val ctx = tracker.current()
        var list = engine.forNext(ctx, 3, vn)
        val r = retroSuggestion(ctx)
        if (r != null) list = listOf(r) + list.filter { it.text != r.text }.take(2)
        showSuggestions(list)
    }

    /** Ngữ cảnh đứng TRƯỚC từ cuối cùng của [ctx] (để xét từ đó có sai dấu thanh so với ngữ cảnh không). */
    private fun contextBeforeLast(ctx: TextCtx): TextCtx {
        val before = ctx.prev.dropLast(1)
        return TextCtx(before, if (before.isEmpty()) Lang.UNKNOWN else detector.classify(before.last()), before.isEmpty())
    }

    /** Từ vừa gõ xong (đã có dấu cách sau) có vẻ sai dấu thanh so với ngữ cảnh: đề xuất từ thay thế ở ô bên trái. */
    private fun retroSuggestion(ctx: TextCtx): Suggestion? {
        if (!vn || ctx.start || ctx.prev.isEmpty()) return null
        return engine.retro(contextBeforeLast(ctx), ctx.prev.last(), false)
    }

    /** Thay từ vừa gõ (ngay trước dấu cách) bằng từ đã sửa dấu; chỉ làm khi đúng là một từ liền, không dính dấu câu. */
    private fun applyRetro(s: Suggestion) {
        val ic = host.inputConnection() ?: return
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        val trimmed = before.trimEnd()
        if (trimmed.isEmpty() || trimmed.length == before.length) return          // phải có khoảng trắng sau từ
        val tok = trimmed.substring(trimmed.indexOfLast { it.isWhitespace() } + 1)
        if (tok.isEmpty() || tok.any { !it.isLetter() }) return                    // có dấu câu / số dính liền: không thay
        val tail = before.substring(trimmed.length)
        undo.clear()
        val ctxBefore = contextBeforeLast(tracker.current())
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tok.length + tail.length, 0)
        ic.commitText(SuggestionEngine.applyCase(tok, s.text) + tail, 1)
        ic.endBatchEdit()
        learnWord(s.text, true, ctxBefore)
        tracker.markStale()
        host.keyHaptic()
        scheduleRefresh()
    }

    /**
     * Chọn một gợi ý: thay chữ đang soạn (hoặc chèn tại con trỏ) bằng từ được chọn rồi thêm một dấu cách,
     * trừ khi ký tự ngay sau con trỏ đã là khoảng trắng / dấu câu (con trỏ giữa câu) để không nhân đôi khoảng trắng.
     */
    private fun pickSuggestion(slot: Int) {
        val s = arranged.getOrNull(slot) ?: return
        if (s.kind == SugKind.RETRO) { applyRetro(s); return }
        val ic = host.inputConnection() ?: return
        undo.clear()
        // Ngữ cảnh của từ này (trước khi nó được chèn) để học cặp từ
        val ctx = if (!comp.isEmpty) comp.ctx else {
            if (tracker.stale) tracker.setFromText(ic.getTextBeforeCursor(60, 0))
            tracker.current()
        }
        val after = ic.getTextAfterCursor(1, 0)?.toString().orEmpty()
        val addSpace = after.isEmpty() || !(after[0].isWhitespace() || ".,;:!?)".indexOf(after[0]) >= 0)
        val text = s.text + if (addSpace) " " else ""
        ic.commitText(text, 1)            // thay thế vùng đang soạn nếu có
        comp.reset()
        tracker.append(text)
        if (s.kind == SugKind.LITERAL) {
            // "Giữ nguyên": người dùng chủ động xác nhận từ này là đúng, thêm vào từ điển cá nhân
            val m = user
            if (learnPolicyOk && m != null) {
                val w = s.text.lowercase()
                m.addExplicit(w, autoCorrect.inLexicon(w))
                UserDataStore.scheduleSave()
            }
        } else {
            learnWord(s.text, true, ctx)
        }
        host.keyHaptic()
        refreshSuggestions()
    }

    private fun toggleShift() {
        shift = when (shift) { 0 -> 1; 1 -> 2; else -> 0 }
        refreshShift()
    }

    /** Dịch con trỏ sang trái / phải một ký tự (kết thúc chữ Telex đang gõ dở trước). */
    private fun moveCursor(dir: Int) {
        finishComposing()
        host.sendKey(if (dir > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
        if (host.spaceStyle().swipeHaptic) host.keyHaptic()
    }

    private fun bindSpace(v: View) {
        val slop = ViewConfiguration.get(svc).scaledTouchSlop
        var downX = 0f
        var lastX = 0f
        var swiping = false
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    lastX = e.x
                    swiping = false
                    host.keyClick()
                    host.keyHaptic()
                    view.isPressed = true
                    view.drawableHotspotChanged(e.x, e.y)
                    host.touchDown(view, e)
                }
                MotionEvent.ACTION_MOVE -> {
                    val sp = host.spaceStyle()
                    if (sp.swipe && !host.searching()) {
                        if (!swiping && abs(e.x - downX) > slop * 1.5f) { swiping = true; lastX = downX }
                        if (swiping) {
                            val step = dp(sp.swipeStep.coerceIn(6, 40)).toFloat()
                            while (e.x - lastX >= step) { moveCursor(1); lastX += step }
                            while (lastX - e.x >= step) { moveCursor(-1); lastX -= step }
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    host.touchUp(view)
                    val inside = e.x >= 0f && e.x <= view.width && e.y >= 0f && e.y <= view.height
                    if (!swiping && inside) type(" ")
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    host.touchUp(view)
                }
            }
            true
        }
    }

    private fun refreshShift() {
        letterKeys.forEach { (tv, c) -> tv.text = if (shift > 0) c.uppercaseChar().toString() else c.toString() }
        shiftKey?.apply {
            setImageResource(if (shift == 2) R.drawable.ic_shift_lock else R.drawable.ic_shift)
            isSelected = shift > 0
        }
    }
}
