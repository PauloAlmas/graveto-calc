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
 * Backup JSON (v0.1.49): ida-e-volta completa, recusa de ficheiros inválidos e restauro atómico
 * (se falhar, a base fica como estava). Robolectric. Não está na lista do CI: correr à mão.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class BackupTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private val db get() = Expenses.get(ctx).writableDatabase

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun idaEVoltaPreservaPerfisCategoriasSubcategoriasERegistos() {
        persistCategories(db, listOf(CatDef("Comida", CAT_ICONS[0], 1), CatDef("Restaurante", CAT_ICONS[1], 2, "Comida")))
        val extra = createProfile(db, "Extra")
        persistCategories(db, listOf(CatDef("Z", CAT_ICONS[2], 3)), extra)
        assertTrue(insertExpense(ctx, 1000L, 12.5, "EUR", "Restaurante", "com nota", null, PROFILE_DEFAULT_ID))
        assertTrue(insertExpense(ctx, 2000L, 100.0, "THB", "Z", "", 2.5, extra))

        val json = buildBackupJson(ctx, "teste")
        val data = parseBackup(json)
        assertEquals(2, data.expenses.size)
        assertEquals(4, data.profiles.size)                 // 3 sementes + «Extra»

        // estraga a base e restaura
        db.execSQL("DELETE FROM expenses")
        deleteProfile(db, extra)
        persistCategories(db, listOf(CatDef("Outra", CAT_ICONS[3], 4)))
        restoreBackup(ctx, data)

        assertEquals(listOf("Comida", "Restaurante"), queryCategories(db).map { it.nome })
        assertEquals("Comida", queryCategories(db).first { it.nome == "Restaurante" }.parent)
        assertEquals("Extra", queryProfiles(db).first { it.id == extra }.nome)
        assertEquals(listOf("Z"), queryCategories(db, extra).map { it.nome })
        val regs = listExpenses(ctx)
        assertEquals(2, regs.size)
        val thb = regs.first { it.moeda == "THB" }
        assertEquals(extra, thb.profileId)
        assertEquals(2.5, thb.valorEur!!, 0.0001)
        assertEquals("com nota", regs.first { it.moeda == "EUR" }.nota)
    }

    @Test
    fun ficheirosInvalidosSaoRecusadosAntesDeTocarNaBase() {
        for (lixo in listOf("", "isto nao e json", "{}", "{\"format\":\"outro\",\"version\":1}",
            "{\"format\":\"graveto-backup\",\"version\":99,\"profiles\":[],\"categories\":[],\"expenses\":[]}")) {
            val falhou = try { parseBackup(lixo); false } catch (e: Exception) { true }
            assertTrue("devia recusar: $lixo", falhou)
        }
    }

    @Test
    fun restauroFalhadoNaoAlteraABase() {
        assertTrue(insertExpense(ctx, 1000L, 5.0, "EUR", "X", "", null, PROFILE_DEFAULT_ID))
        val mau = BackupData(0L, "", PROFILE_DEFAULT_ID,
            listOf(CategoryProfile(PROFILE_DEFAULT_ID, "Dia a Dia", true)),
            mapOf(PROFILE_DEFAULT_ID to listOf(CatDef("A", CAT_ICONS[0], 1), CatDef("A", CAT_ICONS[1], 2))),   // nome repetido = viola UNIQUE
            emptyList())
        val falhou = try { restoreBackup(ctx, mau); false } catch (e: Exception) { true }
        assertTrue("o restauro devia falhar", falhou)
        assertEquals("a transação desfez-se: o registo antigo continua lá", 1, listExpenses(ctx).size)
        assertFalse(queryProfiles(db).isEmpty())
    }
}
