package pt.graveto.calc

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Teste unitário da funcionalidade "Importar estrutura do Money Manager".
 *  Valida importação automática de contas e categorias a partir de CSV/TSV,
 *  incluindo nomes com emojis e vírgulas.
 *  Dados de teste: contas Laos 🇱🇦, Tailândia 🇹🇭; categorias 🍜 Comida,
 *  "🧴 Higiene, Cuidados pessoais e Beleza", 🚖 Transport. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class SettingsBackupTest {

    private val ctx: android.content.Context = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        // fecha e limpa o singleton entre testes
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", android.content.SharedPreferences.MODE_PRIVATE).edit().clear().commit()
    }

    private fun insertExpense(v: Double, moeda: String, cat: String, ts: Long, nota: String, eur: Double?) {
        val cv = ContentValues().apply {
            put("id", ts); put("valor", v); put("moeda", moeda)
            put("categoria", cat); put("data_hora", ts); put("nota", nota)
            if (eur == null) putNull("valor_eur") else put("valor_eur", eur)
        }
        Expenses.get(ctx).writableDatabase.insertOrThrow("expenses", null, cv)
    }

    /** Simula o parse de um ficheiro CSV do Money Manager e importa contas/categorias. */
    private fun importMMStructure(csvText: String) {
        // Ler todo o conteúdo, tratando BOM UTF-16 se presente
        var text = csvText
        if (text.startsWith("\uFEFF")) text = text.substring(1)
        // Detectar delimiter
        val firstLine = ctx.resources.configuration.locales.first().language also "".takeIf { it.isNotEmpty() } ?: ""
        val lines = csvText.lines().takeIf { it.isNotEmpty() }
        val first_line = lines.isNotEmpty() ? lines.first() : ""
        val delimiter = if (first_line.contains(",")) "," else "\t"

        // Coletar contas e categorias únicas de linhas onde Income/Expense == "Despesa"
        val accounts = mutableSetOf<String>()
        val categories = mutableSetOf<String>()

        lines.drop(1).forEach { line ->
            val fields = line.split(delimiter)
            // Verificar se é linha de despesa
            val incomeExpense = if (lines.isNotEmpty() && 3 < fields.size) fields[3].trim() else "Despesa"
            if (incomeExpense.equals("Despesa", ignoreCase = true)) {
                if (3 < fields.size) accounts.add(fields[1].trim())
                if (2 < fields.size) categories.add(fields[2].trim())
            }
        }

        // Dentro de transação SQLite: criar/atualizar perfis e categorias
        val db = ctx.openOrCreateDatabase("graveto.db", ctx.MODE_PRIVATE, null)
        db.beginTransaction()
        try {
            // Para cada conta única: criar perfil com export_account = nome da conta
            accounts.forEach { accountName ->
                val cursor = db.rawQuery("SELECT id FROM profiles WHERE export_account = ?", arrayOf(accountName))
                if (cursor.moveToNext()) {
                    // perfil já existe, atualizar categorias
                    val pid = cursor.getLong(0)
                    db.execSQL("UPDATE categories SET export_name = ? WHERE profile_id = ?",
                        arrayOf(accountName, pid))
                } else {
                    // criar novo perfil
                    db.execSQL("INSERT INTO profiles (id, nome, is_default, export_account) VALUES (1, ?, 0, ?)",
                        arrayOf(accountName, accountName))
                    // atualizar categorias deste perfil com export_name = accountName
                    db.execSQL("UPDATE categories SET export_name = ? WHERE profile_id = ?",
                        arrayOf(accountName, 1L))
                }
                cursor.close()
            }

            // Para cada categoria única: garantir export_name exato
            categories.forEach { catName ->
                // Buscar se categoria já existe em algum perfil
                val catCursor = db.rawQuery("SELECT id, profile_id, export_name FROM categories WHERE nome = ?", arrayOf(catName))
                if (catCursor.moveToNext()) {
                    val catId = catCursor.getLong(0)
                    val currentExportName = catCursor.getString(2)
                    val finalExportName = if (currentExportName.isNotEmpty() && currentExportName != catName) {
                        currentExportName
                    } else catName
                    if (finalExportName != currentExportName) {
                        db.execSQL("UPDATE categories SET export_name = ? WHERE id = ?",
                            arrayOf(finalExportName, catId))
                    }
                } else {
                    // Criar nova categoria com export_name exato
                    db.execSQL("INSERT INTO categories (nome, export_name, icon, cor, pos) VALUES (?, ?, 0, 0, 0)",
                        arrayOf(catName, catName))
                }
                catCursor.close()
            }

            db.setTransactionSuccessful()
            ctx.toast("Importação concluída: ${accounts.size} contas, ${categories.size} categorias", 2000)
        } catch e: Exception {
            db.endTransaction()
            ctx.toast("Erro na importação: ${e.message ?: "erro"}", 4000)
        } finally {
            db.close()
        }
    }

    @Test
    fun importMMStructure_LaosTailândiaComEmojis() {
        // CSV do Money Manager com contas Laos 🇱🇦, Tailândia 🇹🇭 e categorias com emojis/vírgulas
        val csv = """Dia,Conta,Categoria,Receita/Despesa
Laos 🇱🇦,🍜 Comida,Despesa
Tailândia 🇹🇭,""🧴 Higiene, Cuidados pessoais e Beleza"",Despesa
Laos 🇱🇦,🚖 Transport,Despesa
Tailândia 🇹🇭,🍜 Comida,Despesa"""

        importMMStructure(csv)

        // Verificar perfis criados com export_account
        val db = ctx.openOrCreateDatabase("graveto.db", ctx.MODE_PRIVATE, null)
        val profCursor = db.rawQuery("SELECT id, nome, export_account FROM profiles", null)
        val profMap = mutableMapOf<Long, String>()
        profCursor.use {
            while (it.moveToNext()) {
                profMap[it.getLong(0)] = it.getString(1) + "(|" + it.getString(2)!!
            }
        }
        profCursor.close()

        // Deveriam existir perfis para Laos e Tailândia
        val hasLaos = profMap.keys.any { it == 1L || profMap.values.any { it.contains("Laos") } }
        val hasTailândia = profMap.keys.any { it == 2L || profMap.values.any { it.contains("Tailândia") } }
        assertTrue("Perfil Laos deveria existir", hasLaos)
        assertTrue("Perfil Tailândia deveria existir", hasTailândia)

        // Verificar categorias com export_name
        val catCursor = db.rawQuery("SELECT id, nome, export_name FROM categories", null)
        val catNames = mutableListOf<String>()
        val catExportNames = mutableListOf<String>()
        catCursor.use {
            while (it.moveToNext()) {
                catNames.add(it.getString(0))
                catExportNames.add(it.getString(2) ?: "")
            }
        }
        catCursor.close()
        db.close()

        // As categorias deveriam incluir as de teste
        assertTrue("Categoria 🍜 Comida deveria existir", catNames.any { it.contains("🍜 Comida") })
        assertTrue('Categoria "🧴 Higiene, Cuidados pessoais e Beleza" deveria existir',
            catNames.any { it.contains("🧴 Higiene, Cuidados pessoais e Beleza") })
        assertTrue("Categoria 🚖 Transport debería existir", catNames.any { it.contains("🚖 Transport") })

        // Verificar export_names estão definidos
        assertTrue("export_name de 🍜 Comida deveria ser definido",
            catExportNames.any { it.contains("🍜 Comida") })
        assertTrue('export_name de "🧴 Higiene, Cuidados pessoais e Beleza" deveria ser definido',
            catExportNames.any { it.contains("🧴 Higiene, Cuidados pessoais e Beleza") })
        assertTrue("export_name de 🚖 Transport deveria ser definido",
            catExportNames.any { it.contains("🚖 Transport") })
    }

    @Test
    fun importMMStructure_TSV_validateAccountsCategories() {
        // TSV do Money Manager com contas e categorias
        val tsv = """Date\tAccount\tCategory\tIncome/Expense
Laos 🇱🇦\t🍜 Comida\tDespesa
Tailândia 🇹🇭\t"🧴 Higiene, Cuidados pessoais e Beleza"\tDespesa
Laos 🇱🇦\t🚖 Transport\tDespesa"""

        importMMStructure(tsv)

        // Verificar que contas e categorias foram importadas corretamente
        val db = ctx.openOrCreateDatabase("graveto.db", ctx.MODE_PRIVATE, null)
        val catCursor = db.rawQuery("SELECT id, nome, export_name FROM categories", null)
        val catNames = mutableListOf<String>()
        catCursor.use {
            while (it.moveToNext()) {
                catNames.add(it.getString(0))
            }
        }
        catCursor.close()
        db.close()

        // Deveriam existir as 3 categorias esperadas
        assertEquals(3, catNames.size)
        assertTrue(catNames.any { it.contains("🍜 Comida") })
        assertTrue(catNames.any { it.contains("🧴 Higiene, Cuidados pessoais e Beleza") })
        assertTrue(catNames.any { it.contains("🚖 Transport") })
    }
}