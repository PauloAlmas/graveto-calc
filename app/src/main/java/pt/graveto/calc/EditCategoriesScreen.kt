package pt.graveto.calc

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView

/**
 * EditCategoriesScreen - the category editor and the standardized sheets.
 *
 * Editor trigger: LONG PRESS on the bar actions (Pencil / grid / +). Bottom
 * sheet with a 4-column grid (code-drawn icon + name), green "+" cell
 * and the palette bar (Monochrome / Pastel / Vibrant) that re-tints ALL
 * colours (with confirmation). Reorder = RecyclerView + ItemTouchHelper: holding
 * lifts the cell, dragging reorders, on RELEASE the order is saved to the database.
 * A simple tap on a cell opens the edit sheet (name, colour, icon).
 *
 * All sheets use the Ui.kt visual system (same handle, title, buttons).
 */

internal fun MainActivity.openCategoryEditor() {
    if (editorSheet != null) return
    val h = uiSheetHeight(0.60f)
    val s = uiSheetShell(t(R.string.ui_004)) { closeCategoryEditor() }
    val panel = s.panel

    panel.addView(TextView(this).apply {
        text = t(R.string.editor_hint); textSize = 12f; setTextColor(UI_TEXT_FAINT)
        gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), dp(6))
    }, LinearLayout.LayoutParams(MP, WC))

    val gridHolder = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), dp(16))
    }
    panel.addView(ScrollView(this).apply { addView(gridHolder, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))

    // Palette bar at the bottom (scrolls horizontally if it does not fit)
    val palBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(14))
    }
    PALETTES.forEach { (label, palette) ->
        palBar.addView(TextView(this).apply {
            text = label; textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = uiRounded(UI_SURFACE_HI, 18)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            addTapRipple()
            setOnClickListener {
                if (haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                // Declared broad effect: re-tints ALL categories - only after confirming.
                uiConfirm(t(R.string.palette_title, label), t(R.string.palette_confirm, label),
                    t(R.string.ui_008), false) {
                    applyPalette(palette); fillEditorGrid(gridHolder)
                }
            }
        }, LinearLayout.LayoutParams(WC, WC).apply { setMargins(dp(4), 0, dp(4), 0) })
    }
    panel.addView(HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(palBar, LinearLayout.LayoutParams(WC, WC))
    }, LinearLayout.LayoutParams(MP, WC))

    uiSheetPresent(s, h, true, asEditor = true)
    editorGridBox = gridHolder
    fillEditorGrid(gridHolder)
}

/** (Re)builds the 4-column grid: categories + green "+" cell.
 * Native RecyclerView + ItemTouchHelper; the order persists to the database on release. */
internal fun MainActivity.fillEditorGrid(gridHolder: LinearLayout) {
    gridHolder.removeAllViews()
    val cellW = (contentBox.width - dp(24)) / 4
    val adapter = CatGridAdapter(this, cellW, gridHolder)
    val rv = RecyclerView(this).apply {
        layoutManager = GridLayoutManager(this@fillEditorGrid, 4)
        isNestedScrollingEnabled = false   // lives inside a ScrollView: expands fully
        overScrollMode = View.OVER_SCROLL_NEVER
        this.adapter = adapter
    }
    val dirs = ItemTouchHelper.UP or ItemTouchHelper.DOWN or
        ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
    ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(dirs, 0) {
        override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
            // The green "+" cell (last position) neither drags nor is a target.
            if (viewHolder.bindingAdapterPosition >= categories.size) return 0
            return makeMovementFlags(dirs, 0)
        }
        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from < 0 || to < 0 || from >= categories.size || to >= categories.size) return false
            java.util.Collections.swap(categories, from, to)   // in-memory list
            adapter.notifyItemMoved(from, to)
            return true
        }
        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            saveCategories()         // saves the new order to the database ON RELEASE (already groups subs under the parent)
            refreshActionBar()
            recyclerView.post { adapter.notifyDataSetChanged() }   // the list was regrouped
        }
        override fun isLongPressDragEnabled() = true   // native long press starts the drag
    }).attachToRecyclerView(rv)
    gridHolder.addView(rv, LinearLayout.LayoutParams(MP, WC))
}

/** Adapter of the editor grid: N categories + green "+" cell at the end. */
private class CatGridAdapter(
    private val act: MainActivity,
    private val cellW: Int,
    private val gridHolder: LinearLayout
) : RecyclerView.Adapter<CatGridAdapter.VH>() {

    internal class VH(val cell: LinearLayout) : RecyclerView.ViewHolder(cell)

    override fun getItemCount(): Int = act.categories.size + 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val cell = LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, act.dp(8), 0, act.dp(8))
            layoutParams = RecyclerView.LayoutParams(cellW, RecyclerView.LayoutParams.WRAP_CONTENT)
        }
        return VH(cell)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val ctx = holder.cell.context
        holder.cell.removeAllViews()
        val cat = act.categories.getOrNull(position)
        if (cat != null) {
            val isSub = cat.parent != null                 // subcategory: smaller ball and "-> name"
            val d = if (isSub) 42 else 52
            holder.cell.addView(CatGlyphView(ctx).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cat.cor) }
                icon = cat.icon
                glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
                if (isSub) alpha = 0.9f
            }, LinearLayout.LayoutParams(act.dp(d), act.dp(d)).apply { topMargin = if (isSub) act.dp(5) else 0 })
            holder.cell.addView(TextView(ctx).apply {
                text = (if (isSub) "↳ " else "") + cat.nome; textSize = 11f; setTextColor(0xB3FFFFFF.toInt())
                gravity = Gravity.CENTER; setSingleLine(); maxWidth = cellW - act.dp(6)
                setPadding(0, act.dp(4), 0, 0)
            })
            // Simple tap = edit sheet; long press = drag (ItemTouchHelper).
            holder.cell.setOnClickListener {
                if (act.haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                val idx = holder.bindingAdapterPosition
                if (idx in act.categories.indices) act.showEditCategoryDialog(idx, gridHolder)
            }
        } else {
            // Green "+" cell = create category.
            holder.cell.addView(CatGlyphView(ctx).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(UI_OK) }
                icon = R.drawable.ic_cat_plus
                glyphColor = Color.WHITE; glyphScale = 0.6f
            }, LinearLayout.LayoutParams(act.dp(52), act.dp(52)))
            holder.cell.addView(TextView(ctx).apply {
                text = act.t(R.string.ui_005); textSize = 11f; setTextColor(0xB3FFFFFF.toInt())
                gravity = Gravity.CENTER; setPadding(0, act.dp(4), 0, 0)
            })
            holder.cell.setOnClickListener { act.openNewCategorySheet() }
        }
    }
}

/** Standardized BOTTOM sheet (60% of the content area): handle, centered title,
 * ScrollView body, rises from the bottom and expands above the keyboard. Uses sheet/scrim:
 * one sheet at a time; closeSheet()/background/back close it. */
internal fun MainActivity.dialogSheet(title: String, buildBody: (LinearLayout) -> Unit) {
    if (sheet != null) return
    val h = uiSheetHeight(0.60f)
    val s = uiSheetShell(title) { closeSheet() }
    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), dp(16))
    }
    buildBody(wrap)
    s.panel.addView(ScrollView(this).apply { addView(wrap, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))
    uiSheetPresent(s, h, true)
}

/**
 * Common category form (New / Edit): live preview + name, "Belongs to" (makes it a
 * SUBCATEGORY of a main one), colours (palettes + HSV picker), icons BY THEME (Finance,
 * Transport, Shopping, Food, Home, Health, Leisure, Other) and fixed buttons at the bottom. The LAST child
 * of the panel is the [Cancel][Save] row. [onSave] receives (trimmed name, icon, colour, parent) and does the
 * validation/saving. [onDelete] (only when editing) shows "Delete category".
 */
private fun MainActivity.categoryForm(
    title: String, initialName: String, initialIcon: Int, initialCor: Int, initialParent: String?,
    editingName: String?, onDelete: (() -> Unit)?,
    onSave: (String, Int, Int, String?) -> Unit
) {
    if (sheet != null) return
    var newIcon = initialIcon
    var newCor = initialCor
    var newParent = initialParent
    val h = uiSheetHeight(0.76f)   // 76%: cabe o «Pertence a», o seletor HSV aberto e os temas
    val s = uiSheetShell(title) { closeSheet() }
    val panel = s.panel

    // Preview + name
    val previewBg = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(newCor) }
    val preview = CatGlyphView(this).apply {
        background = previewBg
        icon = newIcon
        glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
    }
    val nameInput = uiInput(t(R.string.ui_011)).apply {
        setText(initialName); setSelectAllOnFocus(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
    }
    val nameRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    nameRow.addView(preview, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) })
    nameRow.addView(nameInput, LinearLayout.LayoutParams(0, dp(48), 1f))
    panel.addView(nameRow, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), 0, dp(20), dp(4)) })

    // ---- "Belongs to": only appears if there is another main category and this one has no subcategories (1 level)
    val candidates = topLevelCats(categories).filter { it.nome != editingName }
    val canHaveParent = candidates.isNotEmpty() && (editingName == null || childrenOf(categories, editingName).isEmpty())
    if (canHaveParent) {
        val chips = ArrayList<Pair<String?, TextView>>()
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun paintChips() {
            chips.forEach { (value, tv) -> tv.background = uiRounded(if (value == newParent) UI_ACCENT else UI_SURFACE_HI, 14) }
        }
        fun addChip(label: String, value: String?) {
            val tv = TextView(this).apply {
                text = label; textSize = 13f; setTextColor(Color.WHITE)
                setPadding(dp(12), dp(6), dp(12), dp(6)); setSingleLine()
                setOnClickListener { newParent = value; paintChips() }
            }
            chips.add(value to tv)
            chipRow.addView(tv, LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dp(6) })
        }
        addChip(t(R.string.cat_parent_none), null)
        candidates.forEach { addChip(it.nome, it.nome) }
        paintChips()
        panel.addView(TextView(this).apply {
            text = t(R.string.cat_parent_label); textSize = 12f; setTextColor(UI_TEXT_FAINT)
        }, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(22), dp(6), dp(20), 0) })
        panel.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow, LinearLayout.LayoutParams(WC, WC))
        }, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), dp(4), dp(20), 0) })
    }

    // ---- Colour: palettes (swatches) + HSV picker ("rainbow"). The white ring marks the chosen one.
    val corViews = ArrayList<View>()
    val hsv = FloatArray(3)
    Color.colorToHSV(newCor, hsv)
    val hueColors = intArrayOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(),
        0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF0000.toInt())
    val satTrack = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.WHITE, Color.RED))
        .apply { cornerRadius = dp(5).toFloat(); setSize(1, dp(10)) }
    val valTrack = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.BLACK, Color.RED))
        .apply { cornerRadius = dp(5).toFloat(); setSize(1, dp(10)) }
    val hueTrack = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, hueColors)
        .apply { cornerRadius = dp(5).toFloat(); setSize(1, dp(10)) }
    val customPanel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; visibility = View.GONE
        setPadding(dp(20), dp(6), dp(20), dp(2))
    }
    fun refreshTracks() {
        satTrack.setColors(intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])), Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2]))))
        valTrack.setColors(intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f))))
        satTrack.invalidateSelf(); valTrack.invalidateSelf()
    }
    fun applyHsv() {
        newCor = Color.HSVToColor(hsv)
        previewBg.setColor(newCor)
        corViews.forEach { v -> (v.background as GradientDrawable).setStroke(0, Color.TRANSPARENT) }
        refreshTracks()
    }
    fun slider(label: String, maxValue: Int, startValue: Int, track: GradientDrawable, onChange: (Int) -> Unit): SeekBar {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply { text = label; textSize = 13f; setTextColor(UI_TEXT_DIM) },
            LinearLayout.LayoutParams(dp(24), WC))
        val sb = SeekBar(this).apply {
            max = maxValue; progress = startValue
            progressDrawable = track
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) onChange(p) }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        row.addView(sb, LinearLayout.LayoutParams(0, dp(32), 1f))
        customPanel.addView(row, LinearLayout.LayoutParams(MP, WC))
        return sb
    }
    val hueBar = slider("H", 359, hsv[0].toInt().coerceIn(0, 359), hueTrack) { p -> hsv[0] = p.toFloat(); applyHsv() }
    val satBar = slider("S", 100, (hsv[1] * 100).toInt(), satTrack) { p -> hsv[1] = p / 100f; applyHsv() }
    val valBar = slider("V", 100, (hsv[2] * 100).toInt(), valTrack) { p -> hsv[2] = p / 100f; applyHsv() }
    refreshTracks()

    val corRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, dp(4))
    }
    // Custom colour: the rainbow ball (1st) opens/closes the H/S/V sliders
    val rainbow = View(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.SWEEP_GRADIENT
            setColors(hueColors)
        }
        contentDescription = t(R.string.custom_color)
        setOnClickListener {
            customPanel.visibility = if (customPanel.visibility == View.GONE) View.VISIBLE else View.GONE
        }
    }
    corRow.addView(rainbow, LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(3), 0, dp(9), 0) })
    (PALETTE_VIBRANT + PALETTE_PASTEL + PALETTE_MONOCHROME).distinct().forEach { cor ->
        val sw = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(cor)
                if (cor == newCor) setStroke(dp(2), Color.WHITE)
            }
            setOnClickListener {
                newCor = cor
                previewBg.setColor(cor)
                corViews.forEach { v -> (v.background as GradientDrawable).setStroke(0, Color.TRANSPARENT) }
                (it.background as GradientDrawable).setStroke(dp(2), Color.WHITE)
                // syncs the sliders with the chosen colour (fromUser=false: does not fire the listener)
                Color.colorToHSV(cor, hsv)
                hueBar.progress = hsv[0].toInt().coerceIn(0, 359)
                satBar.progress = (hsv[1] * 100).toInt()
                valBar.progress = (hsv[2] * 100).toInt()
                refreshTracks()
            }
        }
        corViews.add(sw)
        corRow.addView(sw, LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(3), 0, dp(3), 0) })
    }
    panel.addView(HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(corRow, LinearLayout.LayoutParams(WC, WC))   // WC: with MATCH_PARENT the palette would be clipped
    }, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), dp(2), dp(20), 0) })
    panel.addView(customPanel, LinearLayout.LayoutParams(MP, WC))

    // ---- Icons BY THEME: theme chips + grid of the chosen theme only (code-drawn vector, no images)
    val themes = iconThemes()
    var themeIdx = themeIndexOf(initialIcon)
    val themeChips = ArrayList<TextView>()
    val iconGrid = GridLayout(this).apply { columnCount = 5; setPadding(0, dp(8), 0, dp(8)) }
    val iconViews = ArrayList<CatGlyphView>()
    fun fillIcons() {
        iconGrid.removeAllViews(); iconViews.clear()
        themes[themeIdx].icons.forEach { ic ->
            val tile = CatGlyphView(this).apply {
                icon = ic
                glyphColor = 0xFFE8E8EC.toInt(); glyphScale = 0.56f
                background = GradientDrawable().apply {
                    setColor(UI_SURFACE); cornerRadius = dp(12).toFloat()
                    if (ic == newIcon) setStroke(dp(2), UI_ACCENT)
                }
                setOnClickListener {
                    newIcon = ic
                    preview.icon = ic
                    iconViews.forEach { v -> (v.background as GradientDrawable).setStroke(0, Color.TRANSPARENT) }
                    (it.background as GradientDrawable).setStroke(dp(2), UI_ACCENT)
                }
            }
            iconViews.add(tile)
            iconGrid.addView(tile, GridLayout.LayoutParams().apply {
                width = dp(52); height = dp(52); setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        themeChips.forEachIndexed { k, tv -> tv.background = uiRounded(if (k == themeIdx) UI_ACCENT else UI_SURFACE_HI, 14) }
    }
    val themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    themes.forEachIndexed { k, th ->
        val tv = TextView(this).apply {
            text = t(th.titleRes); textSize = 13f; setTextColor(Color.WHITE)
            setPadding(dp(12), dp(6), dp(12), dp(6)); setSingleLine()
            setOnClickListener { themeIdx = k; fillIcons() }
        }
        themeChips.add(tv)
        themeRow.addView(tv, LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dp(6) })
    }
    fillIcons()
    panel.addView(HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(themeRow, LinearLayout.LayoutParams(WC, WC))
    }, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), dp(6), dp(20), 0) })
    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(14), 0) }
    wrap.addView(iconGrid, LinearLayout.LayoutParams(WC, WC).apply { gravity = Gravity.CENTER_HORIZONTAL })
    panel.addView(ScrollView(this).apply { addView(wrap, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))

    // "Delete category" (only when editing)
    if (onDelete != null) panel.addView(TextView(this).apply {
        text = t(R.string.cat_delete); textSize = 14f; setTextColor(UI_DANGER)
        setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER
        setPadding(0, dp(10), 0, dp(2))
        setOnClickListener { onDelete() }
    }, LinearLayout.LayoutParams(MP, WC))

    // Fixed buttons at the bottom: LAST child of the panel; [0] = Cancel, [1] = Save
    val cancel = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { closeSheet() } }
    val save = uiBtn(t(R.string.ui_007), UI_OK).apply {
        setOnClickListener { onSave(nameInput.text.toString().trim(), newIcon, newCor, newParent) }
    }
    panel.addView(uiBtnRow(cancel, save), LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), 0, dp(20), 0) })

    uiSheetPresent(s, h, true)
    // Keyboard: the activity uses stateAlwaysHidden - ask for focus + IME explicitly.
    nameInput.post {
        nameInput.requestFocus()
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(nameInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }
}

/** "Edit category" sheet: name, colour, icon and "Belongs to". Renaming ALSO migrates the history of the
 * ACTIVE PROFILE (category + records in the SAME transaction; amounts/dates/notes intact) and the
 * subcategories are pointed at the new name. */
internal fun MainActivity.showEditCategoryDialog(idx: Int, gridHolder: LinearLayout? = null) {
    if (sheet != null) return
    val cat = categories[idx]
    categoryForm(t(R.string.ui_083), cat.nome, cat.icon, cat.cor, cat.parent, cat.nome,
        onDelete = { closeSheet(); askRemoveCategory(cat.nome) }
    ) { nome, newIcon, newCor, newParent ->
        when {
            nome.isBlank() -> toast(t(R.string.ui_012))
            categories.indices.any { i -> i != idx && categories[i].nome.equals(nome, true) } -> toast(t(R.string.ui_013))
            else -> {
                val db = Expenses.get(this).writableDatabase
                val profile = activeProfileId(this)
                db.beginTransaction()
                try {
                    renameExpensesCategoryInProfile(db, cat.nome, nome, profile)
                    categories = normalizeCats(categories.mapIndexed { i, c ->
                        when {
                            i == idx -> c.copy(nome = nome, icon = newIcon, cor = newCor, parent = newParent)
                            c.parent == cat.nome -> c.copy(parent = nome)
                            else -> c
                        }
                    })
                    persistCategories(db, categories, profile)
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
                refreshActionBar()
                (gridHolder ?: editorGridBox)?.let { fillEditorGrid(it) }
                closeSheet()
                toast(t(R.string.ui_014))
            }
        }
    }
}

/** "New category" sheet (opened by the bar "+" and by the editor green cell). */
internal fun MainActivity.openNewCategorySheet() {
    if (sheet != null) return
    categoryForm(t(R.string.ui_002), "", CAT_ICONS[0], PALETTE_VIBRANT[0], null, null, null) { nome, newIcon, newCor, newParent ->
        when {
            nome.isBlank() -> toast(t(R.string.ui_012))
            categories.any { it.nome.equals(nome, true) } -> toast(t(R.string.ui_013))
            else -> {
                categories.add(CatDef(nome, newIcon, newCor, newParent))
                saveCategories(); refreshActionBar()
                editorGridBox?.let { fillEditorGrid(it) }   // editor open: grid refreshes
                closeSheet()
                toast(t(R.string.ui_014))
            }
        }
    }
}

internal fun MainActivity.closeCategoryEditor() {
    val panel = editorSheet ?: return
    val dim = editorScrim
    editorSheet = null; editorScrim = null
    dim?.animate()?.alpha(0f)?.setDuration(180)?.start()
    panel.animate().translationY(panel.height.toFloat()).setDuration(200)
        .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction {
            contentBox.removeView(panel)
            dim?.let { contentBox.removeView(it) }
        }.start()
}

/**
 * Bottom-anchored sheet that rises and EXPANDS above the keyboard (IME):
 * without a keyboard it stays at baseHeight (standard 60%); with a keyboard it takes all
 * the contentBox space above the IME, so nothing is clipped/squashed.
 * isCurrent() must identify the live sheet (e.g. { sheet === panel }) so
 * o listener se remover depois de fechar.
 */
internal fun MainActivity.trackImeAboveKeyboard(
    panel: View, box: FrameLayout, lp: FrameLayout.LayoutParams, baseHeight: Int,
    isCurrent: () -> Boolean
) {
    fun place(insets: android.view.WindowInsets?) {
        if (!isCurrent() || insets == null) return
        val imeBottom = if (android.os.Build.VERSION.SDK_INT >= 30)
            insets.getInsets(android.view.WindowInsets.Type.ime()).bottom else 0
        val boxY = IntArray(2).also { box.getLocationOnScreen(it) }[1]
        val rootY = IntArray(2).also { box.rootView.getLocationOnScreen(it) }[1]
        val imeTop = rootY + box.rootView.height - imeBottom
        val overlap = if (imeBottom > 0) (boxY + box.height - imeTop).coerceAtLeast(0) else 0
        val height = if (overlap > 0) (box.height - overlap).coerceAtLeast(dp(220)) else baseHeight.coerceAtMost(box.height)
        if (lp.height != height || lp.bottomMargin != overlap) {
            lp.height = height; lp.bottomMargin = overlap; panel.layoutParams = lp
        }
    }
    panel.setOnApplyWindowInsetsListener { _, insets -> place(insets); insets }
    panel.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            if (!isCurrent()) {
                if (panel.viewTreeObserver.isAlive) panel.viewTreeObserver.removeOnGlobalLayoutListener(this)
            } else place(panel.rootWindowInsets)
        }
    })
    panel.requestApplyInsets()
}
