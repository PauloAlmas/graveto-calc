package pt.graveto.calc

import android.app.AlertDialog
import android.content.ContentValues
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
import java.util.Calendar

/** Limpeza segura do Histórico (05-11-2026 21:35) + header com regras exatas
 * (21:36): texto dinâmico, apagar SÓ o filtro ativo, diálogo escuro de
 * confirmação com textos/cores exatos. Tudo com dados DEMO de teste. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClearAllTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun meiaNoite(offsetDias: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        c.add(Calendar.DAY_OF_YEAR, offsetDias)
        return c.timeInMillis
    }

    private fun insert(v: Double, cat: String, ts: Long) {
        val cv = ContentValues().apply {
            put("id", ts + (v * 7).toLong()); put("valor", v); put("moeda", "EUR")
            put("categoria", cat); put("data_hora", ts); put("nota", ""); put("valor_eur", v)
        }
        Expenses.get(ctx).writableDatabase.insertOrThrow("expenses", null, cv)
    }

    private fun novaHist(): HistoryActivity {
        val act = Robolectric.buildActivity(HistoryActivity::class.java).create().resume().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        return act
    }

    private fun allViews(root: View): List<View> {
        val out = ArrayList<View>()
        fun walk(v: View) { out.add(v); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(root); return out
    }

    private fun textos(act: HistoryActivity) =
        allViews(act.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }

    private fun botaoLimpar(act: HistoryActivity) =
        allViews(act.window.decorView).filterIsInstance<TextView>().first { it.text.startsWith("Limpar") }

    private fun chip(act: HistoryActivity, rotulo: String) =
        allViews(act.window.decorView).filterIsInstance<TextView>().first { it.text == rotulo }

    @Test
    fun textoDinamicoConsoanteFiltro() {
        insert(5.0, "Transporte", meiaNoite(0) + 3600_000)
        val act = novaHist()
        assertEquals("Limpar Hoje", botaoLimpar(act).text)          // filtro padrão
        chip(act, "Ontem").performClick(); assertEquals("Limpar Ontem", botaoLimpar(act).text)
        chip(act, "Tudo").performClick();  assertEquals("Limpar Tudo", botaoLimpar(act).text)
        chip(act, "Hoje").performClick();  assertEquals("Limpar Hoje", botaoLimpar(act).text)
    }

    @Test
    fun dialogoEscuroTextosECoresExatos_semEfeitoAntesDeConfirmar() {
        insert(5.0, "Transporte", meiaNoite(0) + 3600_000)
        insert(7.0, "Supermercado", meiaNoite(0) + 7200_000)
        insert(9.0, "Transporte", meiaNoite(-1) + 3600_000)
        val act = novaHist()
        botaoLimpar(act).performClick()
        val dlg = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dlg)
        val sh = Shadow.extract<ShadowAlertDialog>(dlg)
        assertEquals("Apagar registos?", sh.title.toString())
        assertEquals("Tens a certeza que queres apagar os 2 registos de Hoje? Esta ação não pode ser desfeita.",
            sh.message.toString())
        assertEquals("Cancelar", dlg.getButton(AlertDialog.BUTTON_NEGATIVE).text)
        assertEquals("Apagar", dlg.getButton(AlertDialog.BUTTON_POSITIVE).text)
        assertEquals(0xFF9E9E9E.toInt(), dlg.getButton(AlertDialog.BUTTON_NEGATIVE).currentTextColor) // cinza
        assertEquals(0xFFFF3B30.toInt(), dlg.getButton(AlertDialog.BUTTON_POSITIVE).currentTextColor) // vermelho
        // SEM efeito antes de confirmar
        assertEquals(3, listExpenses(ctx).size)
    }

    @Test
    fun apagaSoRegistosDoFiltroAtivo_hoje() {
        insert(5.0, "Transporte", meiaNoite(0) + 3600_000)
        insert(7.0, "Supermercado", meiaNoite(0) + 7200_000)
        insert(9.0, "Transporte", meiaNoite(-1) + 3600_000)
        insert(11.0, "Saúde", meiaNoite(-3) + 3600_000)
        val act = novaHist()
        botaoLimpar(act).performClick()
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val restantes = listExpenses(ctx)
        assertEquals(2, restantes.size)
        assertTrue("ontem intacto", restantes.any { it.valor == 9.0 })
        assertTrue("antigo intacto", restantes.any { it.valor == 11.0 })
        assertTrue(textos(act).contains("Sem registos hoje."))
    }

    @Test
    fun apagaSoRegistosDoFiltroAtivo_ontem() {
        insert(5.0, "Transporte", meiaNoite(0) + 3600_000)
        insert(9.0, "Transporte", meiaNoite(-1) + 3600_000)
        insert(10.0, "Saúde", meiaNoite(-1) + 7200_000)
        val act = novaHist()
        chip(act, "Ontem").performClick()
        botaoLimpar(act).performClick()
        val sh = Shadow.extract<ShadowAlertDialog>(ShadowAlertDialog.getLatestAlertDialog())
        assertEquals("Tens a certeza que queres apagar os 2 registos de Ontem? Esta ação não pode ser desfeita.",
            sh.message.toString())
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val restantes = listExpenses(ctx)
        assertEquals(1, restantes.size)
        assertEquals(5.0, restantes[0].valor, 0.001)   // hoje intacto
    }

    @Test
    fun tudo_apagaTodosComContagemTotal() {
        insert(5.0, "Transporte", meiaNoite(0) + 3600_000)
        insert(9.0, "Transporte", meiaNoite(-1) + 3600_000)
        insert(11.0, "Saúde", meiaNoite(-3) + 3600_000)
        val act = novaHist()
        chip(act, "Tudo").performClick()
        botaoLimpar(act).performClick()
        val sh = Shadow.extract<ShadowAlertDialog>(ShadowAlertDialog.getLatestAlertDialog())
        assertEquals("Tens a certeza que queres apagar os 3 registos de Tudo? Esta ação não pode ser desfeita.",
            sh.message.toString())
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(0, listExpenses(ctx).size)
    }

    @Test
    fun cancelar_naoApaga() {
        insert(5.0, "Transporte", meiaNoite(0) + 3600_000)
        val act = novaHist()
        botaoLimpar(act).performClick()
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(1, listExpenses(ctx).size)
        assertTrue(textos(act).any { it.contains("5") || it.startsWith("Total") })
    }

    @Test
    fun raster_headerComLabelMaisLongo() {
        // «Limpar Ontem» é o rótulo mais comprido — prova sem colisão/cortes
        insert(9.0, "Transporte", meiaNoite(-1) + 3600_000)
        insert(4.5, "Supermercado", meiaNoite(-1) + 7200_000)
        val act = novaHist()
        chip(act, "Ontem").performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val root = act.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        val bmp = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val top = Bitmap.createBitmap(bmp, 0, 0, 1080, 168)   // barra 56dp × 3
        FileOutputStream("/downloads/vc59-topbar-historico.png").use {
            top.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(java.io.File("/downloads/vc59-topbar-historico.png").length() > 0)
    }

    @Test
    fun raster_dialogoConfirmacao() {
        insert(5.0, "Transporte", meiaNoite(0) + 3600_000)
        insert(7.0, "Supermercado", meiaNoite(0) + 7200_000)
        val act = novaHist()
        botaoLimpar(act).performClick()
        val dlg = ShadowAlertDialog.getLatestAlertDialog()
        val dv = dlg.window!!.decorView
        dv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST))
        val w = dv.measuredWidth.coerceAtLeast(600); val h = dv.measuredHeight.coerceAtLeast(300)
        dv.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        dv.draw(android.graphics.Canvas(bmp))
        FileOutputStream("/downloads/vc59-limpar-dialog.png").use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(java.io.File("/downloads/vc59-limpar-dialog.png").length() > 0)
    }
}
