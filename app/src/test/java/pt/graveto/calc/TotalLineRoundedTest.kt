package pt.graveto.calc

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Total EUR = soma das linhas JÁ arredondadas como o export %.2f (Paulo 27-11-2026).
 * Defeito visto pelo Paulo 26-11: a app mostrava 234,11 e o ficheiro somava 234,09,
 * porque o total arredondava só no fim e o ficheiro arredonda cada linha.
 * Regra: cada linha arredonda EXATAMENTE como o export (String.format %.2f) e o
 * total é a soma dessas linhas — app e ficheiro batem sempre certo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class TotalLineRoundedTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun cadaLinhaArredondaComoOFormatDoExport() {
        // 1.005 em binário é 1.0049999… — o export (%.2f) escreve 1.00; a app tem de seguir o mesmo.
        val vs = listOf(1.005, 2.005, 2.675, 0.125, 100.004, 134.086, 0.1, 999.999, 5.5, 0.0)
        vs.forEach { v ->
            assertEquals(
                String.format(java.util.Locale.US, "%.2f", v).toDouble(),
                round2Export(v), 1e-12)
        }
    }

    @Test
    fun somaLinhaALinhaBateComAFicheiro() {
        // Soma crua arredondada no fim daria 3.01; o ficheiro soma 1.00 + 2.00 = 3.00.
        assertEquals(3.00, sumEurLineRounded(listOf(1.005, 2.005)), 1e-9)
        // Propriedade: o total = soma dos valores JÁ formatados como no export, para quaisquer linhas.
        val vs = listOf(100.004, 134.086, 2.675, 0.125, 7.7, 0.333)
        val esperado = vs.fold(0.0) { a, v -> a + String.format(java.util.Locale.US, "%.2f", v).toDouble() }
        assertEquals(esperado, sumEurLineRounded(vs), 1e-9)
    }

    @Test
    fun vaziaEUmRegisto() {
        assertEquals(0.0, sumEurLineRounded(emptyList()), 1e-9)
        assertEquals(5.5, sumEurLineRounded(listOf(5.5)), 1e-9)
    }

    @Test
    fun totalDoDiaNaBaseSomaLinhasArredondadas() {
        assertTrue(insertExpense(ctx, 1000L, 1.005, "EUR", "X", "", null))
        assertTrue(insertExpense(ctx, 2000L, 2.005, "THB", "X", "", 2.005))
        val (tot, n) = totalEurInRange(ctx, 0L, Long.MAX_VALUE)
        assertEquals(2, n)                 // a contagem de registos fica inalterada
        assertEquals(3.00, tot, 1e-9)      // 1.00 + 2.00, como o ficheiro; NÃO 3.01 da soma crua
    }
}
