package pt.graveto.calc

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Prova executável das 3 correções aprovadas (Paulo 👍 21:17:58 + «obvio se
 * esta mal é para fix» 21:18:15): topbar Histórico, âncora do tooltip nas
 * pontas, display «—» sem cotação. Robolectric — não é Android real. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt-xxhdpi")
class CorrecoesTest {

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

    private fun medir(root: View, w: Int = 1080, h: Int = 2400) {
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
    }

    // ---------- FIX 2: seta do tooltip centrada no ícone mesmo com clamp ----------
    @Test
    fun tooltip_setaLigadaNasPontas() {
        val act = novaMain()
        act.expr = "1103.43"; act.refreshAmounts()
        val root = (act.findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0)
        medir(root)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val bar = act.actionBar as ViewGroup
        // 0.1.51: as categorias vivem dentro do catRow (HorizontalScrollView)
        val catRow = (bar.getChildAt(0) as HorizontalScrollView).getChildAt(0) as ViewGroup
        fun circulo(slot: Int): ImageView =
            (0 until (catRow.getChildAt(slot) as ViewGroup).childCount)
                .map { (catRow.getChildAt(slot) as ViewGroup).getChildAt(it) }
                .filterIsInstance<ImageView>().first()
        fun treeX(stop: View, v: View): Float {
            var t = 0f; var c: View? = v
            while (c != null && c != stop) { val u: View = c!!; t += u.left + u.translationX; c = u.parent as? View }
            return t
        }
        for (slot in 0 until minOf(7, catRow.childCount)) {   // primeiras categorias (cabeçalho visível)
            act.expr = "1103.43"; act.refreshAmounts()   // clearAfterSave limpa a cada gravação — repõe
            circulo(slot).performClick()
            val tip = act.catTooltip ?: error("sem tooltip slot $slot")
            medir(root)
            act.positionCatTooltip(circulo(slot))
            val ancX = treeX(act.contentBox, circulo(slot)) + circulo(slot).width / 2f
            val seta = (tip as? ViewGroup)?.getChildAt(1) ?: error("balão sem seta")
            val setaCX = treeX(act.contentBox, seta) + seta.width / 2f
            val desvio = setaCX - ancX
            println("SETA slot=$slot ancoraCX=${"%.1f".format(ancX)} setaCX=${"%.1f".format(setaCX)} desvio=${"%.1f".format(desvio)}")
            assertTrue("seta desligada do ícone no slot $slot (desvio ${desvio}px)", kotlin.math.abs(desvio) <= 2f)
            act.contentBox.removeView(tip)
            val f = MainActivity::class.java.getDeclaredField("catTooltip"); f.isAccessible = true; f.set(act, null)
        }
    }

    // ---------- FIX 3: sem taxa mostra «—», nunca 0,00; gravação continua NULL ----------
    @Test
    fun display_semCotacaoMostraTraco() {
        val act = novaMain()
        act.perEur.clear(); act.perEur["EUR"] = 1.0; act.perEur["THB"] = 38.52
        act.expr = "10"; act.refreshAmounts()
        // SEM bombear o looper aqui: a sandbox tem rede e uma resposta da API
        // pendente repovoaria perEur com taxas reais, tornando o teste floco.
        // refreshAmounts é síncrono; as asserções correm antes de qualquer post.
        // selected=[THB,EUR,BRL,CNY,LAK], sel=0 (THB): EUR tem taxa; BRL/CNY/LAK não
        val textos = act.amountViews.map { it.text.toString() }
        println("DISPLAY $textos")
        assertEquals("0,26", textos[1])   // EUR: 10 THB / 38,52 = 0,2596 → «0,26»
        assertEquals("—", textos[2])      // BRL sem taxa
        assertEquals("—", textos[3])      // CNY sem taxa
        assertEquals("—", textos[4])      // LAK sem taxa
        // gravação continua a guardar valor_eur=NULL para moeda sem taxa
        val bIdx = act.selected.indexOf("BRL")
        // select() recusa trocar para moeda sem taxa com valor ≠ 0 (proteção 27-11):
        // limpa o valor para a troca ser livre e depois repõe os 10 para gravar.
        act.expr = ""; act.refreshAmounts()
        act.select(bIdx)
        assertEquals("BRL", act.selected[act.sel])
        act.expr = "10"; act.refreshAmounts()
        assertTrue(act.saveExpense("Supermercado"))
        val c = Expenses.get(ctx).readableDatabase.rawQuery(
            "SELECT valor_eur FROM expenses ORDER BY data_hora DESC LIMIT 1", null)
        c.use { assertTrue(it.moveToFirst()); assertTrue(it.isNull(0)) }
    }
}
