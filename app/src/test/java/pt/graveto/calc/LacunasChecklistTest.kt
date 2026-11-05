package pt.graveto.calc

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Provas específicas da checklist 06-11 06:40:
 * PONTO 10 — as ferramentas (Lápis/Grelha/+) NUNCA entram no seletor, na lista
 * de categorias nem na base de dados.
 * PONTO 14 — as categorias de viagem juntam-se SEM apagar/substituir as do
 * utilizador (migração não destrutiva, incluindo categoria com ícone de lápis). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LacunasChecklistTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private val toolIcons = intArrayOf(
        R.drawable.ic_cat_pencil, R.drawable.ic_cat_plus, R.drawable.ic_cat_zgrid)

    @Test
    fun ponto10_ferramentasForaDoSelectorEDosSeeds() {
        toolIcons.forEach { tool ->
            assertFalse("ferramenta no seletor CAT_ICONS", CAT_ICONS.contains(tool))
        }
        (defaultCategories() + travelCategories()).forEach { c ->
            assertFalse("ferramenta nas categorias seed: ${c.nome}", toolIcons.contains(c.icon))
        }
    }

    @Test
    fun ponto10_baseDeDadosSoTemCategorias() {
        // O 1.º arranque semeia o defeito na 1.ª leitura (loadCategoriesFromDb),
        // não no onCreate — o teste usa o MESMO caminho da app.
        loadCategoriesFromDb(ctx)
        val db = Expenses.get(ctx).writableDatabase
        assertTrue(queryCategories(db).isNotEmpty())
        val cur = db.rawQuery(
            "SELECT COUNT(*) FROM categories WHERE icon IN (?, ?, ?)",
            toolIcons.map { it.toString() }.toTypedArray())
        cur.moveToFirst()
        assertEquals("ferramentas persistidas na tabela categories", 0, cur.getInt(0))
        cur.close()
    }

    @Test
    fun ponto14_seedViagemNaoApagaExistentes() {
        val db = Expenses.get(ctx).writableDatabase
        db.execSQL("DELETE FROM categories")
        // Utilizador antigo: as 7 base + 1 personalizada que USA O ÍCONE DE LÁPIS.
        val minhas = defaultCategories().take(7).toMutableList()
        minhas.add(CatDef("Notas Rápidas", R.drawable.ic_cat_pencil, PALETTE_VIBRANT[2]))
        persistCategories(db, minhas)
        seedTravelCategories(db)   // a migração v<4
        val depois = queryCategories(db)
        assertEquals("nada apagado nem duplicado", 8 + travelCategories().size, depois.size)
        minhas.forEachIndexed { i, original ->
            assertEquals("ordem/nome preservados na pos $i", original.nome, depois[i].nome)
            assertEquals("ícone preservado na pos $i", original.icon, depois[i].icon)
        }
        assertEquals(R.drawable.ic_cat_pencil, depois[7].icon)   // lápis do utilizador intacto
        assertEquals("Restaurantes", depois[8].nome)             // viagem vem DEPOIS
    }

    @Test
    fun ponto14_importPrefsLegadasPreservaTudo() {
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit()
            .putString("categories", """[{"nome":"Casa Mãe","icon":${R.drawable.ic_cat_zgrid},"cor":-1}]""")
            .commit()
        val db = Expenses.get(ctx).writableDatabase
        db.execSQL("DELETE FROM categories")
        importLegacyCategories(ctx, db)
        val depois = queryCategories(db)
        assertEquals(1, depois.size)
        assertEquals("Casa Mãe", depois[0].nome)
        assertEquals(R.drawable.ic_cat_zgrid, depois[0].icon)   // ícone de ferramenta legado NÃO é apagado
        // a chave das prefs NUNCA é apagada
        assertTrue(ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).contains("categories"))
    }
}
