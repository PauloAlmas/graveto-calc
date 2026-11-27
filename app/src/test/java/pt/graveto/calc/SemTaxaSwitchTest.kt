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

/** Guarda 27-11: sem taxa para converter, a troca de linha (select) e o modo
 * viagem (setTravelMode) ABORTAM — o valor nunca zera («?: 0.0» antigo) nem o
 * número muda de moeda em silêncio. Com valor 0/vazio a troca é livre, e a
 * mesma moeda no outro modo mantém a expressão intacta. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SemTaxaSwitchTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun main(): MainActivity = Robolectric.buildActivity(MainActivity::class.java).create().get()

    /** Só EUR e THB têm taxa; LAK fica sem taxa (perdida num refresh, p.ex.). */
    private fun semTaxaLak(a: MainActivity) {
        a.perEur.clear(); a.perEur["EUR"] = 1.0; a.perEur["THB"] = 37.5
    }

    @Test
    fun selectSemTaxaDestinoAbortaEMantemValor() {
        val a = main(); semTaxaLak(a)
        a.normalSelected.clear(); a.normalSelected.addAll(listOf("THB", "EUR", "LAK"))
        a.sel = 0; a.expr = "100"; a.retainedValue = null
        a.select(2)                                     // destino LAK sem taxa
        assertEquals(0, a.sel)                          // troca abortada
        assertEquals("100", a.expr)                     // valor e moeda intactos
        assertNull(a.retainedValue)
    }

    @Test
    fun selectSemTaxaOrigemAbortaEMantemValor() {
        val a = main(); semTaxaLak(a)
        a.normalSelected.clear(); a.normalSelected.addAll(listOf("LAK", "EUR"))
        a.sel = 0; a.expr = "100"; a.retainedValue = null
        a.select(1)                                     // origem LAK sem taxa
        assertEquals(0, a.sel)
        assertEquals("100", a.expr)
        assertNull(a.retainedValue)
    }

    @Test
    fun selectComTaxaConverteComoAntes() {
        val a = main(); semTaxaLak(a)
        a.normalSelected.clear(); a.normalSelected.addAll(listOf("THB", "EUR"))
        a.sel = 0; a.expr = "100"; a.retainedValue = null
        a.select(1)
        assertEquals(1, a.sel)
        assertEquals(100 / 37.5, a.retainedValue!!, 1e-9)
        assertEquals("2.67", a.expr)
    }

    @Test
    fun selectValorVazioTrocaMesmoSemTaxa() {
        val a = main(); semTaxaLak(a)
        a.normalSelected.clear(); a.normalSelected.addAll(listOf("THB", "LAK"))
        a.sel = 0; a.expr = ""; a.retainedValue = null
        a.select(1)                                     // nada digitado: troca é livre
        assertEquals(1, a.sel)
        assertEquals("", a.expr)
    }

    @Test
    fun modoViagemSemTaxaAbortaTudo() {
        val a = main(); semTaxaLak(a)
        a.normalSelected.clear(); a.normalSelected.addAll(listOf("THB", "EUR"))
        a.travelSelected.clear(); a.travelSelected.addAll(listOf("LAK", "EUR"))
        a.sel = 0; a.expr = "100"; a.retainedValue = null
        a.setTravelMode(true)                           // linha de destino LAK sem taxa
        assertFalse(a.travelMode)                       // modo NÃO ligou
        assertEquals(0, a.sel)
        assertEquals("100", a.expr)                     // valor e moeda intactos
        assertNull(a.retainedValue)
    }

    @Test
    fun modoViagemComTaxaConverteComoAntes() {
        val a = main()
        a.perEur.clear(); a.perEur["EUR"] = 1.0; a.perEur["THB"] = 37.5; a.perEur["LAK"] = 24920.0
        a.normalSelected.clear(); a.normalSelected.addAll(listOf("THB", "EUR"))
        a.travelSelected.clear(); a.travelSelected.addAll(listOf("LAK", "EUR"))
        a.sel = 0; a.expr = "100"; a.retainedValue = null
        a.setTravelMode(true)
        assertTrue(a.travelMode)
        assertEquals(100 / 37.5 * 24920.0, a.retainedValue!!, 1e-6)
    }

    @Test
    fun mesmaMoedaNoModoNovoMantemExpressao() {
        val a = main()
        a.perEur.clear(); a.perEur["EUR"] = 1.0; a.perEur["THB"] = 37.5; a.perEur["LAK"] = 24920.0
        a.normalSelected.clear(); a.normalSelected.addAll(listOf("THB", "EUR"))
        a.travelSelected.clear(); a.travelSelected.addAll(listOf("THB", "EUR"))
        a.sel = 0; a.expr = "12×3"; a.retainedValue = null
        a.setTravelMode(true)                           // THB continua selecionada
        assertTrue(a.travelMode)
        assertEquals("12×3", a.expr)                    // expressão nunca reescrita
        assertNull(a.retainedValue)
    }
}
