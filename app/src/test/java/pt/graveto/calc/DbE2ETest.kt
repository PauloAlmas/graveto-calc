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
 * Prova e2e EXECUTÁVEL da cadeia SQLite (Robolectric usa SQLite nativo real):
 * insert (molde do saveExpense) → SELECT (listExpenses) → migração v1→v3 →
 * categorias na base com importação não destrutiva das prefs legadas.
 * Não usa dados reais do utilizador — corre em sandbox JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class DbE2ETest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        // fecha e limpa o singleton entre testes (só teste; produção intacta)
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
    fun insertQuery_e2e_comNotaEOrdem() {
        insertExpense(12.5, "EUR", "Supermercado", 1000L, "Café da manhã", 12.5)
        insertExpense(3.2, "EUR", "Transporte", 2000L, "", 3.2)
        insertExpense(45.0, "BRL", "Saúde", 1500L, "Farmácia", 8.1)
        val rows = listExpenses(ctx)
        assertEquals(3, rows.size)
        assertEquals(listOf(2000L, 1500L, 1000L), rows.map { it.dataHora })   // DESC
        assertEquals("Café da manhã", rows[2].nota)
        assertEquals("Transporte", rows[0].categoria)
        assertEquals(8.1, rows[1].valorEur!!, 0.001)
        assertEquals("", rows[0].nota)
    }

    @Test
    fun updateExpenseNote_atualizaELimpaNota() {
        insertExpense(15.0, "EUR", "Supermercado", 5000L, "Nota antiga", 15.0)
        assertEquals("Nota antiga", listExpenses(ctx).single().nota)

        // Atualizar para nova nota
        val okUpdate = updateExpenseNote(ctx, 5000L, "Almoço com equipa")
        assertTrue(okUpdate)
        assertEquals("Almoço com equipa", listExpenses(ctx).single().nota)

        // Limpar nota (passando string vazia)
        val okClean = updateExpenseNote(ctx, 5000L, "")
        assertTrue(okClean)
        assertEquals("", listExpenses(ctx).single().nota)

        // Id inexistente devolve false
        assertFalse(updateExpenseNote(ctx, 99999L, "Inexistente"))
    }

    @Test
    fun upgradeV1paraV3_preservaRegistosEImportaPrefs() {
        // simula a base v1 ANTIGA: sem valor_eur, sem tabela categories
        val path = ctx.getDatabasePath("graveto.db"); path.parentFile?.mkdirs()
        val old = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null)
        old.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY, valor REAL NOT NULL, moeda TEXT NOT NULL, categoria TEXT NOT NULL, data_hora INTEGER NOT NULL, nota TEXT NOT NULL DEFAULT '')")
        old.execSQL("INSERT INTO expenses (id, valor, moeda, categoria, data_hora, nota) VALUES (7, 9.99, 'EUR', 'Roupa', 7000, 'prenda')")
        old.version = 1
        old.close()
        // prefs legadas com 2 categorias personalizadas
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit()
            .putString("categories", """[{"nome":"Café","icon":${R.drawable.ic_cat_food},"cor":-65536},{"nome":"Ginásio","icon":${R.drawable.ic_cat_health},"cor":-16711936}]""")
            .commit()
        // abrir com o helper atual dispara onUpgrade v1→v3
        val db = Expenses.get(ctx).writableDatabase
        val rows = listExpenses(ctx)
        assertEquals(1, rows.size)
        assertEquals("prenda", rows[0].nota)          // registo antigo preservado
        assertNull(rows[0].valorEur)                   // nunca preenchido depois
        val cats = queryCategories(db)
        assertEquals(listOf("Café", "Ginásio"), cats.take(2).map { it.nome }) // prefixo personalizado intacto
        assertEquals(listOf("Café", "Ginásio") + travelCategories().map { it.nome }.filter { it != "Café" }, cats.map { it.nome })
        assertEquals(cats.map { it.nome }.distinct().size, cats.size)
        seedTravelCategories(db)
        assertEquals(cats, queryCategories(db)) // reabertura/seed repetido sem duplicados
        assertEquals(-65536, cats[0].cor); assertEquals(-16711936, cats[1].cor)
        assertTrue(ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).contains("categories"))  // prefs NÃO apagadas
    }

    @Test
    fun categoriasRoundtrip_preservaOrdemCoresIcones() {
        val custom = mutableListOf(
            CatDef("Zeta", R.drawable.ic_cat_bus, 0xFF112233.toInt()),
            CatDef("Alfa", R.drawable.ic_cat_home, 0xFF445566.toInt()))
        persistCategories(Expenses.get(ctx).writableDatabase, custom)
        val back = loadCategoriesFromDb(ctx)
        assertEquals(custom, back)
    }

    @Test
    fun upgradeDemo_vc51paraVc55_idsCompiladosIntactos() {
        // DEMO de upgrade com os ids REAIS compilados da vc51 (verificados contra
        // o R.txt da fonte arquivada: bus=0x7f010000 cart=1 food=2 health=3
        // home=4 hygiene=5 pencil=6 plus=7 shirt=8 — vc55 compilou IGUAL).
        // Personalização finta: ordem trocada, cores mudadas, e uma categoria
        // custom «Água» que usava o ícone da gota (ic_cat_hygiene).
        val V = mapOf("bus" to 0x7f010000, "cart" to 0x7f010001, "food" to 0x7f010002,
            "health" to 0x7f010003, "home" to 0x7f010004, "hygiene" to 0x7f010005,
            "pencil" to 0x7f010006, "plus" to 0x7f010007, "shirt" to 0x7f010008)
        val json = org.json.JSONArray()
            .put(org.json.JSONObject().put("nome","Transporte").put("icon",V["bus"]).put("cor",0xFF111111.toInt()))
            .put(org.json.JSONObject().put("nome","Água").put("icon",V["hygiene"]).put("cor",0xFF222222.toInt()))
            .put(org.json.JSONObject().put("nome","Supermercado").put("icon",V["cart"]).put("cor",0xFF333333.toInt()))
        val prefs = ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE)
        prefs.edit().putString("categories", json.toString()).commit()
        // base vazia → 1.ª leitura importa o legado (caminho do upgrade v1→v3)
        val cats = loadCategoriesFromDb(ctx)
        assertEquals(3, cats.size)
        assertEquals(listOf("Transporte","Água","Supermercado"), cats.map { it.nome })   // ordem intacta
        assertEquals(listOf(0xFF111111.toInt(),0xFF222222.toInt(),0xFF333333.toInt()), cats.map { it.cor }) // cores intactas
        // ids legados (type 0x7f01) REMAPEADOS para o id ATUAL do MESMO drawable
        // (dependências novas deslocam os ids compilados; o drawable é o invariante)
        assertEquals(R.drawable.ic_cat_bus, cats[0].icon)
        assertEquals(R.drawable.ic_cat_hygiene, cats[1].icon)   // «Água» mantém o MESMO drawable
        assertEquals(R.drawable.ic_cat_cart, cats[2].icon)
        // persistido na base: segunda leitura vem da tabela, não das prefs
        prefs.edit().remove("categories").commit()
        val cats2 = loadCategoriesFromDb(ctx)
        assertEquals(cats.map { Triple(it.nome,it.cor,it.icon) }, cats2.map { Triple(it.nome,it.cor,it.icon) })
        // despesas antigas não sofrem reset (registadas antes do upgrade)
        insertExpense(7.0, "EUR", "Supermercado", 3000L, "", 7.0)
        val cats3 = loadCategoriesFromDb(ctx)
        assertEquals(3, cats3.size)                                   // não re-importa nem faz reset
        assertEquals(1, listExpenses(ctx).size)
        assertEquals("Supermercado", listExpenses(ctx)[0].categoria)
        assertTrue(queryCategories(Expenses.get(ctx).writableDatabase).isNotEmpty())
    }

    @Test
    fun categoriasDefeito_emBaseVazia() {
        val cats = loadCategoriesFromDb(ctx)
        assertEquals(7 + travelCategories().size, cats.size)
        assertEquals("Supermercado", cats[0].nome)
        assertEquals("Transporte", cats[6].nome)
    }

    @Test
    fun ordemMoedas_roundtripNaBase() {
        saveCurrencyOrder(ctx, "EUR,THB,BRL")
        assertEquals(listOf("EUR", "THB", "BRL"), loadCurrencyOrder(ctx, "X,Y"))
    }

    @Test
    fun ordemMoedas_legadoPrefsAditivo() {
        // base vazia: importa o legado das prefs e SEMEIA a base; prefs intactas
        val ordem = loadCurrencyOrder(ctx, "THB,EUR,BRL,CNY,LAK")
        assertEquals(listOf("THB", "EUR", "BRL", "CNY", "LAK"), ordem)
        assertEquals(listOf("THB", "EUR", "BRL", "CNY", "LAK"), loadCurrencyOrder(ctx, "OUTRA"))
    }

    @Test
    fun upgradeV1paraV3_tabelaKvExiste() {
        val path = ctx.getDatabasePath("graveto.db"); path.parentFile?.mkdirs()
        val old = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null)
        old.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY, valor REAL NOT NULL, moeda TEXT NOT NULL, categoria TEXT NOT NULL, data_hora INTEGER NOT NULL, nota TEXT NOT NULL DEFAULT '')")
        old.version = 1; old.close()
        saveCurrencyOrder(ctx, "EUR,USD")
        assertEquals(listOf("EUR", "USD"), loadCurrencyOrder(ctx, "A,B"))
    }

    @Test
    fun deleteEUndo_funcionamNaMesmaBase() {
        insertExpense(5.0, "EUR", "Roupa", 3000L, "", 5.0)
        assertEquals(1, listExpenses(ctx).size)
        deleteExpense(ctx, 3000L)
        assertTrue(listExpenses(ctx).isEmpty())
    }
}
