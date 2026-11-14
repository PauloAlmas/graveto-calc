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

/** Prova da exportação CSV (Paulo 17:34:41): formato PT, neutralização de fórmulas, UTF-8 sem BOM,
 * colunas Perfil e Subcategoria (v0.1.49), ficheiro real na cache e partilha pelo provider. */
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
        val lookup = CsvLookup(mapOf(1L to "Dia a Dia", 3L to "Viagem"), mapOf("3|Restaurante" to "Comida"))
        val rows = listOf(
            ExpenseRow(1704114300000L, 1234.5, "EUR", "Supermercado", 1704114300000L, "pão; \"integral\"", 1234.5, 1L),
            ExpenseRow(1704114360000L, 8.0, "USD", "=HYPERLINK(\"x\")", 1704114360000L, "+cmd", null),
            ExpenseRow(1704114420000L, 20.0, "THB", "Restaurante", 1704114420000L, "", 0.5, 3L))
        val csv = buildCsv(rows, lookup)
        val lines = csv.lines().filter { it.isNotEmpty() }
        assertFalse("sem BOM (Paulo 07-11)", csv.startsWith("\uFEFF"))
        assertEquals("Data;Hora;Perfil;Categoria;Subcategoria;Moeda;Valor;Valor EUR;Nota", lines[0])
        assertTrue("decimais PT: ${lines[1]}", lines[1].contains("1234,5"))
        assertTrue("perfil + categoria sem sub: ${lines[1]}", lines[1].contains(";Dia a Dia;Supermercado;;EUR;"))
        assertTrue("nota citada: ${lines[1]}", lines[1].contains("\"pão; \"\"integral\"\"\""))
        assertTrue("categoria = neutralizada: ${lines[2]}", lines[2].contains("'=HYPERLINK"))
        assertTrue("nota + neutralizada: ${lines[2]}", lines[2].endsWith("'+cmd"))
        assertTrue("EUR ausente fica vazio: ${lines[2]}", lines[2].contains("8;;"))
        assertTrue("sem perfil gravado = Dia a Dia: ${lines[2]}", lines[2].contains(";Dia a Dia;"))
        assertTrue("subcategoria: principal + sub: ${lines[3]}", lines[3].contains(";Viagem;Comida;Restaurante;THB;20;0,5;"))
        // dados NA BASE não foram alterados pela neutralização (só o ficheiro)
        assertEquals("=HYPERLINK(\"x\")", rows[1].categoria)
    }

    @Test
    fun csv_perfilApagadoEPerfilSemRegistoAntigo() {
        val lookup = CsvLookup(mapOf(1L to "Dia a Dia"), emptyMap())
        val csv = buildCsv(listOf(ExpenseRow(1704114300000L, 5.0, "EUR", "X", 1704114300000L, "", 5.0, 99L)), lookup)
        assertTrue(csv.lines()[1].contains(";$CSV_PROFILE_DELETED;X;;EUR;"))
    }

    @Test
    fun csv_hierarquiaLidaDaBase() {
        val db = Expenses.get(ctx).writableDatabase
        persistCategories(db, listOf(CatDef("Comida", CAT_ICONS[0], 1), CatDef("Restaurante", CAT_ICONS[1], 2, "Comida")))
        val cv = ContentValues().apply {
            put("id", 1704114300000L); put("valor", 12.0); put("moeda", "EUR")
            put("categoria", "Restaurante"); put("data_hora", 1704114300000L); put("nota", "")
            putNull("valor_eur"); put("profile_id", PROFILE_DEFAULT_ID)
        }
        db.insertOrThrow("expenses", null, cv)
        val csv = buildCsv(listExpenses(ctx), csvLookup(ctx))
        assertTrue(csv.lines()[1].contains(";Dia a Dia;Comida;Restaurante;EUR;12;"))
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
        assertEquals(CSV_HEADER, txt.lines()[0])
        assertTrue("registo sem perfil gravado = Dia a Dia", txt.contains(";Dia a Dia;Transporte;;BRL;"))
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
