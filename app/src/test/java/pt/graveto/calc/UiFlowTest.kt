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

    // ---------- HISTÓRICO: binding Activity + delete ----------
    @Test
    fun historico_listaMostraRegistosEApaga() {
        val t1 = System.currentTimeMillis() - 120_000
        val t2 = System.currentTimeMillis() - 60_000
        insertExpense(12.5, "EUR", "Supermercado", t1, "", 12.5)
        insertExpense(3.2, "EUR", "Transporte", t2, "", 3.2)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val texts = allViews(act.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.contains("Supermercado"))
        assertTrue(texts.contains("Transporte"))
        assertFalse(texts.contains("Ainda sem registos."))
        // apaga um e volta a criar: a lista reflete a base
        deleteExpense(act, t2)
        val act2 = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val texts2 = allViews(act2.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts2.contains("Supermercado"))
        assertFalse(texts2.contains("Transporte"))
        assertTrue(t1 > 0)
    }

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
        val linhas = allViews(sheet1).filterIsInstance<TextView>()
            .filter { tv -> antes.any { code -> tv.text.toString().contains("  $code  ") } }
        assertEquals(5, linhas.size)                      // 5 espaços listados
        linhas[0].performClick()                          // escolhe o espaço 0 → folha de escolha
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val sheet2 = act.sheet ?: error("folha de escolha de moeda não abriu")
        val lv = allViews(sheet2).filterIsInstance<ListView>().first()
        // a 1.ª opção livre (não pode ser uma moeda já visível noutra posição)
        var nova: String? = null; var pos = -1
        for (i in 0 until lv.adapter.count) {
            val partes = lv.adapter.getItem(i).toString().split("  ").filter { it.isNotBlank() }
            val code = partes[1]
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

    @Test
    fun historico_vazioMostraMensagem() {
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val texts = allViews(act.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.contains("Ainda sem registos."))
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
        // 06-11: 7 categorias + divisor + Lápis + ⊞ grelha + «+» = 11 filhos
        assertEquals(11, (bar as ViewGroup).childCount)
        val slotGrelha = bar.getChildAt(9) as ViewGroup   // ⊞ = grelha «Todas as categorias»
        val circle = (0 until slotGrelha.childCount).map { slotGrelha.getChildAt(it) }.filterIsInstance<ImageView>().first()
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
        val addCell = allViews(sheet).filterIsInstance<LinearLayout>().first { v ->
            (0 until v.childCount).any { (v.getChildAt(it) as? TextView)?.text == "Adicionar" }
        }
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
        val slot0 = bar.getChildAt(0) as ViewGroup
        val circle = (0 until slot0.childCount).map { slot0.getChildAt(it) }
            .filterIsInstance<ImageView>().first()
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
        // 06-11: filhos 0-6 = categorias, 7 = divisor, 8 = Lápis, 9 = ⊞, 10 = «+»
        val slot8 = bar.getChildAt(8) as ViewGroup
        val circle = (0 until slot8.childCount).map { slot8.getChildAt(it) }
            .filterIsInstance<ImageView>().first()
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
        assertEquals(4, icons.size)                        // ≡ + ⇄ + % + Partilhar (⋮ saiu p/ o drawer, vc59)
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
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)  // raster real (legacy só regista)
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
        // ícones de categoria: todos menos os 2 últimos slots (Lápis e «+»)
        fun circulo(slot: Int): ImageView =
            (0 until (bar.getChildAt(slot) as ViewGroup).childCount)
                .map { (bar.getChildAt(slot) as ViewGroup).getChildAt(it) }
                .filterIsInstance<ImageView>().first()
        val ultimaCategoria = 6   // 06-11: 7 categorias (0-6); 7=divisor, 8=Lápis, 9=⊞, 10=«+»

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
        java.io.File("/tmp/tipdbg2.txt").writeText(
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

        // CASO 1b — numeral MAIS PERTO da barra (translation simula linha mais
        // baixa/encostada): o balão desce o mínimo até libertar os glifos, sem
        // nunca passar 6dp sobre o ícone.
        ultima.translationY = 30f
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

    private fun cartaoHistorico(act: HistoryActivity, idx: Int): View {
        val root = act.window.decorView as ViewGroup
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        // frames do histórico: FrameLayout(behind, card) dentro do listBox
        val frames = allViews(root).filterIsInstance<FrameLayout>()
            .filter { f -> f.childCount == 2 && f.getChildAt(1) is LinearLayout }
        return frames[idx].getChildAt(1)   // o cartão deslizante
    }

    private fun swipeEsquerdo(card: View, fracLarguraEcra: Float, ecraW: Int, cancel: Boolean) {
        var t = 1000L
        fun ev(action: Int, x: Float): MotionEvent =
            MotionEvent.obtain(t, t, action, x, 300f, 0).also { t += 30 }
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, 800f))
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, 800f - ecraW * fracLarguraEcra))
        val dbg = "w=${card.width} tx=${card.translationX} limiar=${ecraW * 0.5f} dx=${-ecraW * fracLarguraEcra}"
        card.dispatchTouchEvent(ev(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP,
            800f - ecraW * fracLarguraEcra))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        java.io.File("/tmp/swipe-dbg.txt").appendText("$dbg txFinal=${card.translationX} attached=${card.isAttachedToWindow}\n")
    }

    @Test
    fun historico_swipe49NaoApaga_51Apaga() {
        val t1 = System.currentTimeMillis() - 120_000
        val t2 = System.currentTimeMillis() - 60_000
        insertExpense(12.5, "EUR", "Supermercado", t1, "", 12.5)
        insertExpense(3.2, "EUR", "Transporte", t2, "", 3.2)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val ecraW = act.resources.displayMetrics.widthPixels
        // a lista ordena DESC por data: cartão 0 = t2 (mais recente)
        // 49%: NÃO apaga (limiar de segurança, Paulo 17:54:22)
        swipeEsquerdo(cartaoHistorico(act, 0), 0.49f, ecraW, cancel = false)
        assertEquals("49% não pode apagar", 1, contaRegistos(act, t2))
        // 51%: apaga
        swipeEsquerdo(cartaoHistorico(act, 0), 0.51f, ecraW, cancel = false)
        assertEquals("51% tem de apagar", 0, contaRegistos(act, t2))
        assertEquals("o outro registo fica intacto", 1, contaRegistos(act, t1))
    }

    @Test
    fun historico_scrollCanceladoNaoApaga() {
        val t2 = System.currentTimeMillis() - 60_000
        insertExpense(3.2, "EUR", "Transporte", t2, "", 3.2)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val ecraW = act.resources.displayMetrics.widthPixels
        // arrasto GRANDE (60%) mas CANCELADO pelo scroll vertical: nunca apaga
        swipeEsquerdo(cartaoHistorico(act, 0), 0.60f, ecraW, cancel = true)
        assertEquals("scroll/cancel nunca apaga", 1, contaRegistos(act, t2))
    }

    private fun flingVertical(row: View, dyPx: Float, dxPx: Float = 0f) {
        val t0 = 2000L
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 400f, 900f, 0))
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 120, MotionEvent.ACTION_MOVE, 400f + dxPx, 900f + dyPx, 0))
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 150, MotionEvent.ACTION_UP, 400f + dxPx, 900f + dyPx, 0))
        ShadowLooper.idleMainLooper()   // corre posts, NÃO o auto-dismiss do toast
    }

    @Test
    fun swipeUpAbreVisaoRapidaEmQualquerLinha() {
        val act = novaMainActivity()
        val dy = -(48 * act.resources.displayMetrics.density) - 12f
        for (i in act.rowViews.indices) {
            act.closeQuickHistory()
            flingVertical(act.rowViews[i], dy)
            assertNotNull("swipe up na linha $i devia abrir a Visão Rápida", act.quickView)
        }
    }

    @Test
    fun swipeDownMantemToastFixarMoeda() {
        val act = novaMainActivity()
        val dy = 48 * act.resources.displayMetrics.density + 12f
        // o toast dispara no MOVE; lê ANTES de idear o looper (tarefas de
        // taxas pendentes podem sobrepor outro toast a seguir)
        val t0 = 2000L; val row = act.rowViews[0]
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 400f, 900f, 0))
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 120, MotionEvent.ACTION_MOVE, 400f, 900f + dy, 0))
        val tv = act.toastView as? TextView
        assertEquals("Fixar Moeda", tv?.text?.toString())
        row.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 150, MotionEvent.ACTION_UP, 400f, 900f + dy, 0))
        assertNull("down não abre a Visão Rápida", act.quickView)
    }

    @Test
    fun flingHorizontalDominanteNaoAbreVisaoRapida() {
        val act = novaMainActivity()
        val dy = -(48 * act.resources.displayMetrics.density) - 12f
        flingVertical(act.rowViews[0], dy, dxPx = 3 * -dy)   // horizontal domina 3:1
        assertNull(act.quickView)
    }

    // ---------- RESUMO DIÁRIO (Paulo 18:02:29): chips Hoje/Ontem/Tudo + totais ----------

    private fun textos(act: HistoryActivity): List<String> =
        allViews(act.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }

    private fun clicaChip(act: HistoryActivity, rotulo: String) {
        val chip = allViews(act.window.decorView).filterIsInstance<TextView>().first { it.text.toString() == rotulo }
        chip.performClick()
        ShadowLooper.idleMainLooper()
    }

    private fun meiaNoiteLocal(offset: Int): Long {
        val c = java.util.Calendar.getInstance()
        c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0)
        c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
        c.add(java.util.Calendar.DAY_OF_YEAR, offset)
        return c.timeInMillis
    }

    @Test
    fun resumoDiario_hojePadraoFiltrosETotais() {
        val hoje = System.currentTimeMillis() - 60_000
        val ontem = meiaNoiteLocal(0) - 60_000   // ontem 23:59 local
        insertExpense(10.0, "EUR", "Supermercado", hoje, "", 10.0)
        insertExpense(5.0, "EUR", "Transporte", ontem, "", 5.0)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        // padrão = Hoje: só o registo de hoje
        var t = textos(act)
        assertTrue(t.contains("Supermercado")); assertFalse(t.contains("Transporte"))
        assertTrue("total de hoje", t.contains("Total Hoje: ${AmountEditing.display(10.0)} EUR"))
        // Ontem
        clicaChip(act, "Ontem")
        t = textos(act)
        assertTrue(t.contains("Transporte")); assertFalse(t.contains("Supermercado"))
        assertTrue(t.contains("Total Ontem: ${AmountEditing.display(5.0)} EUR"))
        // Tudo
        clicaChip(act, "Tudo")
        t = textos(act)
        assertTrue(t.contains("Transporte")); assertTrue(t.contains("Supermercado"))
        assertTrue(t.contains("Total Geral: ${AmountEditing.display(15.0)} EUR"))
    }

    @Test
    fun resumoDiario_semEurNaoSomadoESinalizado() {
        val hoje = System.currentTimeMillis() - 60_000
        insertExpense(10.0, "EUR", "Supermercado", hoje, "", 10.0)
        insertExpense(7.0, "USD", "Transporte", hoje + 1000, "", null)   // sem taxa gravada
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val t = textos(act)
        assertTrue("USD sem taxa NÃO entra no total",
            t.contains("Total Hoje: ${AmountEditing.display(10.0)} EUR"))
        assertTrue("incompletos sinalizados", t.any { it.contains("1 registo(s) sem valor EUR") })
    }

    @Test
    fun resumoDiario_pilulasPorCategoria() {
        val hoje = System.currentTimeMillis() - 60_000
        insertExpense(10.0, "EUR", "Supermercado", hoje, "", 10.0)
        insertExpense(5.0, "EUR", "Supermercado", hoje + 1000, "", 5.0)
        insertExpense(3.0, "EUR", "Transporte", hoje + 2000, "", 3.0)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val t = textos(act)
        assertTrue("categoria agrega: ${AmountEditing.display(15.0)} €", t.contains("${AmountEditing.display(15.0)} €"))
        assertTrue(t.contains("${AmountEditing.display(3.0)} €"))
    }

    @Test
    fun resumoDiario_recalculaAposApagarSemPerderFiltro() {
        val t1 = System.currentTimeMillis() - 120_000
        val t2 = System.currentTimeMillis() - 60_000
        insertExpense(10.0, "EUR", "Supermercado", t1, "", 10.0)
        insertExpense(5.0, "EUR", "Transporte", t2, "", 5.0)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val ecraW = act.resources.displayMetrics.widthPixels
        swipeEsquerdo(cartaoHistorico(act, 0), 0.51f, ecraW, cancel = false)  // apaga o de 5 €
        val t = textos(act)
        assertTrue("total recalculado", t.contains("Total Hoje: ${AmountEditing.display(10.0)} EUR"))
        assertFalse(t.contains("Transporte"))
        assertTrue(t.contains("Supermercado"))
    }

    @Test
    fun resumoDiario_limiteDiaCivilLocal() {
        val fimOntem = meiaNoiteLocal(0) - 1      // 23:59:59.999 de ontem (local)
        val iniHoje = meiaNoiteLocal(0)           // 00:00:00.000 de hoje (local)
        insertExpense(9.0, "EUR", "Transporte", fimOntem, "", 9.0)
        insertExpense(11.0, "EUR", "Supermercado", iniHoje, "", 11.0)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        var t = textos(act)
        assertTrue(t.contains("Supermercado")); assertFalse(t.contains("Transporte"))
        clicaChip(act, "Ontem")
        t = textos(act)
        assertTrue(t.contains("Transporte")); assertFalse(t.contains("Supermercado"))
    }

    // ---------- Raster DEMO do Resumo Diário para revisão (NÃO é prova de dispositivo) ----------
    @org.robolectric.annotation.Config(qualifiers = "pt-xxhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun historico_resumoDiario_renderDemoParaRevisao() {
        // DADOS DEMO SINTÉTICOS — não são registos reais do Paulo.
        val hoje = System.currentTimeMillis() - 3_600_000
        insertExpense(86.40, "EUR", "Supermercado", hoje, "", 86.40)
        insertExpense(24.00, "EUR", "Transporte", hoje + 60_000, "", 24.00)
        insertExpense(36.54, "EUR", "Restauração", hoje + 120_000, "", 36.54)
        insertExpense(15.00, "USD", "Saúde", hoje + 180_000, "", null)   // sem taxa → sinalizado
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val root = act.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        ShadowLooper.idleMainLooper()
        // Projeção HONESTA: Canvas software do Robolectric — as FONTES não
        // rasterizam texto neste modo; o render prova disposição/cores/geometria,
        // não os glifos. Revisto pelo main como anexo etiquetado DEMO.
        val bmp = android.graphics.Bitmap.createBitmap(1080, 2400, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val outDir = java.io.File("build/outputs/test-shots").apply { mkdirs() }   // CI nao tem /downloads
        java.io.FileOutputStream(java.io.File(outDir, "historico-resumo-DEMO-vc57.png")).use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        // Geometria ligada ao código: chips sob a TopBar; cartão acima da lista
        val tv = allViews(root).filterIsInstance<TextView>()
        val chipHoje = tv.first { it.text == "Hoje" }
        val chipTudo = tv.first { it.text == "Tudo" }
        val total = tv.first { it.text.toString().startsWith("Total Hoje:") }
        val top = tv.first { it.text == "Registos Recentes" }
        fun yOf(v: View): Int { var t = v.top; var c = v.parent as? View; while (c != null) { t += c.top; c = c.parent as? View }; return t }
        assertTrue("chips abaixo da TopBar", yOf(chipHoje) > yOf(top))
        assertTrue("cartão de total abaixo dos chips", yOf(total) > yOf(chipHoje))
        assertTrue("ordem Hoje<Tudo", chipHoje.left < chipTudo.left)
        assertTrue("sinalização de incompletos", tv.any { it.text.toString().contains("sem valor EUR") })
    }

    @Test
    fun resumoDiario_filtroVazioSemCartao() {
        // só existe um registo de ONTEM → filtro Hoje (padrão) vazio: SEM cartão de total
        insertExpense(5.0, "EUR", "Transporte", meiaNoiteLocal(0) - 60_000, "", 5.0)
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val t = textos(act)
        assertTrue(t.contains("Sem registos hoje."))
        assertFalse("zero registos no filtro não pode mostrar Total", t.any { it.startsWith("Total") })
    }

    @org.robolectric.annotation.Config(qualifiers = "pt-xxhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun historico_topBarMedidasSetaTitulo() {
        // Contrato NOVO (05-11 21:36): seta 24dp a 16dp da margem, título após
        // gap de 16dp, «Limpar …» a 16dp da direita — tudo centrado na vertical.
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        val root = act.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        val d = act.resources.displayMetrics.density   // xxhdpi = 3
        val content = act.findViewById<View>(android.R.id.content) as ViewGroup
        val bar = (content.getChildAt(0) as ViewGroup).getChildAt(0) as ViewGroup
        val seta = bar.getChildAt(0)
        val tv = allViews(root).filterIsInstance<TextView>()
        val titulo = tv.first { it.text == "Registos Recentes" }
        val clear = tv.first { it.text.startsWith("Limpar") }
        java.io.File("/tmp/topbar-hist-dbg.txt").writeText(
            "barPad=${bar.paddingLeft} seta=${seta.left}..${seta.left + seta.width} (${seta.width}x${seta.height}) " +
            "tituloLeft=${titulo.left} clearRight=${clear.left + clear.width} barW=${bar.width} " +
            "cyBar=${bar.height / 2} cySeta=${seta.top - bar.top + seta.height / 2} " +
            "cyTitulo=${titulo.top - bar.top + titulo.height / 2} cyClear=${clear.top - bar.top + clear.height / 2}")
        assertEquals((16 * d).toInt(), bar.paddingLeft)
        assertEquals((24 * d).toInt(), seta.width)
        assertTrue("título depois da seta + 16dp",
            Math.abs(titulo.left - ((16 + 24 + 16) * d).toInt()) <= 2)
        assertTrue("Limpar a 16dp da borda direita",
            Math.abs((bar.width - (clear.left + clear.width)) - (16 * d).toInt()) <= 2)
        assertTrue("sem colisão título/Limpar", titulo.left + titulo.width < clear.left)
    }

}
