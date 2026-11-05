package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Prova da exportação CSV (Paulo 17:34:41): formato PT, neutralização de
 * fórmulas, UTF-8+BOM, ficheiro real na cache e partilha pelo provider. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class CsvExportTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun insertExpense(id: Long, v: Double, moeda: String, cat: String, nota: String, eur: Double?) {
        val cv = ContentValues().apply {
            put("id", id); put("valor", v); put("moeda", moeda)
            put("categoria", cat); put("data_hora", id); put("nota", nota)
            if (eur == null) putNull("valor_eur") else put("valor_eur", eur)
        }
        Expenses.get(ctx).writableDatabase.insertOrThrow("expenses", null, cv)
    }

    @Test
    fun csv_formatoPTeNeutralizacao() {
        // 01/01/2024 13:05 UTC = 1704114300000
        val rows = listOf(
            ExpenseRow(1704114300000L, 1234.5, "EUR", "Supermercado", 1704114300000L, "pão; \"integral\"", 1234.5),
            ExpenseRow(1704114360000L, 8.0, "USD", "=HYPERLINK(\"x\")", 1704114360000L, "+cmd", null))
        val csv = buildCsv(rows)
        val lines = csv.lines().filter { it.isNotEmpty() }
        assertTrue(csv.startsWith("﻿"))                       // BOM UTF-8
        assertEquals("Data;Hora;Categoria;Moeda;Valor;Valor EUR;Nota", lines[0].removePrefix("\uFEFF"))
        assertTrue("decimais PT: ${lines[1]}", lines[1].contains("1234,5"))
        assertTrue("nota citada: ${lines[1]}", lines[1].contains("\"pão; \"\"integral\"\"\""))
        assertTrue("categoria = neutralizada: ${lines[2]}", lines[2].contains("'=HYPERLINK"))
        assertTrue("nota + neutralizada: ${lines[2]}", lines[2].endsWith("'+cmd"))
        assertTrue("EUR ausente fica vazio: ${lines[2]}", lines[2].contains("8;;"))
        // dados NA BASE não foram alterados pela neutralização (só o ficheiro)
        assertEquals("=HYPERLINK(\"x\")", rows[1].categoria)
    }

    @Test
    fun csv_datasPT() {
        val csv = buildCsv(listOf(ExpenseRow(1704114300000L, 1.0, "EUR", "Saúde", 1704114300000L, "", 1.0)))
        val line = csv.lines()[1]
        assertTrue("data dd/MM/yyyy: $line", line.startsWith("01/01/2024;"))
    }

    @Test
    fun exportarFicheiroRealEPartilha() {
        insertExpense(1704114300000L, 42.25, "BRL", "Transporte", "metro à sé; teste", 8.1)
        val act = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val f = act.exportCsvFile()
        assertNotNull("export falhou", f)
        assertTrue(f!!.name.matches(Regex("graveto-despesas-[0-9]{8}-[0-9]{6}[.]csv")))
        val txt = f.readText(Charsets.UTF_8)
        assertTrue(txt.contains("Transporte"))
        assertTrue(txt.contains("42,25"))
        assertTrue(txt.contains("8,1"))
        assertTrue(txt.contains("\"metro à sé; teste\""))
        assertEquals(1, txt.lines().filter { it.isNotEmpty() }.size - 1)  // 1 registo + cabeçalho
        // o provider serve o ficheiro gerado (caminho REAL da partilha)
        val uri = android.net.Uri.parse("content://" + act.packageName + ".results/" + f.name)
        val p = ResultsProvider()
        p.attachInfo(ctx, null)
        assertEquals("text/csv", p.getType(uri))
        val cur = p.query(uri, null, null, null, null)   // MatrixCursor: nome+tamanho servíveis
        assertTrue(cur.moveToFirst()); cur.close()
        f.delete()
    }

    @Test
    fun exportarSemRegistos_naoCriaFicheiro() {
        val act = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull(act.exportCsvFile())
        val dir = java.io.File(act.cacheDir, "exports")
        assertTrue(!dir.exists() || dir.listFiles()!!.isEmpty())
    }
}
