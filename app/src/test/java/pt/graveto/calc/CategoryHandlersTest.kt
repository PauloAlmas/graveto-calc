package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Handlers REAIS das folhas de categorias (Robolectric, sem emulador):
 * - Nova categoria: o Save persiste na BD e sobrevive a recreate da Activity
 *   (gap do E2E visual r1-r3: «a folha fechou» NÃO equivale a gravou).
 * - Editar categoria: renomear migra o histórico na MESMA transação, com
 *   TODAS as outras colunas intactas, e o rename persiste após recreate.
 * Sandbox JVM, dados sintéticos, sem dados reais do utilizador.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class CategoryHandlersTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun View.deep(): List<View> = when (this) {
        is ViewGroup -> listOf(this) + (0 until childCount).flatMap { getChildAt(it).deep() }
        else -> listOf(this)
    }

    private fun sheetEditText(sheet: View): EditText =
        sheet.deep().filterIsInstance<EditText>().single()

    /** btnRow é o último filho do painel em ambas as folhas; [0]=Cancel [1]=Save. */
    private fun clickSave(sheet: View) {
        val panel = sheet as ViewGroup
        val btnRow = panel.getChildAt(panel.childCount - 1) as ViewGroup
        (btnRow.getChildAt(1) as TextView).performClick()
    }

    private fun insertExpense(v: Double, moeda: String, cat: String, ts: Long, nota: String, eur: Double?) {
        val cv = ContentValues().apply {
            put("id", ts); put("valor", v); put("moeda", moeda)
            put("categoria", cat); put("data_hora", ts); put("nota", nota)
            if (eur == null) putNull("valor_eur") else put("valor_eur", eur)
        }
        Expenses.get(ctx).writableDatabase.insertOrThrow("expenses", null, cv)
    }

    @Test
    fun novaCategoria_savePersisteNaBdESobreviveARecreate() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val act = controller.get()
        val catsAntes = act.categories.size
        act.openNewCategorySheet()
        val sheet = act.sheet ?: error("folha Nova categoria não abriu")
        sheetEditText(sheet).setText("ZZPROVA")
        clickSave(sheet)
        // retorno da BD — «a folha fechou» não chega
        assertTrue("BD sem ZZPROVA após Save",
            queryCategories(Expenses.get(ctx).writableDatabase).any { it.nome == "ZZPROVA" })
        assertEquals(catsAntes + 1, act.categories.size)
        assertTrue(act.categories.any { it.nome == "ZZPROVA" })
        controller.recreate()   // simula force-stop + relaunch
        val act2 = controller.get()
        assertTrue("ZZPROVA perdida após recreate", act2.categories.any { it.nome == "ZZPROVA" })
        assertEquals(catsAntes + 1, queryCategories(Expenses.get(ctx).writableDatabase).size)
    }

    @Test
    fun editarCategoria_renameMigraHistoricoNaMesmaTransacao() {
        insertExpense(12.5, "EUR", "Supermercado", 1000L, "Café", 12.5)
        insertExpense(7.0, "THB", "Supermercado", 2000L, "", null)
        insertExpense(3.2, "EUR", "Transporte", 1500L, "Autocarro", 3.2)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val act = controller.get()
        val idx = act.categories.indexOfFirst { it.nome == "Supermercado" }
        assertTrue("Supermercado não está no modelo", idx >= 0)
        act.showEditCategoryDialog(idx)
        val sheet = act.sheet ?: error("folha Editar não abriu")
        assertEquals("Supermercado", sheetEditText(sheet).text.toString())   // pré-preenchido
        sheetEditText(sheet).setText("ZZRENOMEADA")
        clickSave(sheet)
        val rows = listExpenses(ctx)
        assertEquals(3, rows.size)                                   // nenhum registo perdido
        assertEquals(2, rows.count { it.categoria == "ZZRENOMEADA" })
        assertEquals(0, rows.count { it.categoria == "Supermercado" })
        val r1 = rows.first { it.dataHora == 1000L }
        assertEquals(12.5, r1.valor, 0.0001); assertEquals("EUR", r1.moeda)
        assertEquals("Café", r1.nota); assertEquals(12.5, r1.valorEur!!, 0.0001)
        assertNull(rows.first { it.dataHora == 2000L }.valorEur)     // NULL preservado
        assertEquals("Transporte", rows.first { it.dataHora == 1500L }.categoria)  // intocada
        assertTrue("BD sem ZZRENOMEADA após rename",
            queryCategories(Expenses.get(ctx).writableDatabase).any { it.nome == "ZZRENOMEADA" })
        controller.recreate()
        val act2 = controller.get()
        assertTrue(act2.categories.any { it.nome == "ZZRENOMEADA" })
        assertFalse(act2.categories.any { it.nome == "Supermercado" })
    }

    @Test
    fun novaCategoria_nomeVazioRejeitadoENadaPersiste() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val act = controller.get()
        val antes = queryCategories(Expenses.get(ctx).writableDatabase).size
        act.openNewCategorySheet()
        val sheet = act.sheet ?: error("folha não abriu")
        sheetEditText(sheet).setText("   ")
        clickSave(sheet)
        assertTrue("folha devia continuar aberta após nome vazio", act.sheet != null)
        assertEquals(antes, queryCategories(Expenses.get(ctx).writableDatabase).size)
        assertFalse(act.categories.any { it.nome.isBlank() })
    }
}
