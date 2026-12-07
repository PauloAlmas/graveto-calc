package pt.graveto.calc

import android.content.ContentValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class SettingsBackupTest {

    private val ctx: android.content.Context = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db")
        f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close()
        f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun buildXlsx(rows: List<List<String>>): ByteArray {
        val shared = LinkedHashMap<String, Int>()
        for (row in rows) {
            for (cell in row) {
                if (!shared.containsKey(cell)) shared[cell] = shared.size
            }
        }
        val sharedXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"")
            append(shared.size)
            append("\" uniqueCount=\"")
            append(shared.size)
            append("\">")
            for (s in shared.keys) {
                append("<si><t xml:space=\"preserve\">")
                append(escapeXml(s))
                append("</t></si>")
            }
            append("</sst>")
        }
        val sheetXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
            append("<sheetData>")
            for (r in rows.indices) {
                append("<row r=\"")
                append(r + 1)
                append("\">")
                val row = rows[r]
                for (c in row.indices) {
                    val ref = colRef(c) + (r + 1)
                    val idx = shared[row[c]] ?: 0
                    append("<c r=\"")
                    append(ref)
                    append("\" t=\"s\"><v>")
                    append(idx)
                    append("</v></c>")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(sharedXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(sheetXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    private fun colRef(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun escapeXml(s: String): String {
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    @Test
    fun importMMStructure_xlsx_real_emojis() {
        // lixo antigo que deve ser removido
        val dbw = Expenses.get(ctx).writableDatabase
        val junk = ContentValues().apply {
            put("profile_id", 1L)
            put("nome", "LixoAntigo")
            put("icon", R.drawable.ic_cat_zstar)
            put("cor", 0xFF000000.toInt())
            put("pos", 99)
            put("export_name", "LixoAntigo")
        }
        dbw.insert("categories", null, junk)

        val rows = listOf(
            listOf("Date", "Account", "Category", "Income/Expense"),
            listOf("12/07/2026", "Laos \uD83C\uDDF1\uD83C\uDDE6", "\uD83C\uDF5C Comida", "Expenses"),
            listOf("12/07/2026", "Tailândia \uD83C\uDDF9\uD83C\uDDED", "\uD83C\uDF5C Comida", "Expenses"),
            listOf("12/07/2026", "Laos \uD83C\uDDF1\uD83C\uDDE6", "\uD83D\uDE96 Transport", "Expenses"),
            listOf("12/07/2026", "Laos \uD83C\uDDF1\uD83C\uDDE6", "\uD83D\uDE96 Transport", "Expenses"),
            listOf("12/07/2026", "Laos \uD83C\uDDF1\uD83C\uDDE6", "\uD83D\uDE96 Transport", "Expenses"),
            listOf("12/07/2026", "Tailândia \uD83C\uDDF9\uD83C\uDDED", "\uD83E\uDDF4 Higiene, Cuidados pessoais e Beleza", "Expenses")
        )
        val xlsx = buildXlsx(rows)
        val result = importMMStructureFromBytes(ctx, xlsx)
        assertEquals(2, result.accounts.size)
        assertEquals(3, result.categories.size)
        assertEquals("Laos \uD83C\uDDF1\uD83C\uDDE6", result.activeProfileName)
        assertEquals("Expenses", result.expenseLabel)
        val savedLabel = ctx.getSharedPreferences("graveto", android.content.Context.MODE_PRIVATE).getString("mm_expense_label", "")
        assertEquals("Expenses", savedLabel)

        val db = Expenses.get(ctx).readableDatabase
        db.rawQuery("SELECT export_account FROM profiles WHERE export_account = ?", arrayOf("Laos \uD83C\uDDF1\uD83C\uDDE6")).use {
            assertTrue(it.moveToFirst())
            assertEquals("Laos \uD83C\uDDF1\uD83C\uDDE6", it.getString(0))
        }

        val names = ArrayList<String>()
        val colors = ArrayList<Int>()
        db.rawQuery("SELECT export_name, cor FROM categories ORDER BY pos ASC", null).use {
            while (it.moveToNext()) { names.add(it.getString(0)); colors.add(it.getInt(1)) }
        }
        // só importadas (sem lixo antigo) e ordenadas por frequência desc
        assertEquals(listOf("\uD83D\uDE96 Transport", "\uD83C\uDF5C Comida", "\uD83E\uDDF4 Higiene, Cuidados pessoais e Beleza"), names)
        assertTrue(!names.contains("LixoAntigo"))
        // cores vivas da paleta (não cinzentas)
        val gray = 0xFF546E7A.toInt()
        assertTrue(colors.none { it == gray })
        assertEquals(PALETTE_VIBRANT[0], colors[0])
        assertEquals(PALETTE_VIBRANT[1], colors[1])

        // perfil ativo = primeira linha (mais recente / primeira no ficheiro)
        val active = ctx.getSharedPreferences("graveto", android.content.Context.MODE_PRIVATE).getLong("activeProfile", -1L)
        db.rawQuery("SELECT nome FROM profiles WHERE id = ?", arrayOf(active.toString())).use {
            assertTrue(it.moveToFirst())
            assertEquals("Laos \uD83C\uDDF1\uD83C\uDDE6", it.getString(0))
        }
    }

    @Test
    fun export_usaExportNameEsubcategoria() {
        val rows = listOf(
            listOf("Date", "Account", "Category", "Income/Expense"),
            listOf("12/07/2026", "Laos \uD83C\uDDF1\uD83C\uDDE6", "\uD83C\uDF5C Comida", "Expenses")
        )
        importMMStructureFromBytes(ctx, buildXlsx(rows))

        // despesa gravada com nome simples (como no UI) deve exportar export_name
        insertExpense(ctx, 1_700_000_000_000L, 12.5, "EUR", "Comida", "", null)
        val lookup = csvLookup(ctx)
        val label = ctx.getSharedPreferences("graveto", android.content.Context.MODE_PRIVATE).getString("mm_expense_label", "Despesa") ?: "Despesa"
        val csv = buildCsv(listExpenses(ctx), lookup, label)
        val line = csv.lineSequence().drop(1).first { it.isNotBlank() }
        val cols = line.split('\t')
        assertEquals("\uD83C\uDF5C Comida", cols[2])
        assertEquals("", cols[3])
        assertEquals("Expenses", cols[6])
        assertEquals("Tag vazia", "", cols[7])
        assertTrue(Regex("^\\d{2}:\\d{2}$").matches(cols[8]))
        assertTrue(Regex("^\\d{2}/\\d{2}/\\d{4}$").matches(cols[0]))

        // categoria manual com "Categoria/Subcategoria" no export_name
        val dbw = Expenses.get(ctx).writableDatabase
        dbw.delete("categories", null, null)
        val cv = ContentValues().apply {
            put("profile_id", 1L)
            putNull("parent_id")
            put("nome", "Comida")
            put("icon", R.drawable.ic_cat_food)
            put("cor", 0xFF546E7A.toInt())
            put("pos", 0)
            put("export_name", "\uD83C\uDF5C Comida/Comida \uD83C\uDF2E")
        }
        dbw.insert("categories", null, cv)
        dbw.delete("expenses", null, null)
        insertExpense(ctx, 1_700_000_100_000L, 3.0, "EUR", "Comida", "", null)

        val lookup2 = csvLookup(ctx)
        val csv2 = buildCsv(listExpenses(ctx), lookup2)
        val line2 = csv2.lineSequence().drop(1).first { it.isNotBlank() }
        val cols2 = line2.split('\t')
        assertEquals("\uD83C\uDF5C Comida", cols2[2])
        assertEquals("Comida \uD83C\uDF2E", cols2[3])
    }
}
