package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

/**
 * DatabaseModule - data persistence logic.
 *
 * Loads and saves the app state in SharedPreferences ("graveto"): rates,
 * custom currencies, selected row, favourites and the expression being edited.
 * Also includes exchange-rate updating (network) and its local cache.
 *
 * Plus EXPENSE storage in the app's own SQLite database ("graveto.db", table
 * "expenses": id, valor, moeda, categoria, data_hora, nota), with undo.
 * Listing the saved expenses belongs to the HistoryScreen (future phase).
 */

// ------------------------------------------------------------ state
internal fun MainActivity.loadState() {
    prefs = getSharedPreferences("graveto", Context.MODE_PRIVATE)
    val r = prefs.getString("rates", null)
    if (r != null) {
        val o = JSONObject(r)
        o.keys().forEach { perEur[it] = o.getDouble(it) }
        updated = prefs.getString("updated", updated)!!
    } else {
        // INDICATIVE (approximate) values only for the first launch without network
        perEur.putAll(mapOf("EUR" to 1.0, "THB" to 37.5, "BRL" to 6.12, "CNY" to 7.5,
            "LAK" to 24920.0, "USD" to 1.10, "GBP" to 0.85, "JPY" to 160.0))
    }
    val c = prefs.getString("customs", "[]")!!
    val arr = JSONArray(c)
    for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        customs.add(MainActivity.Custom(o.getString("s"), o.getString("n"), o.getString("b"), o.getDouble("r")))
    }
    // Currency order: SOURCE OF TRUTH = SQLite kv.sel (Paulo 17:06:24). If the
    // database does not have the key yet, imports the legacy order from prefs
    // (additive - the prefs key stays intact) and seeds the database.
    normalSelected.addAll(loadCurrencyOrder(this, prefs.getString("sel", "USD,EUR,GBP,JPY,CNY")!!))
    prefs.getString("favs", "")!!.split(",").filter { it.isNotBlank() }.forEach { favs.add(it) }
    expr = prefs.getString("lastExpression", "") ?: ""
    // Travel mode (07-11): own 2-currency list [country, home]; empty until first turned on.
    prefs.getString("travelList", "")!!.split(",").filter { it.isNotBlank() }.take(2).forEach { travelSelected.add(it) }
    if (travelSelected.size < 2) travelSelected.clear()
    normalSel = prefs.getInt("activeCell",0).coerceIn(0,(normalSelected.size-1).coerceAtLeast(0))
    travelSel = prefs.getInt("travelSel",0).coerceIn(0,1)
    travelHomeIdx = prefs.getInt("travelHomeIdx", 1).coerceIn(0,1)
    travelMode = prefs.getBoolean("travelMode", false) && travelSelected.size == 2
    sel = if (travelMode) travelSel else normalSel
    retainedValue = prefs.getString("preciseValue",null)?.toDoubleOrNull()?.takeIf { it.isFinite() }
    lastValidResult = prefs.getString("lastValidResult",null)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
    savedCursor = prefs.getInt("lastCursor",expr.length).coerceIn(0,expr.length)
    base = prefs.getString("base", "EUR")!!
    haptic = prefs.getBoolean("haptic", true)
    clearAfterSave = prefs.getBoolean("clearAfterSave", true)   // 066: default ON
    loadCategories()    // persisted categories (default = approved list, UI unchanged until edited)
}

internal fun MainActivity.saveState() {
    val arr = JSONArray()
    customs.forEach { arr.put(JSONObject().put("s", it.sym).put("n", it.name).put("b", it.base).put("r", it.rate)) }
    prefs.edit().putString("customs", arr.toString())
        .putString("sel", normalSelected.joinToString(","))   // legacy mirror; the SOURCE OF TRUTH is kv.sel in the database
        .putString("travelList", travelSelected.joinToString(","))
        .putBoolean("travelMode", travelMode)
        .putInt("travelSel", if (travelMode) sel else travelSel)
        .putInt("travelHomeIdx", travelHomeIdx)
        .putString("favs", favs.joinToString(","))
        .putString("base", base).putBoolean("haptic", haptic)
        .putBoolean("clearAfterSave", clearAfterSave)
        .putString("lastExpression",expr).putInt("activeCell", if (travelMode) normalSel else sel)
        .putString("preciseValue",retainedValue?.toString())
        .putString("lastValidResult",lastValidResult.toString())
        .putInt("lastCursor",activeEditor?.selectionStart?.coerceIn(0,expr.length) ?: expr.length).apply()
    saveCurrencyOrder(this, normalSelected.joinToString(","))
}

/** Currency order in the database (kv.sel) - single source of truth (Paulo 17:06:24). */
internal fun saveCurrencyOrder(ctx: android.content.Context, order: String) {
    Expenses.get(ctx).writableDatabase.execSQL(
        "INSERT OR REPLACE INTO kv (key, value) VALUES ('sel', ?)", arrayOf(order))
}

/** Reads the order from the database; if the key does not exist yet, uses the
 * prefs legacy (ADDITIVE import - nothing is deleted) and seeds the database. */
internal fun loadCurrencyOrder(ctx: android.content.Context, legacySel: String): List<String> {
    val db = Expenses.get(ctx).writableDatabase
    db.rawQuery("SELECT value FROM kv WHERE key='sel'", null).use {
        if (it.moveToFirst()) return it.getString(0).split(",")
    }
    saveCurrencyOrder(ctx, legacySel)   // seeds the database; prefs stay intact
    return legacySel.split(",")
}

// ------------------------------------------------------------ network
internal fun MainActivity.refresh() {
    if(refreshing) return
    refreshing=true
    if(ratesBoxReady() && !onConverter) renderRates()
    Thread {
        try {
            val c = URL("https://open.er-api.com/v6/latest/EUR").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            if (o.getString("result") != "success") throw Exception("api")
            val rr = o.getJSONObject("rates")
            val m = HashMap<String, Double>()
            rr.keys().forEach { m[it] = rr.getDouble(it) }
            val stamp = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.US).format(Date())
            runOnUiThread {
                refreshing=false
                history.clear(); historyFailed.clear()
                perEur.clear(); perEur.putAll(m); updated = stamp
                prefs.edit().putString("rates", rr.toString()).putString("updated", stamp).apply()
                renderAll(); toast(t(R.string.ui_052))
            }
        } catch (e: Exception) {
            runOnUiThread { refreshing=false; if(!onConverter) renderRates(); toast(t(R.string.ui_053)) }
        }
    }.apply { isDaemon = true }.start()   // neutral on Android; in JVM tests
    // a DNS wait without network does not stop the worker from ending
}

// ------------------------------------------------------------ expense storage (SQLite)

/**
 * SQLite database of the expenses.
 * Table "expenses": id, valor, moeda, categoria, data_hora, nota.
 * Simple singleton: opens on first use and lives with the app.
 * Does NOT touch the existing SharedPreferences (app state stays intact).
 */
internal class ExpenseDb(private val appCtx: Context) : SQLiteOpenHelper(appCtx, "graveto.db", null, 7) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE expenses (" +
                "id INTEGER PRIMARY KEY, " +
                "valor REAL NOT NULL, " +
                "moeda TEXT NOT NULL, " +
                "categoria TEXT NOT NULL, " +
                "data_hora INTEGER NOT NULL, " +
                "nota TEXT NOT NULL DEFAULT '', " +
                "valor_eur REAL, " +        // EUR at the rate of the MOMENT of saving; NULL if no rate
                "profile_id INTEGER)"       // active profile at record time (v5); NULL = old record
        )
        db.execSQL("CREATE TABLE kv (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        createProfilesTable(db)
        createCategoriesTable(db)
        seedBuiltinProfiles(db)
        seedProfileCategories(db)           // "Fim de Semana" and "Viagem"; "Dia a Dia" is seeded on the 1st load
    }
    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        if (oldV < 2) db.execSQL("ALTER TABLE expenses ADD COLUMN valor_eur REAL")
        // Old records keep valor_eur NULL - NEVER backfilled with a later conversion.
        if (oldV < 3) db.execSQL("CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        // v5: profiles + categories with id/profile/parent + expenses.profile_id. Runs BEFORE the
        // old steps below, which already use the new schema (profile 1 = "Dia a Dia").
        if (oldV < 5) migrateToProfiles(db, hadCategories = oldV >= 3)
        if (oldV < 3) {
            // NON-destructive migration of the legacy prefs (Paulo 16:59:30): imports
            // existing names/colours/icons/order; the prefs key stays intact.
            importLegacyCategories(appCtx, db)
        }
        if (oldV < 4) {
            // Travel categories (Paulo 05-11 22:08): INSERT OR IGNORE at the END of the
            // list - ALWAYS preserves existing order/names/colours and the records.
            seedTravelCategories(db)
        }
        if (oldV < 5) seedProfileCategories(db)   // "Fim de Semana" and "Viagem" (if empty)
        // v6 (Paulo 03-12-2026): names matching Money Manager. Only on databases already at v5 (his).
        if (oldV == 5) renameCategoriesToMoneyManager(db)
        // v7 (Paulo 03-12-2026): quick-entry order by frequency from the Money Manager export.
        if (oldV in 5..6) reorderQuickEntryMM(db)
    }
}

/** Additive seed of the travel categories IN THE "DIA A DIA" PROFILE: ignores existing names
 * (UNIQUE profile+name) and appends the new ones after the last position - user order intact. */
internal fun seedTravelCategories(db: SQLiteDatabase) {
    travelCategories().forEach { c ->
        db.execSQL("INSERT OR IGNORE INTO categories (profile_id, nome, icon, cor, pos) " +
            "SELECT ?, ?, ?, ?, COALESCE(MAX(pos), -1) + 1 FROM categories WHERE profile_id = ?",
            arrayOf(PROFILE_DEFAULT_ID, c.nome, c.icon, c.cor, PROFILE_DEFAULT_ID))
    }
}

internal object Expenses {
    @Volatile private var db: ExpenseDb? = null
    @Synchronized fun get(ctx: Context): ExpenseDb = db ?: ExpenseDb(ctx.applicationContext).also { db = it }
}

/**
 * Saves an expense: amount of the row being edited, currency of the selected row,
 * tapped category, current date/time and note (empty at this phase - future editing).
 * Shows the "Saved / Undo" bar. Protected against accidental double taps.
 */
internal fun MainActivity.saveExpense(categoria: String): Boolean {
    val now = System.currentTimeMillis()
    // 400 ms debounce PER ICON (Paulo 16:14:10, 300-500 range): accidental taps
    // on the SAME icon are ignored; intentional clicks >400 ms each save
    // a new expense, even with the same amount (e.g. 3 identical coffees).
    if (now - (lastTapAt[categoria] ?: 0L) < 400) return false
    val v = valueForSaving() ?: return false                  // expression that does not evaluate: do NOT save a previous result (07-11)
    if (v == 0.0) return false                                // amount 0 is NOT saved (Paulo 06-11)
    val moeda = selected.getOrNull(sel) ?: base               // currency of the selected row
    // Same currency (EUR in EUR): store only ONCE - without duplicating valor_eur (Paulo 06-11).
    val valorEur = if (moeda == "EUR") null else conv(v, moeda, "EUR")?.takeIf { it.isFinite() }   // rate of the MOMENT of saving
    if (!insertExpense(this, now, v, moeda, categoria, pendingNote, valorEur)) {   // note from the Pencil modal
        toast(t(R.string.ui_049))
        return false
    }
    lastTapAt[categoria] = now
    lastExpenseId = now                                       // id shown in the "Saved" notice
    // 066 (Paulo 02:26): "Clear amount after saving" (Settings, default ON).
    // ON: the active currency amount goes back to empty after saving; OFF: keeps it
    // (16:14:10 behaviour). AwaitingNewInput continues: the 1st key starts
    // a NEW number in both cases.
    if (clearAfterSave) {
        // Paulo 06-11 06:45 (point 13): the OLD amount fades out (350ms) and
        // ONLY THEN does 0,00 appear - the brain registers the save. The data is
        // cleared immediately (keys pressed during the animation are not lost).
        expr = ""; retainedValue = null; lastValidResult = 0.0
        val ev = activeEditor
        if (ev != null) {
            ev.animate().alpha(0f).setDuration(700).withEndAction {
                if (expr.isEmpty()) {   // key pressed during the fade: the new amount stays
                    updatingEditor = true; ev.setText(""); updatingEditor = false
                    refreshAmounts()
                }
                ev.animate().alpha(1f).setDuration(120).start()
            }.start()
        } else refreshAmounts()
        saveState()
    }
    awaitingNewInput = true
    pendingNote = ""                                          // the note belongs to ONE save only
    refreshInfoRow()                                          // "Today: x EUR" updates immediately
    showSavedSnack(now, v, moeda, categoria)
    // 06-11 06:45 (point 13): the 90/140ms pulse of both cases is REPLACED -
    // ON: 350ms fade above; OFF: amount stays WITHOUT any animation.
    // The visual confirmation remains in the "Saved" pill (snackbar).
    return true
}

/** Lists all records, newest first (for History / Quick View). */
/** Renames the category in ALL history records (explicit user choice when
 * renaming in the Edit sheet): only the "categoria" column changes -
 * amounts, currencies, dates, notes and valor_eur stay intact. Returns the touched rows. */
internal fun renameExpensesCategory(db: SQLiteDatabase, oldNome: String, newNome: String): Int {
    if (oldNome == newNome) return 0
    val cv = ContentValues().apply { put("categoria", newNome) }
    return db.update("expenses", cv, "categoria = ?", arrayOf(oldNome))
}

/** Renames the category ONLY in the records of profile [profileId] (old records, profile_id NULL,
 * count as "Dia a Dia"). Avoids touching another profile's history that shares the same category. */
internal fun renameExpensesCategoryInProfile(db: SQLiteDatabase, oldNome: String, newNome: String, profileId: Long): Int {
    if (oldNome == newNome) return 0
    val cv = ContentValues().apply { put("categoria", newNome) }
    return if (profileId == PROFILE_DEFAULT_ID)
        db.update("expenses", cv, "categoria = ? AND (profile_id = ? OR profile_id IS NULL)",
            arrayOf(oldNome, profileId.toString()))
    else
        db.update("expenses", cv, "categoria = ? AND profile_id = ?", arrayOf(oldNome, profileId.toString()))
}

internal fun listExpenses(ctx: android.content.Context): List<ExpenseRow> {
    val out = ArrayList<ExpenseRow>()
    val c = Expenses.get(ctx).readableDatabase.rawQuery(
        "SELECT id, valor, moeda, categoria, data_hora, nota, valor_eur, profile_id FROM expenses ORDER BY data_hora DESC", null)
    c.use {
        val eurIdx = it.getColumnIndex("valor_eur")
        val profIdx = it.getColumnIndex("profile_id")
        while (it.moveToNext()) {
            out.add(ExpenseRow(
                it.getLong(0), it.getDouble(1), it.getString(2), it.getString(3),
                it.getLong(4), it.getString(5) ?: "",
                if (it.isNull(eurIdx)) null else it.getDouble(eurIdx),
                if (it.isNull(profIdx)) null else it.getLong(profIdx)))
        }
    }
    return out
}

/** Deletes ONE record by id (History swipe). */
internal fun deleteExpense(ctx: android.content.Context, id: Long) {
    Expenses.get(ctx).writableDatabase.delete("expenses", "id = ?", arrayOf(id.toString()))
}

/** Updates the note of ONE record by id (right swipe / History quick edit). */
internal fun updateExpenseNote(ctx: android.content.Context, id: Long, nota: String): Boolean {
    val cv = ContentValues().apply {
        put("nota", nota)
    }
    return try {
        Expenses.get(ctx).writableDatabase.update("expenses", cv, "id = ?", arrayOf(id.toString())) > 0
    } catch (e: Exception) { false }
}

/** Deletes ALL records - only via "Clear All" with confirmation. */
internal fun deleteAllExpenses(ctx: android.content.Context) {
    Expenses.get(ctx).writableDatabase.delete("expenses", null, null)
}

/** Deletes ONLY the records inside [ini, fim) - "Clear Today/Yesterday" (05-11 21:35),
 * with the SAME interval criterion used by the list and by the X count. */
internal fun deleteExpensesInRange(ctx: android.content.Context, ini: Long, fim: Long) {
    Expenses.get(ctx).writableDatabase.delete("expenses", "data_hora >= ? AND data_hora < ?",
        arrayOf(ini.toString(), fim.toString()))
}

/** Saves ONE expense (used by the app and the floating window). Returns false if the database fails. */
internal fun insertExpense(
    ctx: android.content.Context, id: Long, valor: Double, moeda: String,
    categoria: String, nota: String, valorEur: Double?,
    profileId: Long = activeProfileId(ctx)          // active profile at record time
): Boolean {
    val cv = ContentValues().apply {
        put("id", id); put("valor", valor); put("moeda", moeda)
        put("categoria", categoria); put("data_hora", id); put("nota", nota)
        if (valorEur == null) putNull("valor_eur") else put("valor_eur", valorEur)
        put("profile_id", profileId)
    }
    return try {
        Expenses.get(ctx).writableDatabase.insertOrThrow("expenses", null, cv)
        true
    } catch (e: Exception) { false }
}

/** Names of the [n] most used categories (most records first; tie = the most recent). */
internal fun topCategoryNames(ctx: android.content.Context, n: Int): List<String> {
    val out = ArrayList<String>()
    val c = Expenses.get(ctx).readableDatabase.rawQuery(
        "SELECT categoria FROM expenses GROUP BY categoria ORDER BY COUNT(*) DESC, MAX(data_hora) DESC LIMIT ?",
        arrayOf(n.toString()))
    c.use { cur -> while (cur.moveToNext()) out.add(cur.getString(0)) }
    return out
}

/** Deletes EXACTLY the History filter: period [ini, fim) and, if any, only that category. */
internal fun deleteExpensesFiltered(ctx: android.content.Context, ini: Long, fim: Long, categoria: String?) {
    val db = Expenses.get(ctx).writableDatabase
    if (categoria == null) {
        db.delete("expenses", "data_hora >= ? AND data_hora < ?", arrayOf(ini.toString(), fim.toString()))
    } else {
        db.delete("expenses", "data_hora >= ? AND data_hora < ? AND categoria = ?",
            arrayOf(ini.toString(), fim.toString(), categoria))
    }
}

/** Rounds to 2 places EXACTLY like the export (String.format %.2f): the app and the
 * file always show the same amount per line (Paulo 27-11). */
internal fun round2Export(v: Double): Double = String.format(Locale.US, "%.2f", v).toDouble()

/** Sum of EUR amounts line by line ALREADY rounded as in the export - the app total
 * matches the file sum (Paulo 27-11: 234.09 = 234.09, never 234.11). */
internal fun sumEurLineRounded(values: List<Double>): Double = values.fold(0.0) { a, v -> a + round2Export(v) }

/** Total in EUR and record count in an interval [ini, fim) - EUR in EUR = the amount;
 * other currency = only the valor_eur saved at the time (no rate, no sum).
 * Line-by-line sum ALREADY rounded like the export (Paulo 27-11) - never the raw sum. */
internal fun totalEurInRange(ctx: android.content.Context, ini: Long, fim: Long): Pair<Double, Int> {
    val c = Expenses.get(ctx).readableDatabase.rawQuery(
        "SELECT CASE WHEN moeda = 'EUR' THEN valor ELSE COALESCE(valor_eur, 0) END " +
            "FROM expenses WHERE data_hora >= ? AND data_hora < ?",
        arrayOf(ini.toString(), fim.toString()))
    return c.use { cur ->
        var total = 0.0
        while (cur.moveToNext()) total += round2Export(cur.getDouble(0))
        Pair(total, cur.count)
    }
}

/** Formats the amount for the notice: 2 places with a comma, trailing zeros cut (1,33 / 900,3 / 5). */
internal fun fmtValorSnack(v: Double): String {
    var t = String.format(Locale.US, "%.2f", v).replace('.', ',')
    if (t.contains(',')) t = t.trimEnd('0').trimEnd(',')
    return t
}

/**
 * "Saved: <amount> <currency> - <category> / Undo" notice (5 s), white with
 * rounded corners (15:44:37 reference), AT THE TOP just below the blue bar,
 * floating over the list (Paulo 16:14:07). The currency shown is the record's
 * OWN (selected row) - never the EUR code glued to another amount.
 * Each notice carries its OWN id: "Undo" deletes only the visible record.
 */
internal fun MainActivity.showSavedSnack(id: Long, v: Double, moeda: String, categoria: String) {
    snackView?.let { contentBox.removeView(it) }; snackView = null
    snackHandler.removeCallbacksAndMessages(null)
    val bar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), 0, dp(8), 0)
        background = GradientDrawable().apply { setColor(0xFFFFFFFF.toInt()); cornerRadius = dp(24).toFloat() }
        elevation = dp(4).toFloat()
    }
    bar.addView(TextView(this).apply {
        text = t(R.string.ui_048) + fmtValorSnack(v) + " " + moeda + " - " + categoria
        textSize = 15f; setTextColor(0xFF1B1E24.toInt()); setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
    }, LinearLayout.LayoutParams(0, WC, 1f))
    bar.addView(TextView(this).apply {
        text = t(R.string.ui_047); textSize = 15f; setTextColor(0xFF1E7BD6.toInt()); setPadding(dp(16), 0, dp(8), 0)
        setOnClickListener {
            deleteExpense(this@showSavedSnack, id)            // deletes ONLY this notice's record
            refreshInfoRow()
            if (lastExpenseId == id) lastExpenseId = -1L
            if (snackView === bar) { contentBox.removeView(bar); snackView = null }
        }
    }, LinearLayout.LayoutParams(WC, MP))
    // Floating PILL (Paulo 16:25:03): centered wrap-content, side margins,
    // pill corners - does not cover the whole list nor the 1st currency edge to edge.
    // Max width = screen - 32dp, with ellipsized text: "Undo" is ALWAYS visible.
    contentBox.addView(bar, FrameLayout.LayoutParams(WC, dp(48), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(6) })
    bar.post {
        val maxW = contentBox.width - dp(32)
        if (bar.width > maxW) { bar.layoutParams.width = maxW; bar.layoutParams = bar.layoutParams }
    }
    snackView = bar
    bar.translationY = -dp(60).toFloat()
    bar.animate().translationY(0f).setDuration(200).start()  // slides in from the top
    snackHandler.postDelayed({
        if (snackView === bar) {
            snackView = null
            bar.animate().translationY(-dp(60).toFloat()).setDuration(180)
                .withEndAction { contentBox.removeView(bar) }.start()
        }
    }, 5000)
}

/** Graveto -> exact name in Paulo's Money Manager (strings from his xlsx). Without a clear
 * equivalent, they stay as they are: Café, Compras, Turismo, Atividades, Entretenimento, Geral,
 * Taxas e Impostos, Lavandaria, Taxas de Câmbio. */
internal val MM_RENAMES: List<Pair<String, String>> = listOf(
    "Comida de Rua" to "Comida \uD83C\uDF2E",
    "Restaurantes" to "Restaurantes \uD83C\uDF7D\uFE0F",
    "Bebidas" to "Bebidas \uD83C\uDF7E",
    "Higiene" to "Higiene \uD83E\uDEA5",
    "Saúde" to "\uD83E\uDDD8\uD83C\uDFFC Sa\u00FAde",
    "Roupa" to "Roupa",
    "Alojamento" to "\uD83D\uDECC Alojamento",
    "Transporte" to "\uD83D\uDE96 Transport",
    "Voos" to "\u2708\uFE0F Avi\u00E3o")

/** Renames, in EACH profile, categories and records. Deletes nothing: if the new name already
 * exists in the profile, the old category stays as is (the UNIQUE profile+name is not violated). */
internal fun renameCategoriesToMoneyManager(db: SQLiteDatabase) {
    val profiles = ArrayList<Long>()
    db.rawQuery("SELECT DISTINCT profile_id FROM categories", null).use { while (it.moveToNext()) profiles.add(it.getLong(0)) }
    for (p in profiles) for ((old, new) in MM_RENAMES) {
        if (old == new) continue
        val has = db.rawQuery("SELECT 1 FROM categories WHERE profile_id = ? AND nome = ?", arrayOf(p.toString(), old)).use { it.moveToFirst() }
        val clash = db.rawQuery("SELECT 1 FROM categories WHERE profile_id = ? AND nome = ?", arrayOf(p.toString(), new)).use { it.moveToFirst() }
        if (!has || clash) continue
        db.execSQL("UPDATE categories SET nome = ? WHERE profile_id = ? AND nome = ?", arrayOf(new, p, old))
        renameExpensesCategoryInProfile(db, old, new, p)
    }
}

/** Quick entry (bar and "+"), in this order and with the original Money Manager names
 * (Paulo, WhatsApp 03-12-2026 20:44). Strings copied from his export. */
internal val MM_QUICK_ORDER: List<CatDef> = listOf(
    CatDef("Comida \uD83C\uDF2E", R.drawable.ic_cat_food, 0xFFE53935.toInt()),
    CatDef("Bebidas \uD83C\uDF7E", R.drawable.ic_cat_zdrink, 0xFF8E24AA.toInt()),
    CatDef("Supermercado", R.drawable.ic_cat_cart, 0xFF1E88E5.toInt()),
    CatDef("Restaurantes \uD83C\uDF7D\uFE0F", R.drawable.ic_cat_zplate, 0xFFFB8C00.toInt()),
    CatDef("Doces e Gelados \uD83C\uDF67", R.drawable.ic_cat_zcoffee, 0xFFEC407A.toInt()),
    CatDef("Fruta e Vegetais \uD83E\uDD6D", R.drawable.ic_cat_zbag, 0xFF43A047.toInt()),
    CatDef("Carne \uD83C\uDF56 Peixe \uD83D\uDC1F", R.drawable.ic_cat_ztag, 0xFF6D4C41.toInt()),
    CatDef("\uD83E\uDDE5 Vestu\u00E1rio e Cal\u00E7ado", R.drawable.ic_cat_shirt, 0xFF3949AB.toInt()),
    CatDef("\uD83D\uDE96 Transport", R.drawable.ic_cat_bus, 0xFF00897B.toInt()))

/** Puts the 9 Money Manager ones at the start of EACH profile's list (creates the missing ones; "Roupa" becomes
 * "Vestuário e Calçado", records included). Deletes and renames nothing else; the rest follow in the current order. */
internal fun reorderQuickEntryMM(db: SQLiteDatabase) {
    val vest = MM_QUICK_ORDER[7].nome
    val profiles = ArrayList<Long>()
    db.rawQuery("SELECT DISTINCT profile_id FROM categories", null).use { while (it.moveToNext()) profiles.add(it.getLong(0)) }
    for (p in profiles) {
        fun exists(n: String) = db.rawQuery("SELECT 1 FROM categories WHERE profile_id = ? AND nome = ?", arrayOf(p.toString(), n)).use { it.moveToFirst() }
        if (exists("Roupa") && !exists(vest)) {
            db.execSQL("UPDATE categories SET nome = ? WHERE profile_id = ? AND nome = ?", arrayOf(vest, p, "Roupa"))
            renameExpensesCategoryInProfile(db, "Roupa", vest, p)
        }
        MM_QUICK_ORDER.forEach { c ->
            if (!exists(c.nome)) db.execSQL(
                "INSERT OR IGNORE INTO categories (profile_id, nome, icon, cor, pos) VALUES (?, ?, ?, ?, 100000)",
                arrayOf(p, c.nome, c.icon, c.cor))
        }
        val all = ArrayList<String>()
        db.rawQuery("SELECT nome FROM categories WHERE profile_id = ? ORDER BY pos, id", arrayOf(p.toString())).use { while (it.moveToNext()) all.add(it.getString(0)) }
        val first = MM_QUICK_ORDER.map { it.nome }
        (first + all.filter { it !in first }).forEachIndexed { i, n ->
            db.execSQL("UPDATE categories SET pos = ? WHERE profile_id = ? AND nome = ?", arrayOf(i, p, n))
        }
    }
}
