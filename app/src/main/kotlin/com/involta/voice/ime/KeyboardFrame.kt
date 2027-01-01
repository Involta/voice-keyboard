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
class KeyboardFrame(context: Context, val toolbar: ToolbarView, val pad: KeyPadView) : LinearLayout(context) {
    private val content = FrameLayout(context)
    private var panel: View? = null
    private val shape = android.graphics.drawable.GradientDrawable()

    init {
        orientation = VERTICAL
        background = shape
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
        // Окно клавиатуры доходит до низа экрана: всё — над полосой навигации. Вырез камеры не
        // учитывается: клавиатура — на всю ширину экрана. Сбоку отступ только под полосу
        // навигации с кнопками, если система поставила её сбоку (в альбомной).
        val nav = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            insets.getInsets(WindowInsets.Type.navigationBars())
        else null
        val portrait = Landscape.shortSideDp(resources) == null
        val bottom = if (portrait && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Переключатель клавиатур может выступать выше полосы навигации.
            // Отступы перекрываются, а часть из них родитель мог уже поглотить.
            val bars = WindowInsets.Type.systemBars() or WindowInsets.Type.mandatorySystemGestures()
            maxOf(insets.getInsets(bars).bottom, rootWindowInsets?.getInsets(bars)?.bottom ?: 0)
        } else nav?.bottom ?: @Suppress("DEPRECATION") insets.systemWindowInsetBottom
        val left = nav?.left ?: 0
        val right = nav?.right ?: 0
        if (paddingBottom != bottom || paddingLeft != left || paddingRight != right) {
            setPadding(left, 0, right, bottom)
            // После смены режима навигации IME иногда получает отступ уже после первого замера.
            // Запрос разметки внутри этого прохода может потеряться.
            if (portrait && measuredHeight > 0 && !isLaidOut) post { requestLayout() }
        }
        pad.bottomInset = bottom.toFloat()
        return insets
    }
}
