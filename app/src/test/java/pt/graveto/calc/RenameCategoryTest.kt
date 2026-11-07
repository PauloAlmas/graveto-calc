package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Renomear categoria na folha Editar: o histórico acompanha o novo nome;
 * TODAS as outras colunas (id, valor, moeda, data_hora, nota, valor_eur)
 * ficam intactas, outras categorias não são tocadas, counts/totais mantêm-se
 * e uma transação abortada não altera nada (rollback).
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

    /** Snapshot integral da tabela: uma string por linha com TODAS as colunas. */
    private fun snapshot(db: SQLiteDatabase): List<String> {
        val c = db.rawQuery(
            "SELECT id, valor, moeda, categoria, data_hora, nota, valor_eur FROM expenses ORDER BY id", null)
        val out = ArrayList<String>()
        c.use {
            while (it.moveToNext()) {
                out.add(listOf<Any?>(
                    it.getLong(0), it.getDouble(1), it.getString(2), it.getString(3),
                    it.getLong(4), it.getString(5), if (it.isNull(6)) "NULL" else it.getDouble(6)
                ).joinToString("|"))
            }
        }
        return out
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

    @Test
    fun renomear_preservaTodasAsColunasExcetoCategoria() {
        insertExpense(12.5, "EUR", "Supermercado", 1000L, "Café da manhã", 12.5)
        insertExpense(7.0, "THB", "Supermercado", 2000L, "", null)     // valor_eur NULL preservado
        insertExpense(3.2, "EUR", "Transporte", 1500L, "Autocarro", 3.2)
        val db = Expenses.get(ctx).writableDatabase
        val antes = snapshot(db)
        renameExpensesCategory(db, "Supermercado", "Compras")
        val depois = snapshot(db)
        assertEquals(antes.size, depois.size)                          // count inalterado
        val antesPorId = antes.associateBy { it.substringBefore('|') }
        depois.forEach { linha ->
            val campos = linha.split('|')
            val original = antesPorId.getValue(campos[0]).split('|')
            assertEquals(original[1], campos[1])                       // valor
            assertEquals(original[2], campos[2])                       // moeda
            assertEquals(original[4], campos[4])                       // data_hora
            assertEquals(original[5], campos[5])                       // nota
            assertEquals(original[6], campos[6])                       // valor_eur (incl. NULL)
            if (original[3] == "Supermercado") assertEquals("Compras", campos[3])
            else assertEquals(original[3], campos[3])                  // outras categorias intactas
        }
        val soma = { l: List<String> -> l.sumOf { it.split('|')[1].toDouble() } }
        assertEquals(soma(antes), soma(depois), 0.0001)                // totais inalterados
    }

    @Test
    fun renomear_emTransacaoAbortada_naoAlteraNada() {
        insertExpense(12.5, "EUR", "Supermercado", 1000L, "Nota X", 12.5)
        insertExpense(3.2, "EUR", "Transporte", 1500L, "Autocarro", 3.2)
        val db = Expenses.get(ctx).writableDatabase
        val antes = snapshot(db)
        db.beginTransaction()
        try {
            renameExpensesCategory(db, "Supermercado", "Compras")
            // sem setTransactionSuccessful: simula falha antes do commit
            // (o call site da folha Editar usa begin/setSuccessful/end em try/finally)
        } finally { db.endTransaction() }
        assertEquals(antes, snapshot(db))                              // rollback integral
    }
}
