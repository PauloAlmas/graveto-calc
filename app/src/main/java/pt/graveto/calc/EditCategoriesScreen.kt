package pt.graveto.calc

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewConfiguration
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView

/**
 * EditCategoriesScreen — o editor de categorias (TAREFA 2 do pedido Paulo 15:31:53).
 *
 * Gatilho: LONG PRESS em qualquer ícone da barra de categorias (ActionBar).
 * Painel inferior escuro (~70% do ecrã) com: título «EDIT CATEGORIES», grelha
 * de 4 colunas (ícone colorido + nome), célula verde «+» para adicionar, e a
 * barra de paletas (Monochrome / Pastel / Vibrant) que re-tinta TODAS as cores.
 * vc74: reordenar = RecyclerView + ItemTouchHelper nativo — long press levanta
 * a célula, arrastar reordena, ao LARGAR grava a ordem na base.
 * Toque simples numa célula abre o popup de cor/ícone.
 * Tudo persiste em SharedPreferences e propaga para a ActionBar e o BottomSheet.
 */

internal fun MainActivity.openCategoryEditor() {
    if (editorSheet != null) return
    val box = contentBox
    val panelHeight = (box.height * 0.60f).toInt()   // padronizado 60% (Paulo 06-11)

    val dim = View(this).apply {
        setBackgroundColor(0x59000000.toInt()); alpha = 0f
        setOnClickListener { closeCategoryEditor() }
    }
    box.addView(dim, FrameLayout.LayoutParams(MP, MP))
    editorScrim = dim

    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF1C1C20.toInt())
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
    }
    panel.addView(TextView(this).apply {
        text = t(R.string.ui_003); textSize = 17f; setTextColor(Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER
        setPadding(0, dp(16), 0, dp(10))
    }, LinearLayout.LayoutParams(MP, WC))

    val gridHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), dp(80)) }   // 06-11 06:45 ponto 5: padding de fundo — última linha + nomes sobem acima da borda
    panel.addView(ScrollView(this).apply { addView(gridHolder, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))

    // Barra de paletas no fundo
    val palBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(14))
    }
    PALETTES.forEach { (label, palette) ->
        palBar.addView(TextView(this).apply {
            text = label; textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0xFF2E2E34.toInt()); cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0xFF4A4A52.toInt())
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener {
                if (haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                // Efeito amplo declarado: re-tinta TODAS as categorias. Só aplica
                // depois de confirmar; Cancelar não muda nada.
                // 06-11 08:29: confirmação em folha inferior (sem janela central)
                dialogSheet(t(R.string.palette_title, label)) { w2 ->
                    w2.addView(TextView(this@openCategoryEditor).apply {
                        text = t(R.string.palette_confirm, label); textSize = 15f
                        setTextColor(0xDDFFFFFF.toInt()); setPadding(dp(4), dp(8), dp(4), dp(14))
                    }, LinearLayout.LayoutParams(MP, WC))
                    val row = LinearLayout(this@openCategoryEditor).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                    row.addView(TextView(this@openCategoryEditor).apply {
                        text = t(R.string.ui_006); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(22).toFloat() }
                        setOnClickListener { closeSheet() }
                    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(6), 0) })
                    row.addView(TextView(this@openCategoryEditor).apply {
                        text = t(R.string.ui_008); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        background = GradientDrawable().apply { setColor(0xFF34C759.toInt()); cornerRadius = dp(22).toFloat() }
                        setOnClickListener { closeSheet(); applyPalette(palette); fillEditorGrid(gridHolder) }
                    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(6), 0, 0, 0) })
                    w2.addView(row, LinearLayout.LayoutParams(MP, WC))
                }
            }
        }, LinearLayout.LayoutParams(WC, WC).apply { setMargins(dp(4), 0, dp(4), 0) })
    }
    // HorizontalScrollView (Paulo 16:59:30): a barra estava cortada; agora desliza.
    panel.addView(android.widget.HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(palBar, LinearLayout.LayoutParams(WC, WC))
    }, LinearLayout.LayoutParams(MP, WC))

    val lp = FrameLayout.LayoutParams(MP, panelHeight, Gravity.BOTTOM)
    box.addView(panel, lp)
    editorSheet = panel
    trackImeAboveKeyboard(panel, box, lp, panelHeight) { editorSheet === panel }
    editorGridBox = gridHolder
    fillEditorGrid(gridHolder)
    panel.translationY = panelHeight.toFloat()
    panel.animate().translationY(0f).setDuration(250)
        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    dim.animate().alpha(1f).setDuration(200).start()
}

/** (Re)constrói a grelha de 4 colunas: categorias + célula verde «+».
 * vc74: RecyclerView + ItemTouchHelper nativo — o drag por toques manuais foi
 * substituído; a ordem persiste na base ao largar. */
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
            saveCategories()         // grava a nova ordem na base AO LARGAR
            refreshActionBar()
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
            holder.cell.addView(ImageView(ctx).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cat.cor) }
                setImageResource(cat.icon); scaleType = ImageView.ScaleType.FIT_CENTER
                imageTintList = android.content.res.ColorStateList.valueOf(0xFF1B1E24.toInt())
                val p = act.dp(13); setPadding(p, p, p, p)
            }, LinearLayout.LayoutParams(act.dp(52), act.dp(52)))
            holder.cell.addView(TextView(ctx).apply {
                text = cat.nome; textSize = 11f; setTextColor(0xB3FFFFFF.toInt())
                gravity = Gravity.CENTER; setSingleLine(); maxWidth = cellW - act.dp(6)
                setPadding(0, act.dp(4), 0, 0)
            })
            // Toque simples = popup cor/ícone (edição); long press = arrastar (ItemTouchHelper).
            holder.cell.setOnClickListener {
                if (act.haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                val idx = holder.bindingAdapterPosition
                if (idx in act.categories.indices) act.showEditCategoryDialog(idx, gridHolder)
            }
        } else {
            // Célula verde «+» = criar categoria.
            holder.cell.addView(ImageView(ctx).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF34C759.toInt()) }
                setImageResource(R.drawable.ic_cat_plus); scaleType = ImageView.ScaleType.FIT_CENTER
                val p = act.dp(13); setPadding(p, p, p, p)
            }, LinearLayout.LayoutParams(act.dp(52), act.dp(52)))
            holder.cell.addView(TextView(ctx).apply {
                text = act.t(R.string.ui_005); textSize = 11f; setTextColor(0xB3FFFFFF.toInt())
                gravity = Gravity.CENTER; setPadding(0, act.dp(4), 0, 0)
            })
            holder.cell.setOnClickListener { act.openNewCategorySheet() }
        }
    }
}

/** Folha INFERIOR padronizada (Paulo 06-11 06:40 ponto 2): 60% da contentBox,
 * título centrado, corpo em ScrollView, sobe do fundo e expande acima do
 * teclado — o MESMO formato da folha «Nova categoria». Usa sheet/scrim:
 * uma folha de cada vez; closeSheet()/dim/voltar fecham-na. */
internal fun MainActivity.dialogSheet(title: String, buildBody: (LinearLayout) -> Unit) {
    if (sheet != null) return
    val box = contentBox
    val panelHeight = (box.height * 0.60f).toInt()
    val dim = View(this).apply {
        setBackgroundColor(0x59000000.toInt()); alpha = 0f
        setOnClickListener { closeSheet() }
    }
    box.addView(dim, FrameLayout.LayoutParams(MP, MP))
    scrim = dim
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF1C1C20.toInt())
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
    }
    panel.addView(TextView(this).apply {
        text = title; textSize = 17f; setTextColor(Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER
        setPadding(0, dp(16), 0, dp(10))
    }, LinearLayout.LayoutParams(MP, WC))
    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), dp(16)) }
    buildBody(wrap)
    panel.addView(ScrollView(this).apply { addView(wrap, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))
    val lp = FrameLayout.LayoutParams(MP, panelHeight, Gravity.BOTTOM)
    box.addView(panel, lp)
    sheet = panel
    panel.translationY = panelHeight.toFloat()
    panel.animate().translationY(0f).setDuration(250)
        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    dim.animate().alpha(1f).setDuration(200).start()
    trackImeAboveKeyboard(panel, box, lp, panelHeight) { sheet === panel }
}

/** Popup de alteração de cor/ícone de uma categoria existente. */
internal fun MainActivity.showEditCategoryDialog(idx: Int, gridHolder: LinearLayout? = null) {
    // Paulo 06-11 06:40 (pontos 3+4): o «Editar» passa a ser a MESMA folha
    // inferior de 60% que o «Nova categoria» — paleta por cima da grelha de
    // ícones (sempre visível e a deslizar na horizontal), botões fixos em
    // baixo, expansão acima do teclado. Sem janela central. Sem campo de
    // nome: renomear quebraria os registos do Histórico (guardam o nome).
    if (sheet != null) return
    val cat = categories[idx]
    var newIcon = cat.icon; var newCor = cat.cor
    val box = contentBox
    val panelHeight = (box.height * 0.60f).toInt()
    val dim = View(this).apply {
        setBackgroundColor(0x59000000.toInt()); alpha = 0f
        setOnClickListener { closeSheet() }
    }
    box.addView(dim, FrameLayout.LayoutParams(MP, MP))
    scrim = dim
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF1C1C20.toInt())
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
    }
    panel.addView(TextView(this).apply {
        text = "${t(R.string.ui_083)}: ${cat.nome}"; textSize = 17f; setTextColor(Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER
        setPadding(0, dp(16), 0, dp(10))
    }, LinearLayout.LayoutParams(MP, WC))

    // vc73: nome editável (requisito expresso). Os registos ANTIGOS do Histórico
    // guardam o nome como texto e NÃO são reescritos — renomear vale daqui em
    // diante (sem migração do histórico).
    val nameInput = EditText(this).apply {
        setText(cat.nome); setSelectAllOnFocus(true)
        hint = t(R.string.ui_011); setHintTextColor(0x66FFFFFF); setTextColor(Color.WHITE); textSize = 15f
        setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        background = GradientDrawable().apply {
            setColor(0xFF3A3A40.toInt()); cornerRadius = dp(10).toFloat()
            setStroke(dp(1), 0xFF5AA9FF.toInt())
        }
        setPadding(dp(14), 0, dp(14), 0)
    }
    panel.addView(nameInput, LinearLayout.LayoutParams(MP, dp(48)).apply {
        setMargins(dp(20), 0, dp(20), dp(4))
    })

    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
    val corRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(4)) }
    val corViews = ArrayList<View>()
    (PALETTE_VIBRANT + PALETTE_PASTEL + PALETTE_MONOCHROME).distinct().forEach { cor ->
        val cv = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(cor)
                if (cor == newCor) setStroke(dp(2), Color.WHITE)
            }
            setOnClickListener {
                newCor = cor
                corViews.forEach { v -> (v.background as GradientDrawable).setStroke(0, Color.TRANSPARENT) }
                (it.background as GradientDrawable).setStroke(dp(2), Color.WHITE)
            }
        }
        corViews.add(cv)
        corRow.addView(cv, LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(3), 0, dp(3), 0) })
    }
    wrap.addView(android.widget.HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(corRow, LinearLayout.LayoutParams(WC, WC))   // WC: sem LP o pai impõe MATCH_PARENT e a paleta fica cortada sem scroll
    }, LinearLayout.LayoutParams(MP, WC))

    val iconGrid = GridLayout(this).apply { columnCount = 5; setPadding(0, dp(12), 0, 0) }
    val iconViews = ArrayList<ImageView>()
    CAT_ICONS.forEach { ic ->
        val iv = ImageView(this).apply {
            setImageResource(ic); scaleType = ImageView.ScaleType.FIT_CENTER
            val p = dp(10); setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                setColor(0xFF2E2E34.toInt()); cornerRadius = dp(10).toFloat()
                if (ic == newIcon) setStroke(dp(2), 0xFF5AA9FF.toInt())
            }
            setOnClickListener {
                newIcon = ic
                iconViews.forEach { v -> (v.background as GradientDrawable).setStroke(0, Color.TRANSPARENT) }
                (it.background as GradientDrawable).setStroke(dp(2), 0xFF5AA9FF.toInt())
            }
        }
        iconViews.add(iv)
        iconGrid.addView(iv, GridLayout.LayoutParams().apply {
            width = dp(52); height = dp(52); setMargins(dp(3), dp(3), dp(3), dp(3))
        })
    }
    wrap.addView(iconGrid, LinearLayout.LayoutParams(MP, WC))

    val btnRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(0, dp(14), 0, dp(14))
    }
    btnRow.addView(TextView(this).apply {
        text = t(R.string.ui_006); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(22).toFloat() }
        setOnClickListener { closeSheet() }
    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(6), 0) })
    btnRow.addView(TextView(this).apply {
        text = t(R.string.ui_007); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(0xFF34C759.toInt()); cornerRadius = dp(22).toFloat() }
        setOnClickListener {
            val nome = nameInput.text.toString().trim()
            when {
                nome.isBlank() -> toast(t(R.string.ui_012))
                categories.indices.any { i -> i != idx && categories[i].nome.equals(nome, true) } -> toast(t(R.string.ui_013))
                else -> {
                    // vc73: renomear migra TAMBÉM o histórico
                    // — categoria + registos na MESMA transação; valores/datas/notas intactos.
                    val db = Expenses.get(this@showEditCategoryDialog).writableDatabase
                    db.beginTransaction()
                    try {
                        renameExpensesCategory(db, cat.nome, nome)
                        categories[idx] = cat.copy(nome = nome, icon = newIcon, cor = newCor)
                        persistCategories(db, categories)
                        db.setTransactionSuccessful()
                    } finally { db.endTransaction() }
                    refreshActionBar()
                    (gridHolder ?: editorGridBox)?.let { fillEditorGrid(it) }
                    closeSheet()
                    toast(t(R.string.ui_014))
                }
            }
        }
    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(6), 0, 0, 0) })

    panel.addView(ScrollView(this).apply { addView(wrap, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))
    panel.addView(btnRow, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), 0, dp(20), 0) })

    val lp = FrameLayout.LayoutParams(MP, panelHeight, Gravity.BOTTOM)
    box.addView(panel, lp)
    sheet = panel
    panel.translationY = panelHeight.toFloat()
    panel.animate().translationY(0f).setDuration(250)
        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    dim.animate().alpha(1f).setDuration(200).start()
    trackImeAboveKeyboard(panel, box, lp, panelHeight) { sheet === panel }
    nameInput.post {
        nameInput.requestFocus()
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(nameInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }
}

/**
 * «Nova categoria» como BOTTOM SHEET padronizado (Paulo 06-11): mesma estrutura
 * visual do editor/«Todas as categorias» — folha inferior escura, altura
 * controlada 60% do ecrã, mesmos paddings. Abre pelo «+» da Action Bar e pela
 * célula verde «+» do editor. Campos: nome + ícone + cor; Guardar valida e
 * persiste na base (CategoriesModel), propagando para a barra e o editor.
 */
internal fun MainActivity.openNewCategorySheet() {
    if (sheet != null) return
    var newIcon = CAT_ICONS[0]; var newCor = PALETTE_VIBRANT[0]
    val box = contentBox
    val panelHeight = (box.height * 0.60f).toInt()

    val dim = View(this).apply {
        setBackgroundColor(0x59000000.toInt()); alpha = 0f
        setOnClickListener { closeSheet() }
    }
    box.addView(dim, FrameLayout.LayoutParams(MP, MP))
    scrim = dim

    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF1C1C20.toInt())
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
    }
    panel.addView(TextView(this).apply {
        text = t(R.string.ui_002); textSize = 17f; setTextColor(Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER
        setPadding(0, dp(16), 0, dp(10))
    }, LinearLayout.LayoutParams(MP, WC))

    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
    val nameInput = EditText(this).apply {
        hint = t(R.string.ui_011); setHintTextColor(0x66FFFFFF); setTextColor(Color.WHITE); textSize = 15f
        setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        background = GradientDrawable().apply {
            setColor(0xFF3A3A40.toInt()); cornerRadius = dp(10).toFloat()
            setStroke(dp(1), 0xFF5AA9FF.toInt())
        }
        setPadding(dp(14), 0, dp(14), 0)
    }
    panel.addView(nameInput, LinearLayout.LayoutParams(MP, dp(48)).apply {
        setMargins(dp(20), 0, dp(20), dp(8))
    })

    val iconGrid = GridLayout(this).apply { columnCount = 5; setPadding(0, dp(12), 0, 0) }
    val iconViews = ArrayList<ImageView>()
    CAT_ICONS.forEach { ic ->
        val iv = ImageView(this).apply {
            setImageResource(ic); scaleType = ImageView.ScaleType.FIT_CENTER
            val p = dp(10); setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                setColor(0xFF2E2E34.toInt()); cornerRadius = dp(10).toFloat()
                if (ic == newIcon) setStroke(dp(2), 0xFF5AA9FF.toInt())
            }
            setOnClickListener {
                newIcon = ic
                iconViews.forEach { v -> (v.background as GradientDrawable).setStroke(0, Color.TRANSPARENT) }
                (it.background as GradientDrawable).setStroke(dp(2), 0xFF5AA9FF.toInt())
            }
        }
        iconViews.add(iv)
        iconGrid.addView(iv, GridLayout.LayoutParams().apply {
            width = dp(52); height = dp(52); setMargins(dp(3), dp(3), dp(3), dp(3))
        })
    }
    val corRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(4)) }
    val corViews = ArrayList<View>()
    (PALETTE_VIBRANT + PALETTE_PASTEL + PALETTE_MONOCHROME).distinct().forEach { cor ->
        val cv = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(cor)
                if (cor == newCor) setStroke(dp(2), Color.WHITE)
            }
            setOnClickListener {
                newCor = cor
                corViews.forEach { v -> (v.background as GradientDrawable).setStroke(0, Color.TRANSPARENT) }
                (it.background as GradientDrawable).setStroke(dp(2), Color.WHITE)
            }
        }
        corViews.add(cv)
        corRow.addView(cv, LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(3), 0, dp(3), 0) })
    }
    // Paulo 06-11 05:50 (ponto 1): cores primeiro, grelha de ícones desliza.
    // Paulo 06-11 08:38 (print3): a paleta ficava CORTADA pelo teclado dentro
    // do scroll — passa a ser FIXA logo abaixo do nome; só a grelha desliza.
    panel.addView(android.widget.HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(corRow, LinearLayout.LayoutParams(WC, WC))   // WC: sem LP o pai impõe MATCH_PARENT e a paleta fica cortada sem scroll
    }, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(20), dp(4), dp(20), 0) })
    wrap.addView(iconGrid, LinearLayout.LayoutParams(MP, WC))

    val btnRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(0, dp(14), 0, dp(14))
    }
    btnRow.addView(TextView(this).apply {
        text = t(R.string.ui_006); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(22).toFloat() }
        setOnClickListener { closeSheet() }
    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(6), 0) })
    btnRow.addView(TextView(this).apply {
        text = t(R.string.ui_007); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(0xFF34C759.toInt()); cornerRadius = dp(22).toFloat() }
        setOnClickListener {
            val nome = nameInput.text.toString().trim()
            when {
                nome.isBlank() -> toast(t(R.string.ui_012))
                categories.any { it.nome.equals(nome, true) } -> toast(t(R.string.ui_013))
                else -> {
                    categories.add(CatDef(nome, newIcon, newCor))
                    saveCategories(); refreshActionBar()
                    editorGridBox?.let { fillEditorGrid(it) }   // editor aberto: grelha atualiza
                    closeSheet()
                    toast(t(R.string.ui_014))
                }
            }
        }
    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(6), 0, 0, 0) })

    panel.addView(ScrollView(this).apply { addView(wrap, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))
    panel.addView(btnRow, LinearLayout.LayoutParams(MP, WC).apply {
        setMargins(dp(20), 0, dp(20), 0)
    })

    val lp = FrameLayout.LayoutParams(MP, panelHeight, Gravity.BOTTOM)
    box.addView(panel, lp)
    sheet = panel
    panel.translationY = panelHeight.toFloat()
    panel.animate().translationY(0f).setDuration(250)
        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    dim.animate().alpha(1f).setDuration(200).start()
    // IME insets reais: adjustNothing não reduz visibleDisplayFrame em todos
    // os Android. Campo e botões são fixos; só ícones/cores deslizam.
    // Paulo 06-11 05:41: com o teclado aberto a folha EXPANDE até ao topo da
    // contentBox (deixa de ficar limitada a 60%) para a paleta de cores
    // ficar INTEIRA e acessível acima do teclado, sem ScrollView esmagado.
    trackImeAboveKeyboard(panel, box, lp, panelHeight) { sheet === panel }
    // Teclado: a activity usa stateAlwaysHidden — pedir foco + IME explicitamente.
    nameInput.post {
        nameInput.requestFocus()
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(nameInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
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
