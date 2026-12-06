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
 * EditCategoriesScreen — o editor de categorias e as folhas padronizadas.
 *
 * Gatilho do editor: LONG PRESS nas ações da barra (Lápis / grelha / +). Folha
 * inferior com grelha de 4 colunas (ícone desenhado em código + nome), célula verde
 * «+» e a barra de paletas (Monochrome / Pastel / Vibrant) que re-tinta TODAS as
 * cores (com confirmação). Reordenar = RecyclerView + ItemTouchHelper: segurar
 * levanta a célula, arrastar reordena, ao LARGAR grava a ordem na base.
 * Toque simples numa célula abre a folha de edição (nome, cor, ícone).
 *
 * Todas as folhas usam o sistema visual de Ui.kt (mesma pega, título, botões).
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

    // Barra de paletas no fundo (desliza na horizontal se não couber)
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
                // Efeito amplo declarado: re-tinta TODAS as categorias — só depois de confirmar.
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

/** (Re)constrói a grelha de 4 colunas: categorias + célula verde «+».
 * RecyclerView + ItemTouchHelper nativo; a ordem persiste na base ao largar. */
internal fun MainActivity.fillEditorGrid(gridHolder: LinearLayout) {
    gridHolder.removeAllViews()
    val cellW = (contentBox.width - dp(24)) / 4
    val adapter = CatGridAdapter(this, cellW, gridHolder)
    val rv = RecyclerView(this).apply {
        layoutManager = GridLayoutManager(this@fillEditorGrid, 4)
        isNestedScrollingEnabled = false   // vive dentro de um ScrollView: expande toda
        overScrollMode = View.OVER_SCROLL_NEVER
        this.adapter = adapter
    }
    val dirs = ItemTouchHelper.UP or ItemTouchHelper.DOWN or
        ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
    ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(dirs, 0) {
        override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
            // A célula verde «+» (última posição) não arrasta nem é alvo.
            if (viewHolder.bindingAdapterPosition >= categories.size) return 0
            return makeMovementFlags(dirs, 0)
        }
        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val from = viewHolder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from < 0 || to < 0 || from >= categories.size || to >= categories.size) return false
            java.util.Collections.swap(categories, from, to)   // lista em memória
            adapter.notifyItemMoved(from, to)
            return true
        }
        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            saveCategories()         // grava a nova ordem na base AO LARGAR (já agrupa subs sob o pai)
            refreshActionBar()
            recyclerView.post { adapter.notifyDataSetChanged() }   // a lista foi reagrupada
        }
        override fun isLongPressDragEnabled() = true   // long press nativo inicia o arrasto
    }).attachToRecyclerView(rv)
    gridHolder.addView(rv, LinearLayout.LayoutParams(MP, WC))
}

/** Adapter da grelha do editor: N categorias + célula verde «+» no fim. */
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
            val isSub = cat.parent != null                 // subcategoria: bola menor e «↳ nome»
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
            // Toque simples = folha de edição; long press = arrastar (ItemTouchHelper).
            holder.cell.setOnClickListener {
                if (act.haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                val idx = holder.bindingAdapterPosition
                if (idx in act.categories.indices) act.showEditCategoryDialog(idx, gridHolder)
            }
        } else {
            // Célula verde «+» = criar categoria.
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

/** Folha INFERIOR padronizada (60% da área de conteúdo): pega, título centrado,
 * corpo em ScrollView, sobe do fundo e expande acima do teclado. Usa sheet/scrim:
 * uma folha de cada vez; closeSheet()/fundo/voltar fecham-na. */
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
 * Formulário comum de categoria (Nova / Editar): pré-visualização viva + nome, «Pertence a» (torna-a
 * SUBCATEGORIA de uma principal), cores (paletas + seletor HSV), ícones POR TEMA (Finanças,
 * Transporte, Compras, Comida, Casa, Saúde, Lazer, Outros) e botões fixos no fundo. O ÚLTIMO filho
 * do painel é a linha [Cancelar][Guardar]. [onSave] recebe (nome aparado, ícone, cor, pai) e faz as
 * validações/gravação. [onDelete] (só ao editar) mostra «Apagar categoria».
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

    // Pré-visualização + nome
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

    // ---- «Pertence a»: só aparece se houver outra principal e esta não tem subcategorias (1 nível)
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

    // ---- Cor: paletas (swatches) + seletor HSV («arco-íris»). O anel branco marca a escolhida.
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
    // Cor personalizada: a bolinha arco-íris (1.ª) abre/fecha os sliders H/S/V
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
                // sincroniza os sliders com a cor escolhida (fromUser=false: não dispara o listener)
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
        addView(corRow, LinearLayout.LayoutParams(WC, WC))   // WC: com MATCH_PARENT a paleta ficaria cortada
    }, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), dp(2), dp(20), 0) })
    panel.addView(customPanel, LinearLayout.LayoutParams(MP, WC))

    // ---- Ícones POR TEMA: chips dos temas + grelha só do tema escolhido (vector em código, sem imagens)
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

    // «Apagar categoria» (só ao editar)
    if (onDelete != null) panel.addView(TextView(this).apply {
        text = t(R.string.cat_delete); textSize = 14f; setTextColor(UI_DANGER)
        setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER
        setPadding(0, dp(10), 0, dp(2))
        setOnClickListener { onDelete() }
    }, LinearLayout.LayoutParams(MP, WC))

    // Botões fixos no fundo: ÚLTIMO filho do painel; [0] = Cancelar, [1] = Guardar
    val cancel = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { closeSheet() } }
    val save = uiBtn(t(R.string.ui_007), UI_OK).apply {
        setOnClickListener { onSave(nameInput.text.toString().trim(), newIcon, newCor, newParent) }
    }
    panel.addView(uiBtnRow(cancel, save), LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), 0, dp(20), 0) })

    uiSheetPresent(s, h, true)
    // Teclado: a activity usa stateAlwaysHidden — pedir foco + IME explicitamente.
    nameInput.post {
        nameInput.requestFocus()
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(nameInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }
}

/** Folha «Editar categoria»: nome, cor, ícone e «Pertence a». Renomear migra TAMBÉM o histórico do
 * PERFIL ATIVO (categoria + registos na MESMA transação; valores/datas/notas intactos) e as
 * subcategorias passam a apontar para o novo nome. */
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

/** Folha «Nova categoria» (abre pelo «+» da barra e pela célula verde do editor). */
internal fun MainActivity.openNewCategorySheet() {
    if (sheet != null) return
    categoryForm(t(R.string.ui_002), "", CAT_ICONS[0], PALETTE_VIBRANT[0], null, null, null) { nome, newIcon, newCor, newParent ->
        when {
            nome.isBlank() -> toast(t(R.string.ui_012))
            categories.any { it.nome.equals(nome, true) } -> toast(t(R.string.ui_013))
            else -> {
                categories.add(CatDef(nome, newIcon, newCor, newParent))
                saveCategories(); refreshActionBar()
                editorGridBox?.let { fillEditorGrid(it) }   // editor aberto: grelha atualiza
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
 * Folha ancorada ao fundo que sobe e EXPANDE acima do teclado (IME):
 * sem teclado fica com baseHeight (60% padronizado); com teclado ocupa todo
 * o espaço da contentBox acima do IME, para nada ficar cortado/esmagado.
 * isCurrent() deve identificar a folha viva (ex.: { sheet === panel }) para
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
