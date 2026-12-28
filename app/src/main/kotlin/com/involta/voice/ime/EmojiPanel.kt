package com.involta.voice.ime

import com.involta.voice.R
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.involta.voice.keys.EmojiGroup

/**
 * Панель эмодзи: сетка с прокруткой, внизу — возврат к буквам, вкладки (недавние и группы) и ⌫.
 * В альбомной (сборка 265) вместо сетки — лента с горизонтальной прокруткой ([EmojiStripView]):
 * все разделы подряд, вкладка перематывает к разделу и подсвечивается по прокрутке.
 */
@SuppressLint("ViewConstructor")
class EmojiPanel(
    context: Context,
    private val palette: Palette,
    private val groups: List<EmojiGroup>,
    private val recents: () -> List<String>,
    lettersLabel: String,
    private val onPick: (String) -> Unit,
    onErase: () -> Unit,
    onBack: () -> Unit,
) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val grid = GridView(context)
    private val tabs = LinearLayout(context)
    private var items: List<String> = emptyList()
    private var selected = -1 // -1 — недавние
    /** Альбомная: лента; разделы ленты — вкладки ([tabOf]): -1 — недавние (если они есть), дальше группы. */
    private val landscape = com.involta.voice.keys.LandscapeMetrics.landscape(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
    private val stripTabs: List<Int> = (if (recents().isNotEmpty()) listOf(-1) else emptyList()) + groups.indices
    private var strip: EmojiStripView? = null

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                textSize = 26f
                gravity = Gravity.CENTER
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt())
            }
            tv.text = items[position]
            return tv
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(palette.backdrop)
        grid.numColumns = GridView.AUTO_FIT
        grid.columnWidth = (46 * dp).toInt()
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, pos, _ ->
            Haptics.tick(context)
            onPick(items[pos])
        }
        if (landscape) {
            val sections = stripTabs.map { t -> if (t < 0) context.getString(R.string.emoji_recent) to recents() else groupTitle(groups[t]) to groups[t].items }
            val v = EmojiStripView(context, palette, sections, onPick = { onPick(it) }, onSection = { highlight(stripTabs[it]) })
            strip = v
            addView(v, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        } else addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val barH = (48 * dp).toInt()
        // ABC и ⌫ — подальше от краёв: там системные кнопки Android (˅ и переключатель клавиатур).
        val bar0 = com.involta.voice.keys.EmojiBar
        bar.addView(panelButton(context, palette, lettersLabel, onBack), LayoutParams(LayoutParams.WRAP_CONTENT, barH - (8 * dp).toInt()).apply {
            leftMargin = (bar0.ABC_LEFT_MARGIN_DP * dp).toInt()
        })
        val scroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        tabs.orientation = HORIZONTAL
        scroll.addView(tabs)
        bar.addView(scroll, LayoutParams(0, barH, 1f))
        bar.addView(EraseButton(context, palette, onErase), LayoutParams((bar0.ERASE_WIDTH_DP * dp).toInt(), barH).apply {
            rightMargin = (bar0.ERASE_RIGHT_MARGIN_DP * dp).toInt()
        })
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, barH))

        addTab("🕘", -1)
        groups.forEachIndexed { i, g -> addTab(g.icon, i) }
        // Открывается на смайликах, а не на недавних: они — по вкладке 🕘 (в ленте альбомной — слева).
        show(0)
    }

    private fun addTab(icon: String, index: Int) {
        tabs.addView(TextView(context).apply {
            text = icon
            textSize = 20f
            gravity = Gravity.CENTER
            tag = index
            setOnClickListener { Haptics.tick(context); show(index) }
        }, LayoutParams((44 * dp).toInt(), (40 * dp).toInt()))
    }

    private fun show(index: Int) {
        strip?.let { s ->
            // Альбомная: перемотать ленту к разделу (пустых «Недавних» в ленте нет — к началу).
            s.scrollToSection(stripTabs.indexOf(index).coerceAtLeast(0))
            return
        }
        items = if (index < 0) recents() else groups.getOrNull(index)?.items.orEmpty()
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
        highlight(index)
    }

    /** Подсветка вкладки [index]. */
    private fun highlight(index: Int) {
        selected = index
        for (i in 0 until tabs.childCount) {
            val tab = tabs.getChildAt(i)
            tab.background = if (tab.tag == index) GradientDrawable().apply {
                cornerRadius = 20 * dp
                setColor(palette.key)
            } else null
        }
    }

    companion object {
        /** Оставить эмодзи, которые шрифт телефона умеет рисовать (новые версии Unicode — нет). */
        fun drawable(groups: List<EmojiGroup>): List<EmojiGroup> {
            val paint = Paint()
            return groups.map { g -> g.copy(items = g.items.filter { paint.hasGlyph(it) }) }.filter { it.items.isNotEmpty() }
        }
    }
}

/** Название группы эмодзи из ресурсов (ключ — имя группы Unicode); неизвестная — как в каталоге. */
private fun android.view.View.groupTitle(g: com.involta.voice.keys.EmojiGroup): String = when (g.key) {
    "Smileys & Emotion" -> context.getString(R.string.emoji_smileys)
    "People & Body" -> context.getString(R.string.emoji_people)
    "Animals & Nature" -> context.getString(R.string.emoji_nature)
    "Food & Drink" -> context.getString(R.string.emoji_food)
    "Travel & Places" -> context.getString(R.string.emoji_travel)
    "Activities" -> context.getString(R.string.emoji_activities)
    "Objects" -> context.getString(R.string.emoji_objects)
    "Symbols" -> context.getString(R.string.emoji_symbols)
    "Flags" -> context.getString(R.string.emoji_flags)
    else -> g.title
}
