package pt.graveto.calc

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadow.api.Shadow
import java.io.FileOutputStream

/** Prova executável do Navigation Drawer (Pedido 05-11-2026 21:30:30, maquete
 * aprovada): estrutura literal, abrir pelo ≡, fechar no toque fora e ao
 * selecionar, topbar sem «Mais», funções migradas preservadas.
 * 06-12: secções (REGISTO/MODOS/MOEDAS E TAXAS/DADOS/SISTEMA), interruptores
 * reais no Modo viagem e na Conversão rápida, «Ajuda» = guia do «?». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt-xxhdpi")
// LEGACY: o Robolectric 4.11.1 não distribui runtime nativo para Windows
// (nativeruntime-dist-compat 1.0.2 só linux/mac) — raster via shadow.
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class DrawerTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().putString("language", "pt").commit()  // testes escritos para a UI em PT (0.1.64: defeito passou a EN)
    }

    private fun novaMain(): MainActivity {
        val act = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        return act
    }

    private fun allViews(root: View): List<View> {
        val out = ArrayList<View>()
        fun walk(v: View) { out.add(v); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(root); return out
    }

    private fun abreDrawer(act: MainActivity) {
        val hamb = allViews(act.window.decorView).first { it.contentDescription == "Menu" }
        hamb.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()   // animação 250ms
    }

    private fun itemRow(act: MainActivity, label: String): View =
        allViews(act.navDrawer!!).first { it.contentDescription == label }

    /** Interruptor (android.widget.Switch) da linha cujo rótulo é [label] —
     * a folha de Definições usa uiSwitchRow = TextView + Switch (não CheckBox). */
    private fun interruptorDaLinha(root: View, label: String): android.widget.Switch? {
        for (v in allViews(root)) {
            if (v is TextView && v.text.toString() == label) {
                val linha = v.parent as? ViewGroup ?: continue
                val sw = allViews(linha).filterIsInstance<android.widget.Switch>().firstOrNull()
                if (sw != null) return sw
            }
        }
        return null
    }

    @Test
    fun topbar_semMais_hambAbreDrawerComSecoesESwitches() {
        val act = novaMain()
        // ⋮ «Mais» saiu da TopBar (pedido); ≡, título, ⇄ e % ficam
        assertNull(allViews(act.window.decorView).firstOrNull { it.contentDescription == "Mais" })
        assertNotNull(allViews(act.window.decorView).firstOrNull { it.contentDescription == "Modo viagem" })
        assertNotNull(allViews(act.window.decorView).firstOrNull { it.contentDescription == "Taxas" })
        abreDrawer(act)
        assertNotNull(act.navDrawer)
        val drawer = act.navDrawer!!
        val texts = allViews(drawer).filterIsInstance<TextView>().map { it.text.toString() }
        // cabeçalho + 5 secções + 12 itens + rodapé (BuildConfig.VERSION_NAME)
        for (lit in listOf("Graveto Calc", "Recolha rápida de despesas",
                           "REGISTO", "MODOS", "MOEDAS E TAXAS", "DADOS", "SISTEMA",
                           "Calculadora", "Histórico", "Modo viagem", "Modo Mercado",
                           "Frases do Mercado", "Gerir Moedas", "Taxas", "Conversão rápida",
                           "Exportar CSV", "Definições", "Ajuda", "Acerca",
                           ctx.getString(R.string.version_label, BuildConfig.VERSION_NAME)))
            assertTrue("falta «$lit» no drawer", texts.contains(lit))
        // ordem: cada item depois do seu título de secção; SISTEMA no fim
        assertTrue(texts.indexOf("Calculadora") > texts.indexOf("REGISTO"))
        assertTrue(texts.indexOf("Modo viagem") > texts.indexOf("MODOS"))
        assertTrue(texts.indexOf("Gerir Moedas") > texts.indexOf("MOEDAS E TAXAS"))
        assertTrue(texts.indexOf("Exportar CSV") > texts.indexOf("DADOS"))
        assertTrue(texts.indexOf("Definições") > texts.indexOf("SISTEMA"))
        assertTrue(texts.indexOf("Definições") > texts.indexOf("Exportar CSV"))
        assertTrue(texts.indexOf("Ajuda") > texts.indexOf("Definições"))
        // largura ~78% do ecrã (máx. 340dp)
        val base = if (act.navFrame.width > 0) act.navFrame.width else act.resources.displayMetrics.widthPixels
        assertEquals(minOf((base * 0.78f).toInt(), act.dp(340)), act.navDrawer!!.layoutParams.width)
        // fundo escuro #1E1E1E e destaque verde no item ativo (Conversor visível)
        val home = itemRow(act, "Calculadora")
        assertNotNull("item ativo sem pílula verde", home.background)
        assertNull(itemRow(act, "Histórico").background)
        // 2 interruptores REAIS (Modo viagem + Conversão rápida), sem pílulas de texto
        assertEquals("2 interruptores no drawer", 2, allViews(drawer).filterIsInstance<android.widget.Switch>().count())
        val swViagem = interruptorDaLinha(drawer, "Modo viagem") ?: error("sem interruptor Modo viagem")
        val swConv = interruptorDaLinha(drawer, "Conversão rápida") ?: error("sem interruptor Conversão rápida")
        assertFalse("Modo viagem devia começar desligado", swViagem.isChecked)
        assertFalse("Conversão rápida devia começar desligada", swConv.isChecked)
        assertTrue("pílulas antigas LIGADO/DESLIGADO proibidas",
            texts.none { it == "LIGADO" || it == "DESLIGADO" || it == "ON" || it == "OFF" })
    }

    @Test
    fun tocarForaFecha() {
        val act = novaMain()
        abreDrawer(act)
        act.navScrim!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull("drawer devia ter fechado ao tocar fora", act.navDrawer)
    }

    @Test
    fun historico_navegaEFecha() {
        val act = novaMain()
        abreDrawer(act)
        itemRow(act, "Histórico").performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull("drawer devia ter fechado ao selecionar", act.navDrawer)
        // o Histórico abre como FOLHA por cima da calculadora (já não é uma Activity)
        assertNotNull("histórico devia abrir como folha", act.sheet)
        assertNull("nenhuma Activity nova", org.robolectric.Shadows.shadowOf(act).nextStartedActivity)
    }

    @Test
    fun definicoes_conservaFuncoesDoMenuMais() {
        val act = novaMain()
        abreDrawer(act)
        itemRow(act, "Definições").performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull(act.navDrawer)
        // 06-11: «Definições» é folha inferior (não janela central) — MESMAS funções
        val sheet = act.sheet ?: error("folha Definições não abriu")
        val views = allViews(sheet)
        val texts = views.filterIsInstance<TextView>().map { it.text.toString() }
        // as 4 funções antigas do menu «Mais», preservadas:
        assertTrue("falta Atualizar taxas", texts.contains("Atualizar taxas"))
        assertTrue("falta Taxas personalizadas", texts.contains("Taxas personalizadas"))
        assertTrue("falta Visão Rápida", texts.contains("Visão Rápida"))
        // a folha usa uiSwitchRow = TextView + android.widget.Switch (não CheckBox)
        val vibr = interruptorDaLinha(sheet, "Vibração das teclas")
        assertNotNull("falta Vibração das teclas", vibr)
        // opções aprovadas acrescentadas na folha:
        assertNotNull("falta Limpar valor após guardar",
            interruptorDaLinha(sheet, "Limpar valor após guardar"))
        assertTrue("falta Idioma", texts.any { it.startsWith("Idioma") })
        // a vibração continua funcional e persiste o toggle
        val antes = act.haptic
        vibr!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(!antes, act.haptic)
    }

    @Test
    fun home_navegaParaConversorEFecha() {
        val act = novaMain()
        act.showTab(false)            // vista Taxas
        abreDrawer(act)
        assertNull("em Taxas nenhum item ativo", itemRow(act, "Calculadora").background)
        itemRow(act, "Calculadora").performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull(act.navDrawer)
        assertTrue(act.onConverter)
    }

    @Test
    fun interruptorModoViagem_alternaUmaVezEFecha() {
        val act = novaMain()
        assertFalse(act.travelMode)
        abreDrawer(act)
        val linha = itemRow(act, "Modo viagem")
        val sw = interruptorDaLinha(act.navDrawer!!, "Modo viagem") ?: error("sem interruptor")
        assertFalse(sw.isChecked)
        linha.performClick()                       // toque na linha → sw.toggle() → listener
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull("drawer devia fechar ao ligar", act.navDrawer)
        assertTrue("modo viagem devia ligar UMA vez", act.travelMode)
        assertTrue("modo viagem mostra o Conversor", act.onConverter)
        // reabre: o interruptor reflete o estado ligado; tocar desliga outra vez
        abreDrawer(act)
        val sw2 = interruptorDaLinha(act.navDrawer!!, "Modo viagem") ?: error("sem interruptor")
        assertTrue("interruptor devia refletir ligado", sw2.isChecked)
        itemRow(act, "Modo viagem").performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull("drawer devia fechar ao desligar", act.navDrawer)
        assertFalse("modo viagem devia desligar", act.travelMode)
    }

    @Test
    fun ajuda_abreOMesmoGuiaDoTopBar() {
        val act = novaMain()
        val titulo = ctx.getString(R.string.help_title)          // «Ajuda»
        // o «?» da barra superior abre o guia…
        val helpTopo = allViews(act.window.decorView)
            .firstOrNull { it.contentDescription == titulo }
        assertNotNull("falta o «?» da topbar", helpTopo)
        helpTopo!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val guiaTopo = act.sheet ?: error("o «?» do topo não abriu o guia")
        val textosTopo = allViews(guiaTopo).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue("guia do topo sem primeira secção",
            textosTopo.contains(ctx.getString(R.string.help_s1_t)))
        act.closeSheet()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        // …e o item «Ajuda» do menu abre EXATAMENTE o mesmo guia
        abreDrawer(act)
        itemRow(act, titulo).performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull("drawer devia fechar ao selecionar", act.navDrawer)
        val guia = act.sheet ?: error("folha Ajuda não abriu")
        val textos = allViews(guia).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue("Ajuda sem primeira secção do guia",
            textos.contains(ctx.getString(R.string.help_s1_t)))
        assertEquals("conteúdo diferente do guia do «?»",
            textosTopo.filter { it.isNotBlank() }.toSet(),
            textos.filter { it.isNotBlank() }.toSet())
    }

    @Test
    fun raster_drawerAberto() {
        val act = novaMain()
        // medir/posicionar ANTES de abrir: a largura real do ecrã determina os 75%
        act.navFrame.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        act.navFrame.layout(0, 0, 1080, 2400)
        abreDrawer(act)
        // painel/scrim entram DEPOIS do 1.º layout: nova medição para lhes dar tamanho
        act.navFrame.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        act.navFrame.layout(0, 0, 1080, 2400)
        // animação já corrida pelo looper; força posição final
        act.navDrawer!!.translationX = 0f; act.navScrim!!.alpha = 0.6f
        val bmp = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        act.navFrame.draw(android.graphics.Canvas(bmp))
        val outDir = java.io.File("build/outputs/test-shots").apply { mkdirs() }   // CI nao tem /downloads
        FileOutputStream(java.io.File(outDir, "vc59-drawer.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(java.io.File(outDir, "vc59-drawer.png").length() > 0)
    }

    @Test
    fun raster_topbarSemMais() {
        val act = novaMain()
        act.navFrame.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        act.navFrame.layout(0, 0, 1080, 2400)
        val bmp = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        act.navFrame.draw(android.graphics.Canvas(bmp))
        val top = Bitmap.createBitmap(bmp, 0, 0, 1080, 168)   // 56dp × 3 (xxhdpi)
        val outDir = java.io.File("build/outputs/test-shots").apply { mkdirs() }   // CI nao tem /downloads
        FileOutputStream(java.io.File(outDir, "vc59-topbar-principal.png")).use {
            top.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(java.io.File(outDir, "vc59-topbar-principal.png").length() > 0)
    }
}
