package pt.graveto.calc

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Correção 07-11: uma expressão que não avalia (ex.: divisão por zero) já não
 * grava o resultado anterior (currentValue caía em lastValidResult).
 * Mantém: zero NÃO grava, valor retido da conversão grava, clearAfterSave. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StaleResultTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    @Before fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }
    private fun main(): MainActivity = Robolectric.buildActivity(MainActivity::class.java).create().get()

    @Test fun invalidExpressionDoesNotSaveStaleResult() {
        val a = main(); a.clearAfterSave = false
        a.expr = "12.5"
        assertTrue(a.saveExpense("Supermercado"))
        a.expr = "1÷0"                                  // não avalia
        assertNull(a.valueForSaving())
        assertFalse(a.saveExpense("Transporte"))        // antes gravava 12.5 (stale)
        assertEquals(1, listExpenses(a).size)
    }
    @Test fun retainedValueStillSaves() {
        val a = main()
        a.expr = ""; a.retainedValue = 7.0              // valor retido da conversão de moeda
        assertTrue(a.saveExpense("Transporte"))
        assertEquals(7.0, listExpenses(a).single().valor, 0.00001)
    }
    @Test fun blankWithoutRetainedDoesNotSave() {
        val a = main()
        a.expr = ""
        assertNull(a.valueForSaving())
        assertFalse(a.saveExpense("Supermercado"))
        assertEquals(0, listExpenses(a).size)
    }
    @Test fun zeroStillBlocked() {
        val a = main()
        a.expr = "0"
        assertFalse(a.saveExpense("Supermercado"))      // regra Paulo 06-11 preservada
        assertEquals(0, listExpenses(a).size)
    }
}
