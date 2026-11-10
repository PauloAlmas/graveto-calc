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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * ActionBarComponent — a barra dos 9 ícones (ATIVA desde vc33).
 *
 * Barra #1E1E1E com 9 ícones circulares, geometria viva: slots weight=1,
 * diâmetro responsivo min(slot,barra 45dp)−6dp (folga 3dp/lado), sombra
 * elevation 2dp, glifos escuros #1B1E24 (tint; vectores brancos intactos),
 * bounce 0,2s no toque e glow de borda branca 1s só em gravação aceite.
 * Largura da barra = largura do teclado (ambos MATCH_PARENT).
 *
 * Categorias: CategoriesModel (SharedPreferences) — o defeito é EXATAMENTE a
 * lista aprovada, a UI fica igual até à 1.ª edição. Slots 0-6 = primeiras 7
 * categorias (ordem editável); 7 = Lápis → modal «Adicionar nota»; 8 = «+»
 * sem ação de toque (o «+» verde pedido vive dentro do editor).
 * MODO ORGANIZAR (08-11, substitui o «arrastar + editar ao largar», que se confundia):
 *  - Fora do modo: tocar numa categoria GRAVA a despesa (como sempre).
 *  - LONG PRESS numa categoria entra no modo ORGANIZAR (anel branco em todas + faixa
 *    «Organizar: arrasta para mover · toca para editar [Concluir]»). O mesmo toque pode
 *    continuar logo em arrasto. Largar depois de arrastar SÓ move: nunca abre a edição.
 *  - Dentro do modo: ARRASTAR move (os vizinhos afastam-se; ao largar a ordem fica gravada
 *    na base) e TOCAR abre a folha de EDIÇÃO (nome, cor, ícone). Tocar não grava despesas.
 *  - «Concluir» (ou «voltar») sai do modo. Nas 3 ações (Lápis/grelha/+) o long press
 *    mantém o editor geral (vc73).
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
    actionBar?.let { it.removeAllViews(); fillActionBar(it) }
}

private fun MainActivity.fillActionBar(bar: LinearLayout) {
    val catSlots = ArrayList<FrameLayout>()   // só os slots de CATEGORIA (índice = posição no modelo)
    bar.clipChildren = false
    for (i in 0 until 10) {   // 7 categorias + Lápis + ⊞ (Todas) + «+» (Nova categoria) — Paulo 06-11
        // Slots 0-6: primeiras 7 categorias do modelo (ordem editável no editor);
        // 7 = Lápis (nota), 8 = «+» (o «+» verde pedido vive DENTRO do editor).
        // 065: divisor vertical ténue separa as 7 CATEGORIAS das 3 AÇÕES.
        if (i == 7) {
            bar.addView(View(this).apply { setBackgroundColor(0x33FFFFFF) },
                LinearLayout.LayoutParams(dp(1), MP).apply {
                    setMargins(dp(3), dp(9), dp(3), dp(9))
                })
        }
        val cat = if (i < 7) categories.getOrNull(i) else null
        val slot = FrameLayout(this)
        var dragging = false     // a arrastar ESTA categoria agora
        var startRawX = 0f
        var dragTo = i
        fun beginDrag() {        // «levanta» o ícone; os gestos globais ficam desligados (barDragging)
            dragging = true; dragTo = i; barDragging = true
            slot.parent?.requestDisallowInterceptTouchEvent(true)
            slot.translationZ = dp(6).toFloat()
            slot.animate().scaleX(1.18f).scaleY(1.18f).setDuration(120).start()
        }
        val circle = CatGlyphView(this).apply {
            addTapRipple()
            when {
                cat != null -> {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(cat.cor)
                        if (barOrganize) setStroke(dp(2), 0xFFFFFFFF.toInt())     // anel = modo organizar
                    }
                    icon = cat.icon                       // glifo desenhado em código (CatGlyphs)
                    glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.64f; strokeUnits = 2.1f
                    contentDescription = cat.nome
                    setOnClickListener {
                        if (barOrganize) { showEditCategoryDialog(i); return@setOnClickListener }   // rede de segurança
                        if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        // Bounce 0,2 s: feedback físico do toque, aconteça ou não gravação.
                        it.animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction {
                            it.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                        }.start()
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
                }
                i == 7 -> {
                    // 065 (Paulo 06-11 02:18): ações FLAT — sem bola viva; glifo claro
                    background = null
                    icon = R.drawable.ic_cat_pencil
                    glyphColor = 0xFFE8E8EC.toInt(); glyphScale = 0.72f
                    contentDescription = t(R.string.ui_000)
                    setOnClickListener {
                        if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        it.animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction {
                            it.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                        }.start()
                        showNoteDialog()        // modal «Adicionar nota» (Paulo 16:33:58)
                    }
                }
                i == 8 -> { // ⊞ grelha: TODAS as categorias; toque numa grava e fecha (Paulo 06-11: ícone de grelha)
                    background = null   // 065: flat
                    icon = R.drawable.ic_cat_zgrid
                    glyphColor = 0xFFE8E8EC.toInt(); glyphScale = 0.72f
                    contentDescription = t(R.string.ui_001)
                    setOnClickListener {
                        if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        it.animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction {
                            it.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                        }.start()
                        openAllCategoriesSheet()
                    }
                }
                else -> { // i == 9: «+» significa ADICIONAR — abre direto a folha «Nova categoria» (Paulo 06-11)
                    background = null   // 065: flat (deixa de ser bola verde viva)
                    icon = R.drawable.ic_cat_plus
                    glyphColor = 0xFFE8E8EC.toInt(); glyphScale = 0.72f
                    contentDescription = t(R.string.ui_002)
                    setOnClickListener {
                        if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        it.animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction {
                            it.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                        }.start()
                        openNewCategorySheet()
                    }
                }
            }
            // Glifo ESCURO sobre as bolas vivas (contraste garantido); nas 3 AÇÕES flat
            // (sem bola) o glifo é claro para se ler sobre a barra #1E1E1E (cores acima).
            if (cat != null) {
                elevation = dp(2).toFloat()   // sombra suave = profundidade (Paulo 16:18:10)
            }
            // vc73: LONG PRESS num ícone de CATEGORIA abre a folha de EDIÇÃO
            // dessa categoria (cor/ícone pré-selecionados; sem campo de nome —
            // renomear quebraria os registos do Histórico, que guardam o nome).
            // Nas 3 ações (Lápis/grelha/+) mantém o editor geral de categorias.
            setOnLongClickListener {
                if (haptic) it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (i < 7 && cat != null) {
                    // Categoria: entra no modo ORGANIZAR e o mesmo toque pode continuar em arrasto.
                    // Largar NUNCA abre a edição (editar = tocar, já dentro do modo).
                    enterOrganize()
                    beginDrag()
                } else openCategoryEditor()
                true
            }
        }
        // Tamanho inicial; o diâmetro REAL é ajustado ao layout (listener abaixo).
        slot.addView(circle, FrameLayout.LayoutParams(dp(43), dp(43), Gravity.CENTER))
        if (cat != null) catSlots.add(slot)
        if (cat != null) {
            // O alvo do toque é a BOLA (filha do slot): o listener tem de ir nas duas vistas.
            val dragTouch = View.OnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawX = ev.rawX
                        if (barOrganize) barDragging = true   // modo organizar: o toque é NOSSO (sem gestos globais)
                        barOrganize                           // fora do modo: não consome (toque/long press normais)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!barOrganize && !dragging) false
                        else {
                            val dx = ev.rawX - startRawX
                            // modo organizar: o arrasto começa ao mexer mais que o «slop» (sem long press)
                            if (!dragging && Math.abs(dx) > ViewConfiguration.get(this).scaledTouchSlop) beginDrag()
                            if (dragging) {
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
                            }
                            true
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val up = ev.actionMasked == MotionEvent.ACTION_UP
                        when {
                            dragging -> {
                                // Largar depois de arrastar: SÓ move/grava a ordem. Nunca abre a edição.
                                dragging = false; barDragging = false
                                slot.parent?.requestDisallowInterceptTouchEvent(false)
                                val to = dragTo
                                if (up && to != i && i in categories.indices && to in categories.indices) {
                                    val c = categories.removeAt(i)
                                    categories.add(to, c)
                                    saveCategories()                    // nova ordem na BASE ao largar
                                }
                                slot.post { refreshActionBar() }        // refaz a barra: posições e escalas repostas
                                true
                            }
                            barOrganize -> {
                                // Modo organizar + toque (sem arrastar) = EDITAR esta categoria
                                barDragging = false
                                if (up && i in categories.indices) showEditCategoryDialog(i)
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
        }
        // vc74: alvo de toque = SLOT INTEIRO (qualquer pixel do quadrado:
        // ícone, texto, espaço em branco) — delega nos listeners da bola.
        slot.setOnClickListener { circle.performClick() }
        slot.setOnLongClickListener { circle.performLongClick() }
        // Ícone máximo DENTRO do slot em QUALQUER largura, com folga de 3dp por lado
        // (Paulo 16:18:10). Recalcula em cada mudança de layout.
        val folga = dp(6)
        // Sem clipping da sombra: slot e barra não cortam o desenho fora dos limites.
        slot.clipChildren = false; slot.clipToPadding = false
        slot.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val d = minOf(v.width, v.height) - folga
            if (d > 0) {
                val lp = circle.layoutParams as FrameLayout.LayoutParams
                if (lp.width != d || lp.height != d) { lp.width = d; lp.height = d; circle.layoutParams = lp }
                circle.pivotX = d / 2f; circle.pivotY = d / 2f   // bounce centrado
            }
        }
        bar.addView(slot, LinearLayout.LayoutParams(0, MP, 1f))
    }
}

/** Entra no MODO ORGANIZAR sem refazer a barra (o toque em curso continua a funcionar). */
internal fun MainActivity.enterOrganize() {
    if (barOrganize) return
    barOrganize = true
    actionBar?.let { bar ->
        for (k in 0 until bar.childCount) {
            val slot = bar.getChildAt(k)
            if (slot is FrameLayout && slot.childCount > 0) {
                // só as categorias têm bola (GradientDrawable); as 3 ações são «flat»
                ((slot.getChildAt(0).background) as? GradientDrawable)?.setStroke(dp(2), 0xFFFFFFFF.toInt())
            }
        }
    }
    showOrganizeBanner()
}

/** Sai do modo organizar («Concluir» ou «voltar»): tira a faixa e refaz a barra sem anéis. */
internal fun MainActivity.exitOrganize() {
    barOrganize = false
    barDragging = false
    organizeBanner?.let { contentBox.removeView(it) }
    organizeBanner = null
    refreshActionBar()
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
    banner.post {
        val bar = actionBar ?: return@post
        val al = IntArray(2); bar.getLocationOnScreen(al)
        val cl = IntArray(2); contentBox.getLocationOnScreen(cl)
        banner.translationX = ((contentBox.width - banner.width) / 2).toFloat().coerceAtLeast(0f)
        banner.translationY = (al[1] - cl[1] - banner.height - dp(8)).toFloat().coerceAtLeast(0f)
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
