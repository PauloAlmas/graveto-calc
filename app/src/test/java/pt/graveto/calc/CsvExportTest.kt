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

/** Prova da exportação Money Manager (Paulo 27-11-2026): ficheiro .txt UTF-16 LE com BOM,
 * CRLF, separador TAB, cabeçalho oficial de 11 colunas, data no formato do sistema (sem hora), decimais com
 * ponto, neutralização de fórmulas, ficheiro real na cache e partilha pelo provider.
 * (Formato anterior .csv «;» UTF-8 para Excel: substituído após validação na app Android.)
 * Mapeamento monetário validado no telemóvel 29-11-2026: Montante = valor em EUR (moeda
 * principal da app); Montante Sub + Moeda = valor e moeda ORIGINAIS do registo. O inverso
 * (original no Montante, Moeda EUR) grava baht como euros — defeito corrigido 01-12-2026. */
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
    fun csv_formatoMMeNeutralizacao() {
        // 01/01/2024 13:05 UTC = 1704114300000
        val lookup = CsvLookup(mapOf(1L to "Dia a Dia", 3L to "Viagem"), mapOf("3|Restaurante" to "Comida"))
        val rows = listOf(
            ExpenseRow(1704114300000L, 1234.5, "EUR", "Supermercado", 1704114300000L, "pão; \"integral\"", 1234.5, 1L),
            ExpenseRow(1704114360000L, 8.0, "USD", "=HYPERLINK(\"x\")", 1704114360000L, "+cmd", null),
            ExpenseRow(1704114420000L, 20.0, "THB", "Restaurante", 1704114420000L, "", 0.5, 3L))
        val csv = buildCsv(rows, lookup, "مصروف")
        assertTrue("fins de linha CRLF", csv.contains("\r\n"))
        assertFalse("sem LF solto", csv.replace("\r\n", "").contains('\n'))
        assertFalse("BOM só no ficheiro, não na string", csv.startsWith("\uFEFF"))
        val lines = csv.lines().filter { it.isNotEmpty() }
        assertEquals(CSV_HEADER, lines[0])
        lines.forEach { assertEquals("11 colunas: $it", 11, it.split('\t').size) }
        // Date MM/dd/yyyy (barras, sem hora) e Description = HH:mm
        assertTrue("Date MM/dd/yyyy: ${lines[1]}", Regex("^\\d{2}/\\d{2}/\\d{4}\t").containsMatchIn(lines[1]))
                assertTrue("Description HH:mm: ${lines[1]}", Regex("\t\u0645\u0635\u0631\u0648\u0641\t\t\\d{2}:\\d{2}\t").containsMatchIn(lines[1]))
        // linha EUR: decimais com ponto; label aprendido; Description = HH:mm
        assertTrue("decimais com ponto + label: ${lines[1]}", lines[1].contains("\t1234.5\tمصروف\t"))
        assertTrue("perfil + categoria sem sub: ${lines[1]}", lines[1].contains("\tDia a Dia\t\uD83C\uDF5C Comida\tSupermercado\t\""))
        assertTrue("nota citada (aspas duplicadas): ${lines[1]}", lines[1].contains("\"pão; \"\"integral\"\"\""))
        // linha sem valor EUR: campos Sub e Moeda vazios; neutralização de fórmulas mantida
        assertTrue("categoria = neutralizada e citada: ${lines[2]}", lines[2].contains("\"'=HYPERLINK(\"\"x\"\")\""))
        assertTrue("nota + neutralizada: ${lines[2]}", lines[2].contains("\t'+cmd\t"))
        assertTrue("Sub/Moeda vazios sem valor EUR: ${lines[2]}", Regex("\t8\tمصروف\t\t\\d{2}:\\d{2}\t\t$").containsMatchIn(lines[2]))
        assertTrue("sem perfil gravado = Dia a Dia: ${lines[2]}", lines[2].contains("\tDia a Dia\t"))
        // linha THB: hierarquia principal/sub; Montante em EUR; Sub + Moeda = valor e moeda originais
        assertTrue("hierarquia + mapeamento validado: ${lines[3]}", lines[3].contains("\tTail\u00E2ndia \uD83C\uDDF9\uD83C\uDDED\tComida\tRestaurante\t\t0.5\tمصروف\t"))
        // dados NA BASE não foram alterados pela neutralização (só o ficheiro)
        assertEquals("=HYPERLINK(\"x\")", rows[1].categoria)
    }

    @Test
    fun csv_perfilApagadoEPerfilSemRegistoAntigo() {
        val lookup = CsvLookup(mapOf(1L to "Dia a Dia"), emptyMap())
        val csv = buildCsv(listOf(ExpenseRow(1704114300000L, 5.0, "EUR", "X", 1704114300000L, "", 5.0, 99L)), lookup)
        assertTrue(csv.lines()[1].contains("\t$CSV_PROFILE_DELETED\tX\t\t"))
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
        val line = csv.lines()[1]
        assertTrue(line.contains("\tDia a Dia\tComida\tRestaurante\t\t12\tDespesa\t"))
        assertTrue(Regex("^\\d{2}/\\d{2}/\\d{4}\t").containsMatchIn(line))
        val cols = line.split('\t')
        assertEquals("Tag vazia", "", cols[7])
        assertTrue("Description HH:mm", Regex("^\\d{2}:\\d{2}$").matches(cols[8]))
    }

    @Test
    fun csv_subDoMoneyManagerSaiComAPrincipal() {
        val lookup = CsvLookup(mapOf(3L to "Viagem"), emptyMap())
        val rows = listOf(
            ExpenseRow(1L, 30000.0, "LAK", "Restaurantes \uD83C\uDF7D\uFE0F", 1L, "", 1.23, 3L),
            ExpenseRow(2L, 200000.0, "LAK", "\u2708\uFE0F Avi\u00E3o", 2L, "", 8.17, 3L))
        val l = buildCsv(rows, lookup, "Expenses").lines().filter { it.isNotEmpty() }
        assertTrue(l[1], l[1].contains("\tLaos \uD83C\uDDF1\uD83C\uDDE6\t\uD83C\uDF5C Comida\tRestaurantes \uD83C\uDF7D\uFE0F\t\t1.23\tExpenses\t"))
        assertTrue(l[1], l[1].endsWith("\t30000\tLAK"))
        val c1 = l[1].split('\t')
        assertTrue(Regex("^\\d{2}/\\d{2}/\\d{4}$").matches(c1[0]))
        assertEquals("Tag vazia", "", c1[7])
        assertTrue(Regex("^\\d{2}:\\d{2}$").matches(c1[8]))
        assertTrue(l[2], l[2].contains("\t\uD83D\uDE96 Transport\t\u2708\uFE0F Avi\u00E3o\t\t8.17\t"))
    }

    @Test
    fun migracaoV6_renomeiaCategoriasERegistosSemPerderNada() {
        val db = Expenses.get(ctx).writableDatabase
        val before = db.rawQuery("SELECT COUNT(*) FROM categories", null).use { it.moveToFirst(); it.getInt(0) }
        insertExpense(ctx, 1704114300000L, 5.0, "EUR", "Restaurantes", "", null, 3L)
        insertExpense(ctx, 1704114400000L, 7.0, "EUR", "Transporte", "", null, 2L)
        renameCategoriesToMoneyManager(db)
        val after = db.rawQuery("SELECT COUNT(*) FROM categories", null).use { it.moveToFirst(); it.getInt(0) }
        assertEquals("nenhuma categoria perdida", before, after)
        val cats = listExpenses(ctx).map { it.categoria }
        assertTrue(cats.toString(), cats.contains("Restaurantes \uD83C\uDF7D\uFE0F") && cats.contains("\uD83D\uDE96 Transport"))
        assertEquals(2, cats.size)
        val names = db.rawQuery("SELECT nome FROM categories", null).use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
        assertFalse(names.contains("Restaurantes")); assertTrue(names.contains("Restaurantes \uD83C\uDF7D\uFE0F"))
        assertTrue("sem equivalente claro fica", names.contains("Compras"))
    }

    @Test
    fun migracaoV7_ordemMoneyManagerNoInicioSemPerder() {
        val db = Expenses.get(ctx).writableDatabase
        db.execSQL("INSERT OR IGNORE INTO categories (profile_id, nome, icon, cor, pos) VALUES (3, 'Roupa', ${R.drawable.ic_cat_shirt}, 1, 50)")
        insertExpense(ctx, 1704114300000L, 5.0, "EUR", "Roupa", "", null, 3L)
        val before = db.rawQuery("SELECT COUNT(*) FROM categories WHERE profile_id = 3", null).use { it.moveToFirst(); it.getInt(0) }
        reorderQuickEntryMM(db)
        val names = db.rawQuery("SELECT nome FROM categories WHERE profile_id = 3 ORDER BY pos", null).use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
        assertEquals(MM_QUICK_ORDER.map { it.nome }, names.take(9))
        assertEquals(before + 8, names.size)
        assertTrue(names.contains("Compras"))
        assertEquals("\uD83E\uDDE5 Vestu\u00E1rio e Cal\u00E7ado", listExpenses(ctx).first { it.dataHora == 1704114300000L }.categoria)
        reorderQuickEntryMM(db)
        assertEquals(names, db.rawQuery("SELECT nome FROM categories WHERE profile_id = 3 ORDER BY pos", null).use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() })
    }

    @Test
    fun csv_datasPT() {
        val csv = buildCsv(listOf(ExpenseRow(1704114300000L, 1.0, "EUR", "Saúde", 1704114300000L, "", 1.0)), expenseLabel = "Despesa")
        val line = csv.lines()[1]
        assertTrue("data MM/dd/yyyy: $line", Regex("^\\d{2}/\\d{2}/\\d{4}\t").containsMatchIn(line))
        val cols = line.split('\t')
        assertEquals("Tag vazia", "", cols[7])
        assertTrue("Description HH:mm", Regex("^\\d{2}:\\d{2}$").matches(cols[8]))
        assertEquals("Despesa", cols[6])
    }

    @Test
    fun exportarFicheiroRealEPartilha() {
        insertExpense(1704114300000L, 42.25, "BRL", "Transporte", "metro à sé; teste", 8.1)
        val act = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val f = act.exportCsvFile()
        assertNotNull("export falhou", f)
        assertTrue(f!!.name.matches(Regex("graveto-despesas-[0-9]{8}-[0-9]{6}[.]txt")))
        // UTF-16 LE COM BOM (FF FE): é assim que o Money Manager lê o .txt
        val bytes = f.readBytes()
        assertTrue("ficheiro não vazio", bytes.size > 4)
        assertEquals("BOM FF", 0xFF.toByte(), bytes[0])
        assertEquals("BOM FE", 0xFE.toByte(), bytes[1])
        val txt = String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        assertEquals(CSV_HEADER, txt.lines()[0])
        assertTrue("registo sem perfil gravado = Dia a Dia", txt.contains("\tDia a Dia\tTransporte\t\t"))
        assertTrue(txt.contains("Transporte"))
        assertTrue("Montante em EUR, decimais com ponto", txt.contains("\t8.1\tDespesa\t"))
        assertTrue("Sub + Moeda = valor e moeda originais", Regex("\tDespesa\t\t\\d{2}:\\d{2}\t42\\.25\tBRL").containsMatchIn(txt))
        val dataLine = txt.lines().filter { it.isNotEmpty() }[1]
        assertTrue("Date MM/dd/yyyy", Regex("^\\d{2}/\\d{2}/\\d{4}\t").containsMatchIn(dataLine))
        assertTrue("nota com «;» já não precisa de aspas (separador é TAB)", txt.contains("\tmetro à sé; teste\t"))
        assertEquals(1, txt.lines().filter { it.isNotEmpty() }.size - 1)  // 1 registo + cabeçalho
        // o provider serve o ficheiro gerado (caminho REAL da partilha)
        val uri = android.net.Uri.parse("content://" + act.packageName + ".results/" + f.name)
        val p = ResultsProvider()
        p.attachInfo(ctx, null)
        assertEquals("text/plain", p.getType(uri))
        val cur = p.query(uri, null, null, null, null)   // MatrixCursor: nome+tamanho servíveis
        assertTrue(cur.moveToFirst()); cur.close()
        f.delete()
    }

    @Test
    fun csv_exportAccountDoPerfil() {
        // Testa que o exportAccount do perfil é usado na coluna Account
        // O exportNames mapeia categoria -> nome Money Manager
        val lookup = CsvLookup(
            mapOf(1L to "Dia a Dia", 3L to "Viagem"),
            mapOf(),
            mapOf("Supermercado" to "🍜 Supermercado")
        )
        val rows = listOf(
            ExpenseRow(1704114300000L, 10.0, "EUR", "Supermercado", 1704114300000L, "", 10.0, 1L)
        )
        val csv = buildCsv(rows, lookup)
        val lines = csv.lines().filter { it.isNotEmpty() }
        // Linha deve usar o nome do perfil 1 (Dia a Dia) - sem moeda estrangeira
        assertTrue("Account = Dia a Dia: ${lines[1]}", lines[1].contains("\tDia a Dia\t"))
        // Perfil 3 (Viagem) com categoria e EUR - mmConta mapeia Viagem+EUR para Laos (default viagem)
        val rows2 = listOf(
            ExpenseRow(1704114400000L, 20.0, "EUR", "Restaurante", 1704114400000L, "", 20.0, 3L)
        )
        val csv2 = buildCsv(rows2, lookup)
        val lines2 = csv2.lines().filter { it.isNotEmpty() }
        assertTrue("Account = Laos (Viagem/EUR): ${lines2[1]}", lines2[1].contains("Laos"))
    }

    @Test
    fun csv_exportNameDaCategoria() {
        // Testa que o exportName da categoria é usado na coluna Category
        val lookup = CsvLookup(
            mapOf(1L to "Dia a Dia"),
            mapOf(),
            mapOf("Supermercado" to "🍜 Supermercado")
        )
        val rows = listOf(
            ExpenseRow(1704114300000L, 10.0, "EUR", "Supermercado", 1704114300000L, "", 10.0, 1L)
        )
        val csv = buildCsv(rows, lookup)
        val lines = csv.lines().filter { it.isNotEmpty() }
        // Deve usar o exportName "🍜 Supermercado"
        assertTrue("Category = 🍜 Supermercado: ${lines[1]}", lines[1].contains("\t🍜 Supermercado\t"))
        // Categoria sem exportName usa o nome normal
        val lookup2 = CsvLookup(
            mapOf(1L to "Dia a Dia"),
            mapOf(),
            emptyMap()
        )
        val rows2 = listOf(
            ExpenseRow(1704114400000L, 5.0, "EUR", "Teste", 1704114400000L, "", 5.0, 1L)
        )
        val csv2 = buildCsv(rows2, lookup2)
        val lines2 = csv2.lines().filter { it.isNotEmpty() }
        assertTrue("Category = Teste (padrão): ${lines2[1]}", lines2[1].contains("\tTeste\t"))
    }

    @Test
    fun csv_formatoTSV10ColunasComExport() {
        // Testa o formato TSV exato com 11 colunas incluindo exportAccount e exportName
        val lookup = CsvLookup(
            mapOf(1L to "Minhas Viagens", 2L to "Conta Poupança"),
            mapOf(),
            mapOf("Supermercado" to "🍜 Supermercado", "Restaurante" to "🍜 Comida")
        )
        val rows = listOf(
            ExpenseRow(1704114300000L, 1234.5, "EUR", "Supermercado", 1704114300000L, "nota do usuário", 1234.5, 1L)
        )
        val csv = buildCsv(rows, lookup)
        val rawLines = csv.lines().filter { it.isNotEmpty() }
        // testa header de 11 colunas
        assertEquals("cabeçalho de 11 colunas", CSV_HEADER, rawLines[0])
        rawLines.forEach { assertEquals("11 colunas: $it", 11, it.split('\t').size) }
        // testa linha de dados tem 11 colunas
        val dataLines = rawLines.filter { it != rawLines[0] }
        assertTrue("linha de dados tem 11 colunas: ${dataLines[0]}", dataLines[0].split('\t').size == 11)
        // Verifica valores esperados
        assertTrue("conta = Minhas Viagens", dataLines[0].contains("\tMinhas Viagens\t"))
        assertTrue("categoria = Supermercado", dataLines[0].contains("Supermercado"))
        // subcatégoria vazia (coluna 4 vazia entre dois TABs)
        assertTrue("subcategoria vazia", dataLines[0].contains("\t\t"))
        // montante em EUR com ponto (label default) + Tag vazio + Description HH:mm
        assertTrue("montante em EUR com ponto", dataLines[0].contains("\t1234.5\tDespesa\t\t"))
        val cols0 = dataLines[0].split('\t')
        assertEquals("Tag vazia", "", cols0[7])
        assertTrue("Description HH:mm", Regex("^\\d{2}:\\d{2}$").matches(cols0[8]))
        // montante sub vazio (quando moeda = EUR)
        assertTrue("montante sub vazio (EUR)", dataLines[0].endsWith("\t\t"))
        // data MM/dd/yyyy (sem hora)
        assertTrue("Date MM/dd/yyyy", Regex("^\\d{2}/\\d{2}/\\d{4}\t").containsMatchIn(dataLines[0]))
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
