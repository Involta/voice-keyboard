package com.involta.voice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Окно клавиатуры: серая панель со скруглёнными верхними углами (как у iPhone) — клавиши или
 * панель эмодзи той же высоты (строка подсказок нулевой высоты). Снизу — отступ под полосу
 * навигации, тем же цветом.
 */
@SuppressLint("ViewConstructor")
class KeyboardFrame(context: Context, val toolbar: ToolbarView, val pad: KeyPadView, inline: View? = null) : LinearLayout(context) {
    private val content = FrameLayout(context)
    private var panel: View? = null
    private val shape = android.graphics.drawable.GradientDrawable()

    init {
        orientation = VERTICAL
        background = shape
        // Полоса inline-подсказок автозаполнения (issue #10) — над клавишами; пустая не видна.
        inline?.let { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        addView(toolbar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(pad, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        pad.overlayHost = this
    }

    /** Верх клавиш в окне клавиатуры: строка долгого нажатия может подняться до верха окна. */
    fun padTop(): Float = (content.top + pad.top).toFloat()

    /** Строка долгого нажатия — поверх строки подсказок и клавиш, не обрезается границей клавиш. */
    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        super.dispatchDraw(canvas)
        if (pad.visibility != VISIBLE) return
        val save = canvas.save()
        canvas.translate((content.left + pad.left).toFloat(), padTop())
        pad.drawOverlay(canvas)
        canvas.restoreToCount(save)
    }

    fun setPalette(p: Palette) {
        shape.setColor(p.backdrop)
        toolbar.palette = p
        pad.palette = p
    }

    /** Показать панель вместо клавиш (null — клавиши). Высота — как у клавиш. */
    fun showPanel(view: View?, height: Int) {
        panel?.let { content.removeView(it) }
        panel = view
        if (view == null) {
            pad.visibility = VISIBLE
            return
        }
        pad.visibility = GONE
        content.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, height))
    }

    val panelShown: Boolean get() = panel != null

    /**
     * Подсказки: слово, которое поставит пробел, — на пробел (строки подсказок нет).
     */
    var suggestions: com.involta.voice.words.Suggestions? = null
        set(value) {
            field = value
            toolbar.suggestions = value
            pad.spaceWord = com.involta.voice.words.SuggestionRow.spaceWord(value)
        }

    /** Свежий скопированный текст (только строка подсказок). */
    var clip: String?
        get() = toolbar.clip
        set(value) { toolbar.clip = value }

    /** Исправление нейросети ✦: плашкой под клавишами. */
    var fix: com.involta.voice.fix.Fix? = null
        set(value) {
            field = value
            toolbar.fix = value
            pad.fixWord = value?.to
        }

    /** Окно отладки подсказок над строкой подсказок (окно клавиатуры выше на его высоту). */
    var debug: View? = null
        private set

    fun showDebug(view: View?) {
        debug?.let { removeView(it) }
        debug = view
        if (view == null) return
        val m = (8 * resources.displayMetrics.density).toInt()
        addView(view, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(m, m, m, 0) })
    }

    /**
     * Окно отладки — только в оставшемся над клавиатурой месте (сборка 320). Раньше оно росло по
     * содержимому до 42 % высоты экрана, и в альбомной сумма с клавиатурой выходила за окно: низ
     * клавиатуры (ряд пробела) обрезался, а клавиши сдвигались при наборе. Место — из высоты,
     * которую система дала окну клавиатуры, минус клавиши и отступы; без привязки к телефону.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        (debug as? DebugPanelView)?.let { d ->
            val w = (MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight).coerceAtLeast(0)
            val ws = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
            val us = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            toolbar.measure(ws, us)
            content.measure(ws, us)
            val keys = toolbar.measuredHeight + content.measuredHeight + paddingTop + paddingBottom
            val margin = (d.layoutParams as? MarginLayoutParams)?.let { it.topMargin + it.bottomMargin } ?: 0
            d.room = com.involta.voice.keys.DebugHeight.room(available(heightMeasureSpec), keys, margin)
            d.landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** Высота, которую система дала окну клавиатуры; не задана — экран без строки состояния и выреза. */
    private fun available(spec: Int): Int {
        if (MeasureSpec.getMode(spec) != MeasureSpec.UNSPECIFIED) return MeasureSpec.getSize(spec)
        val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            rootWindowInsets?.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())?.top ?: 0
        else 0
        return resources.displayMetrics.heightPixels - top
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val r = Landscape.of(resources, w)?.panelRadius ?: com.involta.voice.keys.KeyMetrics(w.toFloat()).panelRadius
        shape.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        applyInsets(insets)
        return insets
    }

    /**
     * Отступы под полосу навигации — сразу, не дожидаясь onApplyWindowInsets: после скрытия и
     * поворота экрана первый замер окна проходит раньше, чем приходят insets, и окно остаётся
     * высотой без отступа (issue #11). Свежие отступы в портрете — у currentWindowMetrics и
     * rootWindowInsets: после поворота root бывает старым (0), а currentWindowMetrics на первом
     * показе нового процесса иногда ещё не знает отступ; берётся больший, а если оба 0 — высота
     * полосы навигации из ресурсов системы. В альбомной полосу навигации система уже вырезает
     * из ширины окна, и боковые отступы из metrics лишние.
     */
    fun syncWindowInsets() {
        val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        var bottom = 0
        var got = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val m = runCatching {
                context.getSystemService(android.view.WindowManager::class.java)?.currentWindowMetrics?.windowInsets
            }.getOrNull()
            if (m != null) {
                bottom = m.getInsets(WindowInsets.Type.navigationBars()).bottom
                got = true
            }
        }
        if (!got) {
            val r = rootWindowInsets
            if (r != null) {
                bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) r.getInsets(WindowInsets.Type.navigationBars()).bottom
                    else @Suppress("DEPRECATION") r.systemWindowInsetBottom
                got = true
            }
        }
        if (!landscape && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val r = rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
            if (r > bottom) bottom = r
            if (bottom == 0) {
                val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
                if (id > 0) bottom = resources.getDimensionPixelSize(id)
            }
        }
        applyNav(0, 0, bottom)
    }

    private fun applyInsets(insets: WindowInsets) {
        // Окно клавиатуры доходит до низа экрана: всё — над полосой навигации. Вырез камеры не
        // учитывается: клавиатура — на всю ширину экрана. Сбоку отступ только под полосу
        // навигации с кнопками, если система поставила её сбоку (в альбомной).
        val nav = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            insets.getInsets(WindowInsets.Type.navigationBars())
        else null
        val bottom = nav?.bottom ?: @Suppress("DEPRECATION") insets.systemWindowInsetBottom
        applyNav(nav?.left ?: 0, nav?.right ?: 0, bottom)
    }

    private fun applyNav(left: Int, right: Int, bottom: Int) {
        if (paddingBottom != bottom || paddingLeft != left || paddingRight != right) setPadding(left, 0, right, bottom)
        pad.bottomInset = bottom.toFloat()
    }
}
