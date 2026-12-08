package pt.graveto.calc

import android.app.AlertDialog
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale

/** Currencies that Paulo's Money Manager accepts (CURRENCY table, IS_DEL=0), stored
 *  in SharedPreferences "graveto" -> mm_supported_currencies as text "BRL,CNY,EUR".
 *  Empty = unknown (no warning is shown). Context functions do not use toast(). */
internal const val PREF_MM_CURRENCIES = "mm_supported_currencies"

private val ISO_RE = Regex("^[A-Z]{3}$")

internal fun normalizeIso(raw: String?): String? {
    val v = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
    return if (ISO_RE.matches(v)) v else null
}

internal fun loadMmSupportedCurrencies(ctx: Context): Set<String> {
    val s = ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE)
        .getString(PREF_MM_CURRENCIES, "") ?: ""
    val out = java.util.TreeSet<String>()
    for (p in s.split(',')) normalizeIso(p)?.let { out.add(it) }
    return out
}

internal fun saveMmSupportedCurrencies(ctx: Context, codes: Collection<String>) {
    val clean = java.util.TreeSet<String>()
    for (c in codes) normalizeIso(c)?.let { clean.add(it) }
    ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit()
        .putString(PREF_MM_CURRENCIES, clean.joinToString(","))
        .apply()
}

/** Currencies from the Currency/Moeda column of a tabular file (colCur < 0 = no such column). */
internal fun currenciesFromRows(rows: List<List<String>>, colCur: Int): Set<String> {
    val out = java.util.TreeSet<String>()
    if (colCur < 0) return out
    for (r in 1 until rows.size) {
        val row = rows[r]
        if (colCur < row.size) normalizeIso(row[colCur])?.let { out.add(it) }
    }
    return out
}

/** Currencies used in the records written to the export's Currency column (same rule as buildCsv:
 *  valorEur != null and moeda != EUR) that are NOT in [supported]. Sorted. */
internal fun missingMmCurrencies(rows: List<ExpenseRow>, supported: Set<String>): List<String> {
    if (supported.isEmpty()) return emptyList()
    val used = java.util.TreeSet<String>()
    for (r in rows) {
        if (r.valorEur != null && r.moeda != "EUR") normalizeIso(r.moeda)?.let { used.add(it) }
    }
    return used.filter { it !in supported }
}

internal fun isSqliteBytes(b: ByteArray): Boolean {
    val magic = "SQLite format 3".toByteArray(Charsets.US_ASCII)
    if (b.size < magic.size) return false
    for (i in magic.indices) if (b[i] != magic[i]) return false
    return true
}

/** Reads the ISO codes of the IS_DEL=0 rows of the CURRENCY table. Column names discovered with
 *  PRAGMA table_info (Money Manager uses ISO and IS_DEL; variants are accepted). */
internal fun readCurrencyTable(db: SQLiteDatabase): Set<String> {
    val cols = ArrayList<String>()
    db.rawQuery("PRAGMA table_info(CURRENCY)", null).use {
        val ix = it.getColumnIndex("name")
        while (it.moveToNext()) cols.add(it.getString(ix))
    }
    if (cols.isEmpty()) throw IllegalArgumentException("CURRENCY table not found")
    val up = cols.map { it.uppercase(Locale.ROOT) }
    var isoIdx = -1
    for (want in listOf("ISO", "CURRENCY_ISO", "ISO_CODE", "CURRENCY_CODE", "CODE")) {
        val k = up.indexOf(want)
        if (k >= 0) { isoIdx = k; break }
    }
    if (isoIdx < 0) isoIdx = up.indexOfFirst { it.contains("ISO") }
    if (isoIdx < 0) throw IllegalArgumentException("ISO column not found in CURRENCY")
    val isoName = cols[isoIdx]
    val delIdx = up.indexOf("IS_DEL")
    val delName: String? = if (delIdx >= 0) cols[delIdx] else null
    val sql = "SELECT \"" + isoName + "\" FROM CURRENCY" +
        (if (delName != null) " WHERE \"" + delName + "\" = 0" else "")
    val out = java.util.TreeSet<String>()
    db.rawQuery(sql, null).use {
        while (it.moveToNext()) normalizeIso(it.getString(0))?.let { c -> out.add(c) }
    }
    return out
}

/** Opens the bytes of a .sqlite backup in a temporary (read-only) copy and returns the currencies. */
internal fun readMmCurrenciesFromSqlite(ctx: Context, bytes: ByteArray): Set<String> {
    val tmp = File.createTempFile("mm_backup_", ".sqlite", ctx.cacheDir)
    var db: SQLiteDatabase? = null
    try {
        tmp.writeBytes(bytes)
        db = SQLiteDatabase.openDatabase(tmp.path, null, SQLiteDatabase.OPEN_READONLY)
        return readCurrencyTable(db)
    } finally {
        try { db?.close() } catch (_: Exception) {}
        tmp.delete()
    }
}

/** Pre-export warning. Calls [onExport] right away if nothing is missing, or after "Export anyway". */
internal fun MainActivity.exportWithCurrencyCheck(onExport: () -> Unit) {
    val supported = loadMmSupportedCurrencies(this)
    val missing = if (supported.isEmpty()) emptyList() else missingMmCurrencies(listExpenses(this), supported)
    if (missing.isEmpty()) { onExport(); return }
    val msg = t(R.string.mm_missing_message, missing.joinToString(", "))
    AlertDialog.Builder(this)
        .setTitle(t(R.string.mm_missing_title))
        .setMessage(msg)
        .setPositiveButton(t(R.string.mm_export_anyway)) { d, _ -> d.dismiss(); onExport() }
        .setNegativeButton(t(R.string.ui_006)) { d, _ -> d.dismiss() }
        .show()
}
