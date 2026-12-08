package pt.graveto.calc

import android.app.AlertDialog
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale

/** Moedas que o Money Manager do Paulo aceita (tabela CURRENCY, IS_DEL=0), guardadas
 *  em SharedPreferences "graveto" -> mm_supported_currencies, texto "BRL,CNY,EUR".
 *  Vazio = desconhecido (nao se avisa). Funcoes de Context nao usam toast(). */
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

/** Moedas da coluna Currency/Moeda de um ficheiro tabular (colCur < 0 = nao existe). */
internal fun currenciesFromRows(rows: List<List<String>>, colCur: Int): Set<String> {
    val out = java.util.TreeSet<String>()
    if (colCur < 0) return out
    for (r in 1 until rows.size) {
        val row = rows[r]
        if (colCur < row.size) normalizeIso(row[colCur])?.let { out.add(it) }
    }
    return out
}

/** Moedas usadas nos registos que saem na coluna Currency do export (mesma regra do buildCsv:
 *  valorEur != null e moeda != EUR) e que NAO estao em [supported]. Ordenadas. */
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

/** Le ISO das linhas IS_DEL=0 da tabela CURRENCY. Nomes das colunas descobertos com
 *  PRAGMA table_info (o Money Manager usa ISO e IS_DEL; aceita variantes). */
internal fun readCurrencyTable(db: SQLiteDatabase): Set<String> {
    val cols = ArrayList<String>()
    db.rawQuery("PRAGMA table_info(CURRENCY)", null).use {
        val ix = it.getColumnIndex("name")
        while (it.moveToNext()) cols.add(it.getString(ix))
    }
    if (cols.isEmpty()) throw IllegalArgumentException("Tabela CURRENCY nao encontrada")
    val up = cols.map { it.uppercase(Locale.ROOT) }
    var isoIdx = -1
    for (want in listOf("ISO", "CURRENCY_ISO", "ISO_CODE", "CURRENCY_CODE", "CODE")) {
        val k = up.indexOf(want)
        if (k >= 0) { isoIdx = k; break }
    }
    if (isoIdx < 0) isoIdx = up.indexOfFirst { it.contains("ISO") }
    if (isoIdx < 0) throw IllegalArgumentException("Coluna ISO nao encontrada em CURRENCY")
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

/** Abre os bytes de um backup .sqlite numa copia temporaria (so leitura) e devolve as moedas. */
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

/** Aviso antes de exportar. Chama [onExport] ja, se nada falta, ou depois de "Exportar mesmo assim". */
internal fun MainActivity.exportWithCurrencyCheck(onExport: () -> Unit) {
    val supported = loadMmSupportedCurrencies(this)
    val missing = if (supported.isEmpty()) emptyList() else missingMmCurrencies(listExpenses(this), supported)
    if (missing.isEmpty()) { onExport(); return }
    val msg = "O Money Manager nao tem estas moedas: " + missing.joinToString(", ") +
        ".\n\nOs registos nessas moedas podem falhar ou ficar com a moeda errada na importacao. " +
        "Cria-as no Money Manager antes, ou exporta mesmo assim."
    AlertDialog.Builder(this)
        .setTitle("Moedas em falta")
        .setMessage(msg)
        .setPositiveButton("Exportar mesmo assim") { d, _ -> d.dismiss(); onExport() }
        .setNegativeButton("Cancelar") { d, _ -> d.dismiss() }
        .show()
}
