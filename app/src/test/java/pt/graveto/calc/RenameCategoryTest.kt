package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Renomear categoria (escolha explícita do utilizador na folha Editar):
 * o histórico acompanha o novo nome; valores/moedas/datas/notas/valor_eur
 * ficam INTACTOS, outras categorias não são tocadas e nenhum registo se perde.
 * Sandbox JVM (Robolectric), sem dados reais do utilizador.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class RenameCategoryTest {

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

    @Test
    fun renomear_atualizaHistoricoSemTocarNoutrosCampos() {
        insertExpense(12.5, "EUR", "Supermercado", 1000L, "Café da manhã", 12.5)
        insertExpense(7.0, "EUR", "Supermercado", 2000L, "", 7.0)
        insertExpense(3.2, "EUR", "Transporte", 1500L, "Autocarro", 3.2)
        val db = Expenses.get(ctx).writableDatabase
        val tocadas = renameExpensesCategory(db, "Supermercado", "Compras")
        assertEquals(2, tocadas)
        val rows = listExpenses(ctx)
        assertEquals(3, rows.size)                                   // nenhum registo perdido
        assertEquals(2, rows.count { it.categoria == "Compras" })
        assertEquals(0, rows.count { it.categoria == "Supermercado" })
        val r1 = rows.first { it.dataHora == 1000L }                 // campos preservados
        assertEquals(12.5, r1.valor, 0.0001)
        assertEquals("EUR", r1.moeda)
        assertEquals("Café da manhã", r1.nota)
        assertEquals(12.5, r1.valorEur!!, 0.0001)
        val r3 = rows.first { it.dataHora == 1500L }                 // outra categoria intocada
        assertEquals("Transporte", r3.categoria)
        assertEquals("Autocarro", r3.nota)
        assertEquals(0, renameExpensesCategory(db, "Compras", "Compras"))   // mesmo nome = no-op
    }
}
