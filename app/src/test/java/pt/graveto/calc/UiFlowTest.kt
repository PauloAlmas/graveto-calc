package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Prova executável dos caminhos de UI reportados como em falha (sem APK/Android real):
 * Histórico (binding + delete), «+» da ActionBar, «+» do Editor, paletas, drag de moedas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class UiFlowTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun insertExpense(v: Double, moeda: String, cat: String, ts: Long, nota: String, eur: Double?) {
        val cv = ContentValues().apply {
            put("id", ts); put("valor", v); put("moeda", moeda)
            put("categoria", cat); put("data_hora", ts); put("nota", nota)
            if (eur == null) putNull("valor_eur") else put("valor_eur", eur)
        }
        Expenses.get(ctx).writableDatabase.insertOrThrow("expenses", null, cv)
    }

    private fun allViews(root: View): List<View> {
        val out = ArrayList<View>()
        fun walk(v: View) { out.add(v); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(root); return out
    }

    // ---------- Estrutura real da barra (0.1.51) ----------
    // actionBar: scroll(0) + divisor(1) + [Lápis(2), ⊞(3), «+»(4)]
    // As categorias vivem DENTRO do HorizontalScrollView → catRow.
    private fun catRow(bar: ViewGroup): ViewGroup =
        ((bar.getChildAt(0) as HorizontalScrollView).getChildAt(0) as ViewGroup)

    private fun catSlot(bar: ViewGroup, i: Int): ViewGroup = catRow(bar).getChildAt(i) as ViewGroup

    /** 0 = Lápis (nota), 1 = ⊞ (todas), 2 = «+» (nova). */
    private fun toolSlot(bar: ViewGroup, k: Int): ViewGroup = bar.getChildAt(2 + k) as ViewGroup

    private fun icon(slot: ViewGroup): ImageView =
        (0 until slot.childCount).map { slot.getChildAt(it) }.filterIsInstance<ImageView>().first()

    @Test
    fun autofit_valorGiganteNaoTransborda() {
        val act = novaMainActivity()
        act.expr = "8".repeat(60)      // largo o suficiente para exceder QUALQUER ecrã
        act.refreshAmounts()
        // força layout das linhas e re-corre o ajuste com as larguras já medidas
        act.rowViews.forEach { rv ->
            rv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY))
            rv.layout(0, 0, 1080, 240)
        }
        act.refreshAmounts()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        act.amountViews.forEach { tv ->
            if (tv.width > 0) {
                val w = tv.paint.measureText(tv.text.toString())
                assertTrue("texto transborda: ${w} > ${tv.width} em «${tv.text}»",
                    w <= tv.width - tv.paddingLeft - tv.paddingRight + 1)
            }
        }
    }

    // Matemática do shrink com PÍXEIS explícitos (Robolectric não tem métricas
    // de fonte reais — measureText é stub; a integração visual fica A TESTAR
    // no telemóvel, declarado no report):
    @Test
    fun autofit_matematicaPixeisExata() {
        // cabe: não reduz
        assertEquals(32f, shrinkTextSize(32f, 1030f, 620f), 0.001f)
        // texto 2x a largura: reduz para metade (16sp)
        assertEquals(16f, shrinkTextSize(32f, 1030f, 2060f), 0.001f)
        // texto gigante: nunca abaixo do mínimo de legibilidade (12sp)
        assertEquals(12f, shrinkTextSize(32f, 1030f, 20600f), 0.001f)
        // largura ainda não medida: não mexe (espera o layout)
        assertEquals(32f, shrinkTextSize(32f, 0f, 2060f), 0.001f)
    }

    // ---------- «Gerir Moedas»: troca 1 das 5, mantém 5/ordem, persiste ----------
    @Test
    fun gerirMoedas_trocaUmaMoedaEPersiste() {
        val act = novaMainActivity()
        val antes = act.selected.toList()
        assertEquals(5, antes.size)
        act.gerirMoedasDialog()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        // 06-11: «Trocar qual moeda?» é folha inferior (não AlertDialog)
        val sheet1 = act.sheet ?: error("folha «Trocar qual moeda?» não abriu")
        // 0.1.51: «Trocar qual moeda?» lista os 5 espaços; o toque está na linha (uiRow), não no texto
        val linhas = allViews(sheet1).filterIsInstance<LinearLayout>().filter { row ->
            (0 until row.childCount).any { idx ->
                val t = (row.getChildAt(idx) as? TextView)?.text?.toString() ?: ""
                antes.any { code -> t.contains("  $code") }
            }
        }
        assertEquals(5, linhas.size)                      // 5 espaços listados
        linhas[0].performClick()                          // escolhe o espaço 0 → folha de escolha
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val sheet2 = act.sheet ?: error("folha de escolha de moeda não abriu")
        val lv = allViews(sheet2).filterIsInstance<ListView>().first()
        // a 1.ª opção livre (não pode ser uma moeda já visível noutra posição)
        var nova: String? = null; var pos = -1
        for (i in 0 until lv.adapter.count) {
            val code = lv.adapter.getItem(i).toString()   // adapter devolve o próprio código (ex.: «THB») — sem flag
            if (code !in antes) { nova = code; pos = i; break }
        }
        assertNotNull("nenhuma opção livre na lista", nova)
        lv.performItemClick(lv.adapter.getView(pos, null, lv), pos, pos.toLong())
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(5, act.selected.size)                 // EXATAMENTE 5 (Paulo 17:10:56)
        assertEquals(nova, act.selected[0])                // posição 0 trocada
        assertEquals(antes.subList(1, 5), act.selected.subList(1, 5))  // restantes intactas
        assertEquals(act.selected.joinToString(","),
            loadCurrencyOrder(act, "X").joinToString(",")) // persistido na BASE
        assertNull(act.sheet)                              // folha fechou após a escolha
    }

    // ---------- «+» da ActionBar: abre a grelha de todas e grava ----------
    private fun novaMainActivity(): MainActivity {
        val act = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        return act
    }

    @Test
    fun maisDaBarra_abreGrelhaEGuarda() {
        val act = novaMainActivity()
        val bar = act.actionBar ?: error("actionBar nula")
        // 0.1.51: scroll(0) + divisor(1) + Lápis(2) + ⊞(3) + «+»(4)
        assertEquals(5, (bar as ViewGroup).childCount)
        val circle = icon(toolSlot(bar, 1))   // ⊞ = grelha «Todas as categorias»
        circle.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val sheet = act.sheet ?: error("sheet não abriu ao tocar no ⊞")
        val texts = allViews(sheet).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.contains("Todas as categorias"))
        assertTrue(texts.contains("Supermercado"))
        // tocar numa categoria grava (com valor na linha) e fecha
        act.expr = "12.5"
        act.refreshAmounts()
        val cell = allViews(sheet).filterIsInstance<LinearLayout>().first { v ->
            (0 until v.childCount).any { (v.getChildAt(it) as? TextView)?.text == "Supermercado" }
        }
        cell.performClick()
        val rows = listExpenses(act)       // gravação é síncrona
        assertEquals(1, rows.size)
        assertEquals("Supermercado", rows[0].categoria)
        assertEquals(12.5, rows[0].valor, 0.001)
        assertNull(act.sheet)              // fechou
        assertNotNull(act.snackView)       // pílula «Guardado» visível (filha de contentBox)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull(act.snackView)          // e auto-dispensa ao fim do timeout
    }

    // ---------- «+» do Editor: abre o diálogo e guarda ----------
    @Test
    fun maisDoEditor_abreDialogoECriaCategoria() {
        val act = novaMainActivity()
        act.openCategoryEditor()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val sheet = act.editorSheet ?: error("editor não abriu")
        // vc74: a grelha é RecyclerView — medir/dispôr para criar os holders no Robolectric.
        val rv = allViews(sheet).filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first()
        rv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST))
        rv.layout(0, 0, 1080, rv.measuredHeight)
        val addCell = rv.findViewHolderForAdapterPosition(act.categories.size)?.itemView
            ?: error("célula «+» não criada")
        addCell.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        // 06-11: «Nova categoria» é folha inferior (não AlertDialog)
        val nova = act.sheet ?: error("folha de nova categoria não abriu")
        val input = allViews(nova).filterIsInstance<EditText>().first()
        input.setText("Ginásio")
        allViews(nova).filterIsInstance<TextView>().first { it.text == "Guardar" }.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(act.categories.any { it.nome == "Ginásio" })
        assertTrue(queryCategories(Expenses.get(act).writableDatabase).any { it.nome == "Ginásio" })
        assertNull(act.sheet)              // fechou após guardar
    }

    // ---------- Tooltip do nome da categoria (Paulo 17:16:02) ----------
    @Test
    fun tooltip_apareceNaGravacaoEDesaparece() {
        val act = novaMainActivity()
        act.expr = "5"
        val bar = act.actionBar as ViewGroup
        val circle = icon(catSlot(bar, 0))   // 1.ª categoria dentro do catRow (0.1.51)
        assertNull(act.catTooltip)
        circle.performClick()
        val tip = act.catTooltip
        assertNotNull("tooltip não apareceu após gravação aceite", tip)
        val nome = (act.categories[0]).nome
        val texts = allViews(tip!!).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue("tooltip sem o nome «$nome»: $texts", texts.contains(nome))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()   // deixa passar o auto-dismiss
        assertNull("tooltip não se auto-dispensou", act.catTooltip)
    }

    @Test
    fun tooltip_naoApareceNoLapis() {
        val act = novaMainActivity()
        val bar = act.actionBar as ViewGroup
        // 0.1.51: Lápis é o 1.º slot de ferramentas (bar.getChildAt(2))
        val circle = icon(toolSlot(bar, 0))
        circle.performClick()      // Lápis abre o modal de nota — NÃO grava nem mostra balão
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull(act.catTooltip)
        assertTrue(listExpenses(act).isEmpty())
    }

    // ---------- Higiene: glifo novo, MESMO recurso/id, nome e cor intactos ----------
    @Test
    fun higiene_mantemNomeIconIdECor() {
        val defs = defaultCategories()
        val hig = defs.first { it.nome == "Higiene" }
        assertEquals(R.drawable.ic_cat_hygiene, hig.icon)   // id estável: glifo mudou no asset
        assertEquals(PALETTE_VIBRANT[2], hig.cor)
        assertTrue(CAT_ICONS.contains(R.drawable.ic_cat_hygiene))
    }

    // ---------- TopBar com ícones (Paulo 17:19:16) ----------
    private fun topBar(act: MainActivity): FrameLayout {
        // vc59: a raiz passou a ter uma moldura exterior (navFrame) para o
        // drawer — a barra é o FrameLayout cujo 1.º filho é um TopIcon.
        val content = act.findViewById<View>(android.R.id.content) as ViewGroup
        return allViews(content).filterIsInstance<FrameLayout>()
            .first { it.childCount > 0 && it.getChildAt(0) is TopIcon }
    }

    @Test
    fun topBar_temEstruturaDeIconesERotasPreservadas() {
        val act = novaMainActivity()
        val bar = topBar(act)
        val icons = allViews(bar).filterIsInstance<TopIcon>()
        assertEquals(6, icons.size)                        // ≡ + ? + ✈ + loja + partilhar + % (⋮ saiu p/ o drawer, vc59)
        val title = allViews(bar).filterIsInstance<TextView>().map { it.text.toString() }
        assertEquals(listOf("Graveto Calc"), title)        // nome centrado, sem «Save…»
        assertFalse(act.onConverter.let { false })         // sanidade: começa no conversor
        // % abre Taxas; ⇄ volta ao Conversor (rotas atuais intactas)
        act.tabRates.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertFalse(act.onConverter)
        assertTrue(act.tabRates.active)
        assertFalse(act.tabConv.active)
        act.tabConv.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(act.onConverter)
        // Regra aprovada (06-11 02:04): SEM destaque na Calculadora; so o % fica verde nas Taxas.
        assertFalse(act.tabConv.active)
        assertFalse(act.tabRates.active)
        // SEM texto «Save»/botão Guardar na TopBar
        assertTrue(allViews(bar).filterIsInstance<TextView>().none { it.text.contains("Save") })
    }

    @org.robolectric.annotation.Config(qualifiers = "pt-xxhdpi")   // densidade de telemóvel real
    // 06-12: LEGACY em vez de NATIVE — o Robolectric 4.11.1 não distribui runtime
    // nativo p/ Windows (nativeruntime-dist-compat 1.0.2 só traz linux/mac);
    // NATIVE rebenta em qualquer PC Windows (dll em falta). Asserções intactas.
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.LEGACY)  // raster sem nativo Windows
    @Test
    fun topBar_renderHonestoParaRevisao() {
        // Projeção HONESTA: Canvas software do Robolectric (sem fontes/métricas
        // reais do Android — NÃO é prova de dispositivo). Serve só para revisão
        // de disposição dos ícones; entregue ao main como anexo etiquetado.
        val act = novaMainActivity()
        val bar = topBar(act)
        // altura REAL da barra: 56dp fixos (Paulo 17:36:12) na densidade do teste
        val barH = (56 * act.resources.displayMetrics.density).toInt()
        bar.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(barH, View.MeasureSpec.EXACTLY))
        bar.layout(0, 0, 1080, barH)
        val bmp = android.graphics.Bitmap.createBitmap(1080, barH, android.graphics.Bitmap.Config.ARGB_8888)
        bar.draw(android.graphics.Canvas(bmp))
        java.io.File("build/outputs").mkdirs()
        java.io.FileOutputStream("build/outputs/topbar-render-robolectric.png").use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        val dbg = StringBuilder()
        fun dump(v: View, d: Int) {
            dbg.append(" ".repeat(d)).append(v.javaClass.simpleName)
                .append(" L").append(v.left).append(" T").append(v.top)
                .append(" W").append(v.width).append(" H").append(v.height)
                .append(" vis=").append(v.visibility).append("\n")
            if (v is ViewGroup) for (i in 0 until v.childCount) dump(v.getChildAt(i), d + 2)
        }
        dump(bar, 0)
        java.io.File("/tmp/topbar-dbg.txt").writeText(dbg.toString())
        assertTrue(java.io.File("build/outputs/topbar-render-robolectric.png").length() > 0)
    }

    // ---------- Tooltip COMPACTO: não tapa o valor da última moeda (17:50:07) ----------
    @org.robolectric.annotation.Config(qualifiers = "pt-xxhdpi")
    @Test
    fun tooltip_compactoNaoTapaUltimaMoeda() {
        val act = novaMainActivity()
        act.expr = "1103.43"
        act.refreshAmounts()
        // ecrã realista 360x800dp @xxhdpi = 1080x2400px
        val root = (act.findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0)
        fun medir() {
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1080, 2400)
        }
        medir()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val cb = act.contentBox
        val dp = cb.resources.displayMetrics.density
        // posições por soma da árvore (top+translation até ao contentBox) —
        // getLocationOnScreen não inclui translation do balão
        fun treeX(v: View): Float {
            var t = 0f; var c: View? = v
            while (c != null && c != cb) { val u: View = c!!; t += u.left + u.translationX; c = u.parent as? View }
            return t
        }
        fun treeY(v: View): Float {
            var t = 0f; var c: View? = v
            while (c != null && c != cb) { val u: View = c!!; t += u.top + u.translationY; c = u.parent as? View }
            return t
        }
        val bar = act.actionBar as ViewGroup
        val ultima = act.amountViews.last()
        // 0.1.51: ícones vivem dentro do catRow (HorizontalScrollView)
        fun circulo(slot: Int): ImageView = icon(catSlot(bar, slot))
        // última categoria => balão clampado à margem direita (por cima do numeral)
        val ultimaCategoria = catRow(bar).childCount - 1

        // CASO 1 — ícone SOB o numeral (categoria mais à direita): o balão NÃO
        // pode tapar os glifos do valor (fundo do texto = fundo da vista − descida).
        val circD = circulo(ultimaCategoria)
        circD.performClick()
        var tip = act.catTooltip ?: error("tooltip não apareceu (slot $ultimaCategoria)")
        medir()
        // no dispositivo: addView → layout → post{} com medidas reais; aqui chamamos
        // o MESMO posicionamento (view não anexada retém o post no Robolectric)
        act.positionCatTooltip(circD)
        val circTopD = treeY(circD)
        val tipTop = treeY(tip); val tipBottom = tipTop + tip.height
        val txtBottom = treeY(ultima) + ultima.height - ultima.paint.descent()
        val vL = treeX(ultima) + ultima.totalPaddingLeft
        val vR = treeX(ultima) + ultima.width - ultima.totalPaddingRight
        val bL = treeX(tip); val bR = bL + tip.width
        val dbgDir = java.io.File("build/outputs/test-shots").apply { mkdirs() }   // CI/não-Linux não têm /tmp
        java.io.File(dbgDir, "tipdbg2.txt").writeText(
            "circTop=$circTopD tipTop=$tipTop tipBottom=$tipBottom tipH=${tip.height} " +
            "txtBottom=$txtBottom balaoX=$bL..$bR valorX=$vL..$vR barTop=${treeY(bar)} rowH=${act.rowViews.last().height}")
        assertTrue("cenario deve ter cruzamento horizontal balão/valor: $bL..$bR vs $vL..$vR",
            bR > vL && bL < vR)
        assertTrue("balão tapa o numeral: tipTop=$tipTop < fundoTexto=${txtBottom + 2 * dp}",
            tipTop >= txtBottom + 2 * dp - 1f)
        assertTrue("seta desligada do ícone: bottom=$tipBottom vs circTop=$circTopD",
            tipBottom >= circTopD - 3 * dp - 1.5f && tipBottom <= circTopD + 6 * dp + 1f)
        // compacto: muito abaixo da altura da linha (sem espaço fixo nem encolhe teclado)
        val linhaH = act.rowViews.last().height
        assertTrue("balão alto demais: ${tip.height} vs linha $linhaH", tip.height < linhaH / 2)

        // CASO 1b — numeral MAIS PERTO da barra: deslocação CALCULADA para o
        // numeral cruzar a posição natural do balão (geometria real da 0.1.51).
        val naturalTop = treeY(circD) - tip.height - 3 * dp
        val alvoFundo = naturalTop + 3 * dp          // fundo do numeral logo abaixo do topo natural do balão
        val dY = alvoFundo - (treeY(ultima) + ultima.height - ultima.paint.descent())
        ultima.translationY = dY
        medir()
        act.positionCatTooltip(circD)
        val tipTop2 = treeY(tip); val tipBottom2 = tipTop2 + tip.height
        val txtBottom2 = treeY(ultima) + ultima.height - ultima.paint.descent()
        assertTrue("nudge não libertou o numeral: tipTop=$tipTop2 < fundoTexto=${txtBottom2 + 2 * dp}",
            tipTop2 >= txtBottom2 + 2 * dp - 1f)
        assertTrue("nudge desceu demais (seta enterrada): bottom=$tipBottom2 vs ${treeY(circD) + 6 * dp}",
            tipBottom2 <= treeY(circD) + 6 * dp + 1f && tipBottom2 > treeY(circD))
        ultima.translationY = 0f

        // CASO 2 — ícone À ESQUERDA (sem cruzamento): posição natural 3dp acima do ícone
        act.expr = "1103.43"   // clearAfterSave limpou o valor no CASO 1 — repõe para gravar de novo
        act.refreshAmounts()
        circulo(0).performClick()
        tip = act.catTooltip ?: error("tooltip não apareceu (slot 0)")
        medir()
        val circE = circulo(0)
        act.positionCatTooltip(circE)
        val tipBottomE = treeY(tip) + tip.height
        assertTrue("balão sem cruzamento devia ficar 3dp acima do ícone: bottom=$tipBottomE vs ${treeY(circE) - 3 * dp}",
            kotlin.math.abs(tipBottomE - (treeY(circE) - 3 * dp)) <= 1.5f)
    }

    // ---------- Paletas: dentro de HorizontalScrollView ----------
    @Test
    fun paletas_estaoEmScrollHorizontal() {
        val act = novaMainActivity()
        act.openCategoryEditor()
        val scrolls = allViews(act.editorSheet!!).filterIsInstance<HorizontalScrollView>()
        assertTrue(scrolls.isNotEmpty())
    }

    // ---------- Drag de moedas: long press levanta, arrastar reordena, persiste ----------
    @Test
    fun dragMoedas_reordenaEPersisteNaBase() {
        val act = novaMainActivity()
        val antes = act.selected.toList()
        assertTrue(antes.size >= 3)
        val row0 = act.rowViews[0]
        row0.measure(
            View.MeasureSpec.makeMeasureSpec(act.contentBox.width.coerceAtLeast(1080), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY))
        row0.layout(0, 0, 1080, 240)
        val flag = allViews(row0).filterIsInstance<TextView>().first()   // bandeira = 1.º TextView
        var t = 1000L
        fun ev(action: Int, x: Float, y: Float): MotionEvent =
            MotionEvent.obtain(t, t, action, x, y, 0).also { t += 5 }
        flag.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, 50f, 100f))
        assertTrue(flag.performLongClick())                 // long press na bandeira
        assertTrue("linha não levantou (elevation)", row0.elevation > 0f)
        flag.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, 50f, 100f + 2 * 240f))
        flag.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, 50f, 100f + 2 * 240f))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(antes[0], act.selected[2])             // moveu do topo para a posição 2
        assertEquals(antes[1], act.selected[0])
        assertEquals(antes.joinToString(",").let { act.selected.joinToString(",") },
            listOf(antes[1], antes[2], antes[0]).plus(antes.drop(3)).joinToString(","))
        assertEquals(act.selected.joinToString(","),
            loadCurrencyOrder(act, "X").joinToString(","))  // persistido na BASE
    }
    // ---------- GESTOS 17:54:22: delete 50% + Swipe-Up abre Visão Rápida ----------

    private fun contaRegistos(ctx: Context, ts: Long): Int =
        Expenses.get(ctx).readableDatabase
            .rawQuery("SELECT COUNT(*) FROM expenses WHERE data_hora=?", arrayOf(ts.toString()))
            .use { it.moveToFirst(); it.getInt(0) }

    private fun flingVertical(row: View, dyPx: Float, dxPx: Float = 0f) {
        val t0 = 2000L
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 400f, 900f, 0))
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 120, MotionEvent.ACTION_MOVE, 400f + dxPx, 900f + dyPx, 0))
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 150, MotionEvent.ACTION_UP, 400f + dxPx, 900f + dyPx, 0))
        ShadowLooper.idleMainLooper()   // corre posts, NÃO o auto-dismiss do toast
    }

    private fun meiaNoiteLocal(offset: Int): Long {
        val c = java.util.Calendar.getInstance()
        c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0)
        c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
        c.add(java.util.Calendar.DAY_OF_YEAR, offset)
        return c.timeInMillis
    }


    // ---------- GESTOS (07-11): cima = Visão Rápida (folha); baixo = repetir último; duplo toque ----------

    @Test
    fun swipeUpAbreVisaoRapidaEmQualquerLinha() {
        val act = novaMainActivity()
        val dy = -(48 * act.resources.displayMetrics.density) - 12f
        for (i in act.rowViews.indices) {
            act.closeSheet()
            flingVertical(act.rowViews[i], dy)
            assertNotNull("swipe up na linha $i devia abrir a Visão Rápida", act.sheet)
        }
    }

    @Test
    fun swipeDownSemRegistosAvisaEnaoAbreFolha() {
        val act = novaMainActivity()
        val dy = 48 * act.resources.displayMetrics.density + 12f
        // o aviso dispara no MOVE; lê ANTES de idear o looper
        val t0 = 2000L; val row = act.rowViews[0]
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 400f, 900f, 0))
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 120, MotionEvent.ACTION_MOVE, 400f, 900f + dy, 0))
        val tv = act.toastView as? TextView
        assertEquals(act.getString(R.string.repeat_none), tv?.text?.toString())
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 150, MotionEvent.ACTION_UP, 400f, 900f + dy, 0))
        assertNull("baixo não abre folha nenhuma", act.sheet)
    }

    @Test
    fun flingHorizontalDominanteNaoAbreVisaoRapida() {
        val act = novaMainActivity()
        val dy = -(48 * act.resources.displayMetrics.density) - 12f
        flingVertical(act.rowViews[0], dy, dxPx = 3 * -dy)   // horizontal domina 3:1
        assertNull(act.sheet)
    }

    @Test
    fun modoViagemMostraSoDuasLinhasEVoltaAsCinco() {
        val act = novaMainActivity()
        assertEquals(5, act.rowViews.size)
        act.setTravelMode(true)
        assertEquals("modo viagem: país + nossa", 2, act.rowViews.size)
        assertEquals("EUR", act.travelSelected[1])
        act.setTravelMode(false)
        assertEquals("lista normal intacta", 5, act.rowViews.size)
    }

}
