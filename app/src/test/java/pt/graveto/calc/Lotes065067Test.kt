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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Lotes065067Test {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    @Before fun reset() {
        val f = Expenses::class.java.getDeclaredField("db"); f.isAccessible = true
        (f.get(Expenses) as? ExpenseDb)?.close(); f.set(Expenses, null)
        ctx.deleteDatabase("graveto.db")
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().clear().commit()
    }
    private fun main(): MainActivity = Robolectric.buildActivity(MainActivity::class.java).create().get()
    @Test fun clearDefaultOnlyAfterSuccess() {
        val a=main()
        assertTrue(a.clearAfterSave)
        a.expr="12.5"
        assertTrue(a.saveExpense("Supermercado"))
        assertEquals(12.5, listExpenses(a).single().valor, 0.00001)
        assertEquals("",a.expr)
        assertFalse(a.saveExpense("Transporte")) // zero never creates a second record
        assertEquals(1,listExpenses(a).size)
    }
    @Test fun offKeepsAmountAndPersists() {
        val a=main(); a.clearAfterSave=false; a.saveState(); a.expr="7"
        assertTrue(a.saveExpense("Transporte")); assertEquals("7",a.expr)
        assertFalse(a.prefs.getBoolean("clearAfterSave",true))
    }
    @Test fun toolsNotSeededAndUserCategoryNotDeletedByGlyph() {
        val a=main()
        assertTrue(CAT_ICONS.none { it==R.drawable.ic_cat_pencil || it==R.drawable.ic_cat_plus || it==R.drawable.ic_cat_zgrid })
        val before=loadCategoriesFromDb(a)
        assertTrue(before.none { it.icon==R.drawable.ic_cat_pencil || it.icon==R.drawable.ic_cat_plus || it.icon==R.drawable.ic_cat_zgrid })
        val custom=CatDef("DEMO personalizada",R.drawable.ic_cat_pencil,0xFF00FF00.toInt())
        persistCategories(Expenses.get(a).writableDatabase,before+custom)
        assertTrue(loadCategoriesFromDb(a).contains(custom))
        assertEquals(before+custom,loadCategoriesFromDb(a)) // repeated open no duplicates or purge
    }
    @Test fun shareOnlyOnCalculator() {
        val a=main()
        a.showTab(true); assertEquals(android.view.View.VISIBLE,a.shareButton.visibility)
        a.showTab(false); assertEquals(android.view.View.GONE,a.shareButton.visibility)
        a.showTab(true); assertEquals(android.view.View.VISIBLE,a.shareButton.visibility)
    }
    @Test fun localeOverrideAndFallback() {
        val p=ctx.getSharedPreferences("graveto",Context.MODE_PRIVATE)
        p.edit().putString("language","pt").commit()
        assertEquals("Definições",languageContext(ctx).getString(R.string.ui_022))
        p.edit().putString("language","en").commit()
        assertEquals("Settings",languageContext(ctx).getString(R.string.ui_022))
        p.edit().putString("language","system").commit()
        val lang=android.content.res.Resources.getSystem().configuration.locales[0].language
        assertEquals(if(lang.startsWith("pt")) "pt" else "en",languageContext(ctx).resources.configuration.locales[0].language)
    }
}
