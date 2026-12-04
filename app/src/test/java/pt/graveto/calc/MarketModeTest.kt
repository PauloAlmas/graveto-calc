package pt.graveto.calc

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Modo Mercado + Frases do Mercado: idioma por moeda, teclado, frases guardadas, backup e ecrãs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "pt")
class MarketModeTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun allViews(root: View): List<View> {
        val out = ArrayList<View>()
        fun walk(v: View) { out.add(v); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(root); return out
    }

    private fun novaMain(): MainActivity {
        val act = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        return act
    }

    private fun tecla(act: MainActivity, k: String) {
        allViews(act.marketView!!).first { it is TextView && it.text.toString() == k && it.isClickable }.performClick()
    }

    @Test
    fun idiomaPorMoeda() {
        assertEquals("lo", MarketPhrases.langKeyForCurrency("LAK"))
        assertEquals("th", MarketPhrases.langKeyForCurrency("THB"))
        assertEquals("zh", MarketPhrases.langKeyForCurrency("CNY"))
        assertEquals("vi", MarketPhrases.langKeyForCurrency("VND"))
        assertEquals("en", MarketPhrases.langKeyForCurrency("EUR"))
        assertEquals("en", MarketPhrases.langKeyForCurrency("BRL"))
        for (l in MarketPhrases.langs) assertTrue(MarketPhrases.defaults(l.key).size >= 3)
    }

    @Test
    fun tecladoSemZerosAEsquerdaTriploZeroApagarELimpar() {
        val s = MarketSession("LAK", "lo")
        s.applyKey("0"); s.applyKey("000"); assertEquals("", s.digits)
        s.applyKey("5"); s.applyKey("000"); s.applyKey("0"); s.applyKey("0"); assertEquals("50000", s.digits)
        assertEquals("50.000", marketGroup(s.digits))
        s.applyKey("⌫"); assertEquals("5000", s.digits)
        s.applyKey("C"); assertEquals("", s.digits); assertEquals("0", marketGroup(s.digits))
        for (i in 1..12) s.applyKey("1")
        assertFalse(s.applyKey("1")); assertEquals(12, s.digits.length)
    }

    @Test
    fun frasesGuardamLeemEFicamNoBackup() {
        val prefs = ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE)
        assertEquals(MarketPhrases.defaults("lo"), MarketPhrases.load(prefs, "lo"))     // nunca editado: de origem
        assertNull(MarketPhrases.rawForBackup(prefs))
        val custom = listOf(MarketPhrase("ເອົາອັນນີ້", "Levo este."), MarketPhrase("ຂໍບໍ່ໃສ່ຖົງ", "Sem saco, obrigado."))
        MarketPhrases.save(prefs, "lo", custom)
        assertEquals(custom, MarketPhrases.load(prefs, "lo"))
        assertEquals(MarketPhrases.defaults("th"), MarketPhrases.load(prefs, "th"))      // outros idiomas intactos
        MarketPhrases.save(prefs, "th", emptyList())
        assertTrue(MarketPhrases.load(prefs, "th").isEmpty())                            // lista vazia guardada manda

        val json = buildBackupJson(ctx, "teste")
        val back = parseBackup(json)
        assertNotNull(back.phrases)
        assertEquals(custom, MarketPhrases.parse(back.phrases)["lo"])

        // restaurar noutro estado: as frases voltam
        prefs.edit().clear().commit()
        restoreBackup(ctx, back)
        assertEquals(custom, MarketPhrases.load(prefs, "lo"))

        // backup antigo (sem «phrases») não apaga as atuais
        val old = org.json.JSONObject(json); old.remove("phrases")
        val oldData = parseBackup(old.toString())
        assertNull(oldData.phrases)
        restoreBackup(ctx, oldData)
        assertEquals(custom, MarketPhrases.load(prefs, "lo"))
    }

    @Test
    fun modoMercadoAbreComMoedaSelecionadaESaiComValorNaCalculadora() {
        val act = novaMain()
        val code = act.selected[act.sel]
        act.openMarketMode()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNotNull(act.marketView)
        assertEquals(code, act.market!!.code)
        // mudar a moeda de lista para outra e a frase seguir o idioma da moeda é coberto por idiomaPorMoeda
        tecla(act, "5"); tecla(act, "000")
        val texts = allViews(act.marketView!!).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue("valor no ecrã: $texts", texts.any { it.startsWith("5.000 $code") })
        // com cadeado, o X não sai
        allViews(act.marketView!!).first { it.contentDescription == "Lock" }.performClick()
        allViews(act.marketView!!).first { it.contentDescription == "Close" }.performClick()
        assertNotNull("bloqueado: não devia sair", act.marketView)
        act.onBackPressed(); assertNotNull(act.marketView)
        allViews(act.marketView!!).first { it.contentDescription == "Lock" }.performClick()   // desbloqueia
        allViews(act.marketView!!).first { it.contentDescription == "Close" }.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNull(act.marketView); assertNull(act.market)
        assertEquals(5000.0, act.currentValue()!!, 0.0001)
        assertEquals(code, act.selected[act.sel])
    }

    @Test
    fun sairSemValorNaoMexeNaCalculadora() {
        val act = novaMain()
        act.openMarketMode()
        act.marketBack()
        assertNull(act.marketView)
        assertEquals(0.0, act.currentValue()!!, 0.0)
    }

    @Test
    fun gestorAbreDoCartaoEDoMenuLateral() {
        val act = novaMain()
        act.openMarketMode()
        allViews(act.marketView!!).first { it.contentDescription == "Edit phrases" }.performClick()
        assertNotNull(act.phrasesView)
        val texts = allViews(act.phrasesView!!).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.contains("Frases do Mercado"))
        act.onBackPressed()                       // fecha o gestor, o Modo Mercado fica
        assertNull(act.phrasesView); assertNotNull(act.marketView)
        act.marketBack()
        act.openPhrasesManager()
        assertNotNull(act.phrasesView)
        act.closePhrasesManager()
    }

    @Test
    fun iconeDeLojaNaBarraSuperiorAbreOModoMercado() {
        val act = novaMain()
        val loja = allViews(act.window.decorView).first { it.contentDescription == "Modo Mercado" && it is TopIcon }
        loja.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertNotNull(act.market)
    }
}
