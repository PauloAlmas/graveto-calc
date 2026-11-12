package pt.graveto.calc

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Perfis de contexto (base v5): sementes, subcategorias na base, duplicar/apagar e o perfil gravado
 * em cada despesa. Robolectric (SQLite real). Não está na lista do CI: correr à mão.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class ProfilesTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private val db get() = Expenses.get(ctx).writableDatabase

    @Test
    fun baseNovaTemOsTresPerfisSemente() {
        val perfis = queryProfiles(db)
        assertEquals(listOf("Dia a Dia", "Fim de Semana", "Viagem"), perfis.map { it.nome })
        assertTrue(perfis[0].isDefault)
        assertFalse(perfis[1].isDefault)
        assertTrue(queryCategories(db, PROFILE_WEEKEND_ID).isNotEmpty())
        assertEquals(travelCategories().map { it.nome }, queryCategories(db, PROFILE_TRAVEL_ID).map { it.nome })
    }

    @Test
    fun subcategoriasGravamESaoLidasComPai() {
        val l = listOf(CatDef("A", CAT_ICONS[0], 1), CatDef("a1", CAT_ICONS[1], 2, "A"), CatDef("B", CAT_ICONS[2], 3))
        persistCategories(db, l)
        assertEquals(l, queryCategories(db))
    }

    @Test
    fun duplicarPerfilCopiaAsCategoriasEFicaIndependente() {
        persistCategories(db, listOf(CatDef("A", CAT_ICONS[0], 1), CatDef("a1", CAT_ICONS[1], 2, "A")))
        val novo = duplicateProfile(db, PROFILE_DEFAULT_ID, "Cópia")
        assertEquals(queryCategories(db), queryCategories(db, novo))
        persistCategories(db, listOf(CatDef("Só", CAT_ICONS[3], 4)), novo)
        assertEquals(listOf("A", "a1"), queryCategories(db).map { it.nome })
    }

    @Test
    fun apagarPerfilRemoveCategoriasMasNaoOsRegistos() {
        val id = createProfile(db, "Teste")
        persistCategories(db, listOf(CatDef("Z", CAT_ICONS[0], 1)), id)
        assertTrue(insertExpense(ctx, 1000L, 5.0, "EUR", "Z", "", null, id))
        assertTrue(deleteProfile(db, id))
        assertTrue(queryCategories(db, id).isEmpty())
        assertEquals(1, listExpenses(ctx).size)
        assertFalse("os perfis-semente não se apagam", deleteProfile(db, PROFILE_TRAVEL_ID))
    }

    @Test
    fun despesaGuardaOPerfilAtivo() {
        setActiveProfileId(ctx, PROFILE_TRAVEL_ID)
        assertTrue(insertExpense(ctx, 2000L, 7.0, "EUR", "Voos", "", null))
        val perfil = db.rawQuery("SELECT profile_id FROM expenses WHERE id = 2000", null).use {
            it.moveToFirst(); it.getLong(0)
        }
        assertEquals(PROFILE_TRAVEL_ID, perfil)
    }
}
