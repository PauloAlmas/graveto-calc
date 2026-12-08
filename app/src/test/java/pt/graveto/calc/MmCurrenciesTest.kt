package pt.graveto.calc

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Moedas suportadas pelo Money Manager (0.1.63): LAK, THB, CNY, BRL, EUR. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class MmCurrenciesTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun row(id: Long, moeda: String, eur: Double?) =
        ExpenseRow(id, 10.0, moeda, "Cat", id, "", eur)

    private val rows = listOf(
        row(1, "LAK", 0.5), row(2, "THB", 0.3), row(3, "CNY", 1.2),
        row(4, "BRL", 1.7), row(5, "EUR", 10.0))

    @Test
    fun missing_brlFalta() {
        assertEquals(listOf("BRL"), missingMmCurrencies(rows, setOf("CNY", "EUR", "LAK", "THB")))
    }

    @Test
    fun missing_listaVaziaNaoAvisa() {
        assertTrue(missingMmCurrencies(rows, emptySet()).isEmpty())
    }

    @Test
    fun missing_eurNuncaFalta() {
        assertTrue(missingMmCurrencies(listOf(row(1, "EUR", 5.0)), setOf("THB")).isEmpty())
    }

    @Test
    fun missing_semEquivalenteEurNaoConta() {
        assertTrue(missingMmCurrencies(listOf(row(1, "BRL", null)), setOf("THB")).isEmpty())
    }

    @Test
    fun currenciesFromRows_normaliza() {
        val t = listOf(listOf("Currency"), listOf("LAK"), listOf("thb"), listOf(""), listOf("xx"))
        assertEquals(setOf("LAK", "THB"), currenciesFromRows(t, 0))
        assertTrue(currenciesFromRows(t, -1).isEmpty())
    }

    @Test
    fun normalizeIso_casos() {
        assertEquals("BRL", normalizeIso(" brl "))
        assertNull(normalizeIso("BRLX"))
        assertNull(normalizeIso(null))
    }

    @Test
    fun saveLoad_roundTripDedupeOrdem() {
        saveMmSupportedCurrencies(ctx, listOf("thb", "LAK", "THB", "BRL", "x", "CNY", "EUR"))
        assertEquals(listOf("BRL", "CNY", "EUR", "LAK", "THB"), loadMmSupportedCurrencies(ctx).toList())
    }

    @Test
    fun sqliteMagic() {
        assertTrue(isSqliteBytes("SQLite format 3\u0000abc".toByteArray(Charsets.ISO_8859_1)))
        assertFalse(isSqliteBytes("abc".toByteArray()))
    }

    @Test
    fun readCurrencyTable_ignoraApagadas() {
        val db = SQLiteDatabase.create(null)
        db.execSQL("CREATE TABLE CURRENCY (ISO TEXT, IS_DEL INTEGER)")
        for ((iso, d) in listOf("LAK" to 0, "THB" to 0, "CNY" to 0, "BRL" to 1, "EUR" to 0))
            db.execSQL("INSERT INTO CURRENCY VALUES ('$iso', $d)")
        assertEquals(setOf("CNY", "EUR", "LAK", "THB"), readCurrencyTable(db))
        db.close()
    }

    @Test
    fun buildCsv_continuaCom10Colunas() {
        val lookup = CsvLookup(mapOf(1L to "Dia a Dia"), emptyMap())
        val csv = buildCsv(listOf(ExpenseRow(1704114300000L, 20.0, "THB", "X", 1704114300000L, "", 0.5, 1L)), lookup, "Despesa")
        csv.lines().filter { it.isNotEmpty() }.forEach { assertEquals(10, it.split('\t').size) }
    }
}
