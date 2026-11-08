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
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadow.api.Shadow
import java.io.FileOutputStream

/** Prova executável do Navigation Drawer (Pedido 05-11-2026 21:30:30, maquete
 * aprovada): estrutura literal, abrir pelo ≡, fechar no toque fora e ao
 * selecionar, topbar sem «Mais», funções migradas preservadas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawerTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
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

    @Test
    fun topbar_semMais_hambAbreDrawerComEstruturaDaMaquete() {
        val act = novaMain()
        // ⋮ «Mais» saiu da TopBar (pedido); ≡, título, ⇄ e % ficam
        assertNull(allViews(act.window.decorView).firstOrNull { it.contentDescription == "Mais" })
        assertNotNull(allViews(act.window.decorView).firstOrNull { it.contentDescription == "Modo viagem" })
        assertNotNull(allViews(act.window.decorView).firstOrNull { it.contentDescription == "Taxas" })
        abreDrawer(act)
        assertNotNull(act.navDrawer)
        val texts = allViews(act.navDrawer!!).filterIsInstance<TextView>().map { it.text.toString() }
        for (lit in listOf("Graveto Calc", "Recolha rápida de despesas", "Home / Calculadora",
                           "Histórico", "Gerir Moedas", "Exportar CSV", "Definições", "Acerca"))
            assertTrue("falta «$lit» no drawer", texts.contains(lit))
        // ordem: divisor implícito — Definições/Acerca depois de Exportar CSV
        assertTrue(texts.indexOf("Definições") > texts.indexOf("Exportar CSV"))
        // largura ~78% do ecrã (máx. 340dp)
        val base = if (act.navFrame.width > 0) act.navFrame.width else act.resources.displayMetrics.widthPixels
        assertEquals(minOf((base * 0.78f).toInt(), act.dp(340)), act.navDrawer!!.layoutParams.width)
        // fundo escuro #1E1E1E e destaque verde no item ativo (Conversor visível)
        val home = itemRow(act, "Home / Calculadora")
        assertNotNull("item ativo sem pill verde", home.background)
        assertNull(itemRow(act, "Histórico").background)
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
        // «Definições» é uma folha inferior com as opções do antigo menu «Mais»
        val sh = act.sheet
        assertNotNull(sh)
        val texts = allViews(sh!!).filterIsInstance<TextView>().map { it.text.toString() }
        for (lit in listOf("Atualizar taxas", "Taxas personalizadas", "Visão Rápida"))
            assertTrue("falta «$lit» nas Definições", texts.any { it.contains(lit) })
    }

    @Test
    fun home_navegaParaConversorEFecha() {
        val act = novaMain()
        act.showTab(false)            // vista Taxas
        abreDrawer(act)
        assertNull("em Taxas nenhum item ativo", itemRow(act, "Home / Calculadora").background)
        itemRow(act, "Home / Calculadora").performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull(act.navDrawer)
        assertTrue(act.onConverter)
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
        FileOutputStream("/downloads/vc59-drawer.png").use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(java.io.File("/downloads/vc59-drawer.png").length() > 0)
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
        FileOutputStream("/downloads/vc59-topbar-principal.png").use {
            top.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(java.io.File("/downloads/vc59-topbar-principal.png").length() > 0)
    }
}
