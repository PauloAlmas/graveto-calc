package pt.graveto.calc

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * ActionBarComponent — a barra de CATEGORIAS (ícones desenhados em código, CatGlyphs).
 *
 * LAYOUT (08-11): as categorias PRINCIPAIS do perfil ativo vão num HorizontalScrollView (scroll
 * horizontal normal, com fim — não infinito); o divisor e as 3 ações (Lápis · ⊞ · +) ficam FIXAS
 * à direita. Uma categoria com SUBCATEGORIAS mostra um pontinho e, ao tocar, abre um popup rápido
 * para escolher a subcategoria (ou a própria principal).
 *
 * MODO ORGANIZAR (substitui o «arrastar + editar ao largar», que se confundia):
 *  - Fora do modo: tocar numa categoria GRAVA a despesa (como sempre).
 *  - LONG PRESS numa categoria entra no modo (anéis brancos + faixa «Organizar … [Concluir]»); o
 *    mesmo toque pode continuar logo em arrasto. Largar depois de arrastar SÓ move: nunca edita.
 *  - No modo: ARRASTAR move (os vizinhos afastam-se; a ordem é gravada na base ao largar),
 *    arrastar para CIMA da barra (zona do caixote) e largar REMOVE (com confirmação),
 *    TOCAR abre a edição. Tocar não grava despesas. «Concluir» (ou «voltar») sai.
 *  - Nas 3 ações o long press abre o editor completo (vc73).
 */

internal fun MainActivity.buildActionBar(): View {
    val bar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(0xFF1E1E1E.toInt())
        setPadding(0, 0, 0, 0)
        clipChildren = false; clipToPadding = false   // sombra dos ícones não é cortada
    }
    actionBar = bar
    fillActionBar(bar)
    return bar
}

internal fun MainActivity.refreshActionBar() {
    barDragging = false   // rede de segurança: nunca deixar o modo arrasto «preso» se a barra for refeita
    dismissSubPopup()
    actionBar?.let { it.removeAllViews(); fillActionBar(it) }
}

private fun MainActivity.fillActionBar(bar: LinearLayout) {
    val tops = topLevelCats(categories)               // só as principais; as subs vivem no popup
    val catRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        clipChildren = false; clipToPadding = false
    }
    val scroll = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(catRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    bar.addView(scroll, LinearLayout.LayoutParams(0, MP, 1f))
    bar.addView(View(this).apply { setBackgroundColor(0x33FFFFFF) },
        LinearLayout.LayoutParams(dp(1), dp(27)).apply { gravity = Gravity.CENTER_VERTICAL })
    for (k in 0..2) bar.addView(toolSlot(k), LinearLayout.LayoutParams(dp(42), MP))

    val catSlots = ArrayList<FrameLayout>()
    tops.forEachIndexed { i, cat ->
        val slot = categorySlot(i, cat, catSlots, scroll)
        catSlots.add(slot)
        catRow.addView(slot, LinearLayout.LayoutParams(dp(46), MP))
    }
}

private fun View.bounce() {
    animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction {
        animate().scaleX(1f).scaleY(1f).setDuration(100).start()
    }.start()
}

private fun MainActivity.tapFeedback(v: View) {
    if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    v.bounce()
}

/** As 3 ações FLAT (sem bola): 0 = Lápis (nota), 1 = ⊞ (todas as categorias), 2 = + (nova). */
private fun MainActivity.toolSlot(kind: Int): View {
    val circle = CatGlyphView(this).apply {
        background = null
        glyphColor = 0xFFE8E8EC.toInt(); glyphScale = 0.72f
        when (kind) {
            0 -> {
                icon = R.drawable.ic_cat_pencil
                contentDescription = t(R.string.ui_000)
                setOnClickListener { tapFeedback(it); showNoteDialog() }          // modal «Adicionar nota»
            }
            1 -> {
                icon = R.drawable.ic_cat_zgrid
                contentDescription = t(R.string.ui_001)
                setOnClickListener { tapFeedback(it); openAllCategoriesSheet() }  // TODAS as categorias
            }
            else -> {
                icon = R.drawable.ic_cat_plus
                contentDescription = t(R.string.ui_002)
                setOnClickListener { tapFeedback(it); openNewCategorySheet() }    // nova categoria
            }
        }
        setOnLongClickListener {
            if (haptic) it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            openCategoryEditor()                                                   // editor completo
            true
        }
    }
    val slot = FrameLayout(this)
    slot.addView(circle, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
    slot.setOnClickListener { circle.performClick() }                              // alvo = slot inteiro
    slot.setOnLongClickListener { circle.performLongClick() }
    return slot
}

/** Uma categoria PRINCIPAL da barra (toque = gravar/abrir subcategorias; long press = organizar). */
private fun MainActivity.categorySlot(
    i: Int, cat: CatDef, catSlots: ArrayList<FrameLayout>, scroll: HorizontalScrollView
): FrameLayout {
    val slot = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
    var dragging = false        // a arrastar ESTA categoria agora
    var startRawX = 0f
    var startScrollX = 0
    var dragTo = i
    var overTrash = false
    val hasSubs = childrenOf(categories, cat.nome).isNotEmpty()
    fun beginDrag() {           // «levanta» o ícone; gestos globais desligados (barDragging)
        dragging = true; dragTo = i; overTrash = false; barDragging = true
        startScrollX = scroll.scrollX
        slot.parent?.requestDisallowInterceptTouchEvent(true)
        scroll.requestDisallowInterceptTouchEvent(true)
        slot.translationZ = dp(6).toFloat()
        slot.animate().scaleX(1.18f).scaleY(1.18f).setDuration(120).start()
        organizeBanner?.visibility = View.INVISIBLE
        showTrashZone()
    }
    val circle = CatGlyphView(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(cat.cor)
            if (barOrganize) setStroke(dp(2), 0xFFFFFFFF.toInt())     // anel = modo organizar
        }
        icon = cat.icon                       // glifo desenhado em código (CatGlyphs)
        glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.64f; strokeUnits = 2.1f
        badge = hasSubs                       // pontinho: «tem subcategorias»
        contentDescription = cat.nome
        elevation = dp(2).toFloat()           // sombra suave = profundidade (Paulo 16:18:10)
        addTapRipple()
        setOnClickListener {
            if (barOrganize) { editCategoryByName(cat.nome); return@setOnClickListener }   // rede de segurança
            tapFeedback(it)
            if (hasSubs) { showSubPopup(it, cat); return@setOnClickListener }              // escolher a subcategoria
            // Grava (com a nota pendente, se houver) e mostra a pílula «Guardado».
            // Glow de borda branca 1 s SÓ quando a gravação é aceite.
            if (saveExpense(cat.nome)) {
                (it.background as? GradientDrawable)?.let { bg ->
                    bg.setStroke(dp(2), 0xFFFFFFFF.toInt())
                    it.postDelayed({ bg.setStroke(0, 0xFFFFFFFF.toInt()) }, 1000)
                }
                showCategoryTooltip(it, cat.nome)   // balão com o nome (Paulo 17:16:02)
            }
        }
        setOnLongClickListener {
            if (haptic) it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            // Entra no modo ORGANIZAR e o mesmo toque pode continuar em arrasto.
            // Largar NUNCA abre a edição (editar = tocar, já dentro do modo).
            enterOrganize()
            beginDrag()
            true
        }
    }
    slot.addView(circle, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))

    // O alvo do toque é a BOLA (filha do slot): o listener tem de ir nas duas vistas.
    val dragTouch = View.OnTouchListener { _, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startRawX = ev.rawX
                if (barOrganize) {
                    barDragging = true                       // o toque é NOSSO (sem gestos globais)
                    slot.parent?.requestDisallowInterceptTouchEvent(true)
                    scroll.requestDisallowInterceptTouchEvent(true)   // arrastar > deslizar a barra
                }
                barOrganize                                  // fora do modo: não consome (toque/long press/scroll normais)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!barOrganize && !dragging) false
                else {
                    // modo organizar: o arrasto começa ao mexer mais que o «slop» (sem long press)
                    if (!dragging && Math.abs(ev.rawX - startRawX) > ViewConfiguration.get(this).scaledTouchSlop) beginDrag()
                    if (dragging) {
                        // junto das bordas da barra, desliza-a para chegar às categorias escondidas
                        val sl = IntArray(2); scroll.getLocationOnScreen(sl)
                        if (ev.rawX < sl[0] + dp(40)) scroll.scrollBy(-dp(10), 0)
                        else if (ev.rawX > sl[0] + scroll.width - dp(40)) scroll.scrollBy(dp(10), 0)
                        val dx = ev.rawX - startRawX + (scroll.scrollX - startScrollX)
                        slot.translationX = dx
                        val w = slot.width.toFloat().coerceAtLeast(1f)
                        dragTo = (i + Math.round(dx / w)).coerceIn(0, catSlots.size - 1)
                        catSlots.forEachIndexed { j, other ->
                            if (other !== slot) other.translationX = when {
                                dragTo > i && j in (i + 1)..dragTo -> -w          // os vizinhos afastam-se
                                dragTo < i && j in dragTo until i -> w
                                else -> 0f
                            }
                        }
                        // para CIMA da barra = zona do caixote (largar aqui remove a categoria)
                        val barLoc = IntArray(2); actionBar?.getLocationOnScreen(barLoc)
                        val over = ev.rawY < barLoc[1] - dp(30)
                        if (over != overTrash) { overTrash = over; setTrashActive(over) }
                    }
                    true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val up = ev.actionMasked == MotionEvent.ACTION_UP
                when {
                    dragging -> {
                        // Largar depois de arrastar: SÓ move/grava a ordem (ou remove, no caixote).
                        // Nunca abre a edição.
                        dragging = false; barDragging = false
                        slot.parent?.requestDisallowInterceptTouchEvent(false)
                        val to = dragTo
                        val remove = up && overTrash
                        hideTrashZone()
                        organizeBanner?.visibility = View.VISIBLE
                        if (!remove && up && to != i) {
                            categories = moveTopLevel(categories, i, to)    // principais + as suas subs
                            saveCategories()                                // nova ordem na BASE ao largar
                        }
                        slot.post { refreshActionBar() }                    // refaz a barra: posições e escalas repostas
                        if (remove) askRemoveCategory(cat.nome)
                        true
                    }
                    barOrganize -> {
                        // Modo organizar + toque (sem arrastar) = EDITAR esta categoria
                        barDragging = false
                        if (up) editCategoryByName(cat.nome)
                        true
                    }
                    else -> false
                }
            }
            else -> barOrganize || dragging
        }
    }
    circle.setOnTouchListener(dragTouch)
    slot.setOnTouchListener(dragTouch)

    // vc74: alvo de toque = SLOT INTEIRO (qualquer pixel do quadrado) — delega nos listeners da bola.
    slot.setOnClickListener { circle.performClick() }
    slot.setOnLongClickListener { circle.performLongClick() }
    return slot
}

/** Abre a edição da categoria (índice na lista completa, que inclui as subcategorias). */
private fun MainActivity.editCategoryByName(nome: String) {
    val idx = categories.indexOfFirst { it.nome == nome }
    if (idx >= 0) showEditCategoryDialog(idx)
}

/** Remove uma categoria (e as suas subcategorias) do perfil ativo — depois de confirmar.
 * Os registos já gravados ficam intactos (guardam o nome da categoria). */
internal fun MainActivity.askRemoveCategory(nome: String) {
    val subs = childrenOf(categories, nome).size
    val msg = if (subs > 0) t(R.string.cat_remove_msg_subs, nome, subs) else t(R.string.cat_remove_msg, nome)
    uiConfirm(t(R.string.cat_remove_title), msg, t(R.string.ui_010), true) {
        categories = categories.filter { it.nome != nome && it.parent != nome }.toMutableList()
        saveCategories()
        refreshActionBar()
        editorGridBox?.let { fillEditorGrid(it) }   // editor aberto: a grelha atualiza
        toast(t(R.string.cat_removed))
    }
}

// ------------------------------------------------------------ modo organizar

/** Anel branco em todas as categorias (percorre a barra, incluindo o scroll). */
private fun MainActivity.ringCategories(v: View) {
    if (v is CatGlyphView) {
        (v.background as? GradientDrawable)?.setStroke(dp(2), 0xFFFFFFFF.toInt())   // as 3 ações não têm bola
        return
    }
    if (v is ViewGroup) for (k in 0 until v.childCount) ringCategories(v.getChildAt(k))
}

/** Entra no MODO ORGANIZAR sem refazer a barra (o toque em curso continua a funcionar). */
internal fun MainActivity.enterOrganize() {
    if (barOrganize) return
    barOrganize = true
    actionBar?.let { ringCategories(it) }
    showOrganizeBanner()
}

/** Sai do modo organizar («Concluir» ou «voltar»): tira a faixa e refaz a barra sem anéis. */
internal fun MainActivity.exitOrganize() {
    barOrganize = false
    barDragging = false
    organizeBanner?.let { contentBox.removeView(it) }
    organizeBanner = null
    hideTrashZone()
    refreshActionBar()
}

/** Centra [v] por cima da barra de categorias (depois de medida). */
private fun MainActivity.placeAboveBar(v: View) {
    v.post {
        val bar = actionBar ?: return@post
        val al = IntArray(2); bar.getLocationOnScreen(al)
        val cl = IntArray(2); contentBox.getLocationOnScreen(cl)
        v.translationX = ((contentBox.width - v.width) / 2).toFloat().coerceAtLeast(0f)
        v.translationY = (al[1] - cl[1] - v.height - dp(10)).toFloat().coerceAtLeast(0f)
    }
}

/** Faixa por cima da barra: «Organizar: arrasta para mover · toca para editar» + [Concluir]. */
private fun MainActivity.showOrganizeBanner() {
    organizeBanner?.let { contentBox.removeView(it) }
    val banner = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = uiRounded(0xF2323238.toInt(), 18)
        setPadding(dp(14), dp(6), dp(6), dp(6))
        elevation = dp(8).toFloat()
    }
    banner.addView(TextView(this).apply {
        text = t(R.string.organize_hint); textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
    })
    banner.addView(TextView(this).apply {
        text = t(R.string.organize_done); textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = uiRounded(UI_OK, 14)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setOnClickListener { exitOrganize() }
    }, LinearLayout.LayoutParams(WC, WC).apply { marginStart = dp(10) })
    contentBox.addView(banner, FrameLayout.LayoutParams(WC, WC))
    organizeBanner = banner
    placeAboveBar(banner)
}

/** Zona do CAIXOTE: aparece por cima da barra enquanto se arrasta uma categoria. */
private fun MainActivity.showTrashZone() {
    if (trashZone != null) return
    val zone = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        background = uiRounded(0xCCB3261E.toInt(), 22)
        setPadding(dp(16), 0, dp(18), 0)
        elevation = dp(8).toFloat(); alpha = 0.8f
    }
    zone.addView(CatGlyphView(this).apply {
        icon = CatGlyphs.TRASH; glyphColor = 0xFFFFFFFF.toInt(); glyphScale = 0.8f
    }, LinearLayout.LayoutParams(dp(28), dp(28)))
    zone.addView(TextView(this).apply {
        text = t(R.string.cat_trash_hint); textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
        setPadding(dp(8), 0, 0, 0)
    })
    contentBox.addView(zone, FrameLayout.LayoutParams(WC, dp(44)))
    trashZone = zone
    placeAboveBar(zone)
}

private fun MainActivity.setTrashActive(on: Boolean) {
    trashZone?.animate()?.alpha(if (on) 1f else 0.8f)?.scaleX(if (on) 1.08f else 1f)?.scaleY(if (on) 1.08f else 1f)?.setDuration(100)?.start()
}

private fun MainActivity.hideTrashZone() {
    trashZone?.let { contentBox.removeView(it) }
    trashZone = null
}

// ------------------------------------------------------------ subcategorias

internal fun MainActivity.dismissSubPopup() {
    subPopup?.let { contentBox.removeView(it) }
    subPopup = null
}

/** Popup rápido por cima da barra: a própria principal + as suas subcategorias. Escolher grava. */
private fun MainActivity.showSubPopup(anchor: View, parent: CatDef) {
    dismissSubPopup()
    val items = listOf(parent) + childrenOf(categories, parent.nome)
    val scrim = FrameLayout(this).apply { setOnClickListener { dismissSubPopup() } }   // toque fora fecha
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = uiRounded(0xF2232328.toInt(), 16)
        setPadding(dp(6), dp(6), dp(6), dp(6))
        elevation = dp(10).toFloat()
    }
    items.forEachIndexed { k, c ->
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(18), dp(6))
            addTapRipple()
            setOnClickListener {
                dismissSubPopup()
                if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (saveExpense(c.nome)) showCategoryTooltip(anchor, c.nome)
            }
        }
        row.addView(CatGlyphView(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c.cor) }
            icon = c.icon
            glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        row.addView(TextView(this).apply {
            text = if (k == 0) c.nome else "↳ " + c.nome
            textSize = 15f; setTextColor(0xFFFFFFFF.toInt()); setPadding(dp(12), 0, 0, 0)
        })
        panel.addView(row, LinearLayout.LayoutParams(WC, WC))
    }
    scrim.addView(panel, FrameLayout.LayoutParams(WC, WC))
    contentBox.addView(scrim, FrameLayout.LayoutParams(MP, MP))
    subPopup = scrim
    panel.post {
        val bar = actionBar ?: return@post
        val al = IntArray(2); bar.getLocationOnScreen(al)
        val an = IntArray(2); anchor.getLocationOnScreen(an)
        val cl = IntArray(2); contentBox.getLocationOnScreen(cl)
        val maxX = (contentBox.width - panel.width - dp(6)).coerceAtLeast(dp(6))
        panel.translationX = (an[0] - cl[0] + anchor.width / 2 - panel.width / 2).coerceIn(dp(6), maxX).toFloat()
        panel.translationY = (al[1] - cl[1] - panel.height - dp(6)).toFloat().coerceAtLeast(0f)
    }
}

/**
 * Balão do long press (Paulo 16:18:10): pílula escura ancorada ligeiramente
 * ACIMA do ícone premido — nunca na base do ecrã nem sobre o teclado.
 * Posição calculada no código a partir das coordenadas reais do ícone
 * (Toast.setGravity seria ignorado no target atual). Auto-esconde em 1,5 s.
 */
internal fun MainActivity.showAnchorTip(anchor: View, text: String) {
    tipView?.let { contentBox.removeView(it) }; tipView = null
    tipHandler.removeCallbacksAndMessages(null)
    val tip = TextView(this).apply {
        this.text = text; textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = GradientDrawable().apply { setColor(0xE6323232.toInt()); cornerRadius = dp(12).toFloat() }
        elevation = dp(6).toFloat()
    }
    contentBox.addView(tip, FrameLayout.LayoutParams(WC, WC))
    tipView = tip
    tip.post {
        val al = IntArray(2); anchor.getLocationOnScreen(al)
        val cl = IntArray(2); contentBox.getLocationOnScreen(cl)
        val x = (al[0] + anchor.width / 2 - cl[0] - tip.width / 2).coerceIn(dp(6), contentBox.width - tip.width - dp(6))
        val y = (al[1] - cl[1] - tip.height - dp(6)).coerceAtLeast(dp(4))
        tip.translationX = x.toFloat(); tip.translationY = y.toFloat()
        tip.alpha = 0f; tip.animate().alpha(1f).setDuration(120).start()
    }
    tipHandler.postDelayed({ if (tipView === tip) { contentBox.removeView(tip); tipView = null } }, 1500)
}

/** Tooltip do nome da categoria (Paulo 17:16:02): balão escuro com texto branco
 * e seta a apontar para o ícone, ANCORADO ACIMA dele, no espaço entre a lista
 * e a barra — não tapa o teclado (abaixo) nem a pílula «Guardado» (topo).
 * Só aparece em gravação ACEITE (dentro do if saveExpense) — nunca confirma
 * falha nem dispara insert duplo; Lápis e «+» não têm balão.
 * Auto-dispensa em 1,8 s (janela pedida 1,5–2 s). Sem recursos novos (a seta é
 * um quadrado rodado 45°) para manter os IDs estáveis dos ícones na base. */
internal fun MainActivity.showCategoryTooltip(anchor: View, nome: String) {
    catTooltip?.let { contentBox.removeView(it) }; catTooltip = null
    val cor = 0xE6121216.toInt()
    val bubble = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        elevation = dp(6).toFloat()
        addView(TextView(this@showCategoryTooltip).apply {
            // COMPACTO (Paulo 17:50:07): fonte menor + padding mínimo para não
            // tapar o valor da última moeda; seta continua ligada ao ícone.
            // Nomes longos: largura máxima + ellipsize (acessibilidade).
            text = nome; textSize = 12f; setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { setColor(cor); cornerRadius = dp(8).toFloat() }
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = contentBox.width - dp(16)
        }, LinearLayout.LayoutParams(WC, WC))
        addView(View(this@showCategoryTooltip).apply {
            background = GradientDrawable().apply { setColor(cor) }
            rotation = 45f                      // quadrado rodado = seta a apontar para o ícone
        }, LinearLayout.LayoutParams(dp(7), dp(7)).apply { topMargin = -dp(3) })
    }
    contentBox.addView(bubble, FrameLayout.LayoutParams(WC, WC))
    catTooltip = bubble
    bubble.post { positionCatTooltip(anchor) }
    // Esbate a partir de 1,8 s e REMOVE aos 2,0 s — janela pedida (1,5–2 s).
    // Handler do main looper (como a pílula «Guardado»): View.postDelayed de uma
    // view ainda não anexada pode ficar retido; aqui a remoção é garantida e não
    // depende do callback da animação.
    snackHandler.postDelayed({ if (catTooltip === bubble) bubble.animate().alpha(0f).setDuration(200).start() }, 1800)
    snackHandler.postDelayed({
        if (catTooltip === bubble) { contentBox.removeView(bubble); catTooltip = null }
    }, 2000)
}

/** Posiciona o balão COMPACTO (Paulo 17:50:07) por soma da árvore até ao
 * contentBox (equivale a getLocationOnScreen relativo no dispositivo; não
 * depende de janela e é testável). NUNCA tapa o numeral da última moeda:
 * se o balão cruzar horizontalmente o valor da última linha, desce o mínimo
 * necessário para libertar os glifos (fundo do texto = fundo da vista −
 * descida da fonte); a seta continua ligada ao ícone (pode sobrepor-lhe o
 * topo até 6dp). Sem cruzamento horizontal mantém-se 3dp acima do ícone. */
internal fun MainActivity.positionCatTooltip(anchor: View) {
    val bubble = catTooltip ?: return
    fun treeX(v: View): Float {
        var t = 0f; var c: View? = v
        while (c != null && c != contentBox) { val u: View = c!!; t += u.left + u.translationX; c = u.parent as? View }
        return t
    }
    fun treeY(v: View): Float {
        var t = 0f; var c: View? = v
        while (c != null && c != contentBox) { val u: View = c!!; t += u.top + u.translationY; c = u.parent as? View }
        return t
    }
    val cx = treeX(anchor) + anchor.width / 2f
    val top = treeY(anchor)
    bubble.translationX = (cx - bubble.width / 2f)
        .coerceIn(dp(4).toFloat(), (contentBox.width - bubble.width - dp(4)).coerceAtLeast(dp(4)).toFloat())
    var ty = top - bubble.height - dp(3).toFloat()
    val ultima = amountViews.lastOrNull()
    if (ultima != null) {
        // A vista do valor é WRAP_CONTENT sem padding → a largura da vista É o
        // span dos glifos (col sem gravity → alinhado à esquerda). Só desce
        // quando o balão cobre mesmo o texto.
        val gL = treeX(ultima) + ultima.totalPaddingLeft
        val gR = treeX(ultima) + ultima.width - ultima.totalPaddingRight
        val bL = bubble.translationX; val bR = bL + bubble.width
        if (bR > gL && bL < gR) {   // cruzamento horizontal com o numeral
            val txtBottom = treeY(ultima) + ultima.height - ultima.paint.descent()
            ty = ty.coerceAtLeast(txtBottom + dp(2))
                .coerceAtMost(top - bubble.height + dp(6))   // seta sempre ligada
        }
    }
    bubble.translationY = ty.coerceAtLeast(dp(4).toFloat())
    // CORREÇÃO (bug 21:14, ronda visual): nas categorias das pontas o balão é
    // clampado à margem e a seta (filha centrada) ficava a apontar para o
    // ícone errado (desvio medido: 99px). A seta compensa o clamp e fica
    // SEMPRE centrada no ícone-âncora (contrato Paulo 17:50:07), sem sair
    // do corpo do balão.
    val seta = (bubble as? ViewGroup)?.getChildAt(1)
    if (seta != null && bubble.width > 0 && seta.width > 0) {
        val desvio = cx - (bubble.translationX + bubble.width / 2f)
        val lim = (bubble.width - seta.width) / 2f - dp(4)
        seta.translationX = if (lim > 0) desvio.coerceIn(-lim, lim) else 0f
    }
    bubble.alpha = 0f
    bubble.animate().alpha(1f).setDuration(150).start()
}
