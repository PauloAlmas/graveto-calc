package pt.graveto.calc

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports the records in the import format of Money Manager (Realbyte,
 * Android) - Paulo 27-11-2026: "export must come in the right format", format
 * validated on his phone with 102 movements imported without errors.
 * (Previous format - .csv ";" UTF-8 for Excel - is in the git history.)
 *
 * LOCAL: the file is written to the app cache and SHARED through the app's own
 * provider (ResultsProvider, existing authority) - it never goes to the cloud
 * or to contacts on our initiative; the destination is the user's choice in
 * the system share sheet.
 *
 * VALIDATED FORMAT (Money Manager -> More -> Backup -> Import Excel File):
 *  - .txt file in UTF-16 LE WITH BOM (FF FE): the app does not read UTF-8 .txt
 *    (0 lines) and rejects .csv at the door ("not a valid Excel file");
 *  - TAB separator, CRLF line endings;
 *  - 10-column PT header (see CSV_HEADER); dates dd/MM/yyyy WITHOUT time -
 *    the app follows the device date format (mm/dd/yyyy, yyyy.MM.dd and
 *    yyyy-MM-dd turn red); decimals with a point (e.g. 70.0, 1.88).
 *
 * MAPPING (Graveto -> Money Manager):
 *  - Dia = record date; Conta = Graveto profile name ("Dia a Dia",
 *    "Viagem"...); Categoria/Subcategoria = main/sub as before; Nota = note.
 *  - Montante = amount in EUR (app's main currency); Receita/Despesa =
 *    "Despesa" (Graveto Calc records expenses); Detalhes = record time (HH:mm, v0.1.51:
 *    Money Manager does not read a time in the Dia column; validated: Nota and Detalhes land in the right fields).
 *  - Montante Sub + Moeda = the record's ORIGINAL amount and currency, only when
 *    the currency is not EUR and an EUR equivalent exists (avoids duplicating the
 *    amount when the record is already in EUR). Mapping validated on Paulo's phone
 *    29-11-2026: Money Manager stores euros, original value and original currency
 *    (the reverse - original in Montante with Moeda EUR - stores baht as euros).
 * Account and categories must exist in Money Manager with the SAME
 *    name, otherwise the app asks line by line (requirement of the app itself;
 *    its import screen can create what is missing with one tap).
 * Text fields with TAB, quotes or line breaks are quoted (doubled quotes).
 * Formula neutralization kept: text starting with = + - @ TAB CR gets a
 * "'" prefix in the FILE - the data in the database is NEVER changed.
 */
internal fun csvEscape(raw: String): String {
    var v = raw
    if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) v = "'" + v
    return if (v.any { it == '\t' || it == '"' || it == '\n' || it == '\r' })
        "\"" + v.replace("\"", "\"\"") + "\"" else v
}

internal fun csvNum(v: Double): String {
    // decimal point, no thousands separator, no trailing zeros
    var t = String.format(Locale.US, "%.2f", v).trimEnd('0')
    if (t.endsWith(".")) t = t.dropLast(1)
    if (t.isEmpty() || t == "-0") t = "0"
    return t
}

internal const val CSV_HEADER = "Date\tAccount\tCategory\tSubcategory\tNote\tAmount\tIncome/Expense\tDescription\tAmount Sub\tCurrency"
internal const val CSV_PROFILE_DELETED = "Perfil apagado"

/**
 * At export time, resolves the profile NAME and the MAIN category of a subcategory.
 * [profileNames] = id -> name; [parents] = "profileId|subcategory" -> main category name.
 */
internal class CsvLookup(
    private val profileNames: Map<Long, String>,
    private val parents: Map<String, String>,
    private val exportNames: Map<String, String> = emptyMap()
) {
    fun perfil(profileId: Long?): String {
        val id = profileId ?: PROFILE_DEFAULT_ID
        return profileNames[id] ?: if (id == PROFILE_DEFAULT_ID) "Dia a Dia" else CSV_PROFILE_DELETED
    }
    fun parent(profileId: Long?, categoria: String): String? =
        parents[(profileId ?: PROFILE_DEFAULT_ID).toString() + "|" + categoria]
    fun exportName(categoria: String): String {
        val direct = exportNames[categoria]
        if (!direct.isNullOrEmpty()) return direct
        return categoria
    }
}

/** Reads from the database the profiles and the sub -> main relations. */
internal fun csvLookup(ctx: Context): CsvLookup {
    val db = Expenses.get(ctx).readableDatabase
    val names = HashMap<Long, String>()
    queryProfiles(db).forEach { names[it.id] = it.nome }
    val parents = HashMap<String, String>()
    db.rawQuery(
        "SELECT c.profile_id, c.nome, p.nome FROM categories c JOIN categories p ON c.parent_id = p.id", null).use {
        while (it.moveToNext()) parents[it.getLong(0).toString() + "|" + it.getString(1)] = it.getString(2)
    }
    val exportNames = HashMap<String, String>()
    db.rawQuery("SELECT nome, export_name FROM categories", null).use {
        while (it.moveToNext()) {
            val nome = it.getString(0) ?: ""
            val exportName = it.getString(1) ?: ""
            if (exportName.isNotEmpty()) {
                exportNames[nome] = exportName
                exportNames[exportName] = exportName
            }
        }
    }
    return CsvLookup(names, parents, exportNames)
}

/**
 * Graveto categories already carrying the NAME from Paulo's Money Manager (migration v6, 03-12-2026).
 * In Money Manager a sub always goes with its main one; in Graveto the bar is flat, so
 * the main one is resolved here from the sub's name (strings copied from his xlsx).
 */
internal val MM_PARENT_OF_SUB: Map<String, String> = mapOf(
    "Comida \uD83C\uDF2E" to "\uD83C\uDF5C Comida",
    "Bebidas \uD83C\uDF7E" to "\uD83C\uDF5C Comida",
    "Restaurantes \uD83C\uDF7D\uFE0F" to "\uD83C\uDF5C Comida",
    "Supermercado" to "\uD83C\uDF5C Comida",
    "Higiene \uD83E\uDEA5" to "\uD83E\uDDF4 Higiene, Cuidados pessoais e Beleza",
    "Roupa" to "\uD83E\uDDE5 Vestu\u00E1rio e Cal\u00E7ado",
    "Doces e Gelados \uD83C\uDF67" to "\uD83C\uDF5C Comida",
    "Fruta e Vegetais \uD83E\uDD6D" to "\uD83C\uDF5C Comida",
    "Carne \uD83C\uDF56 Peixe \uD83D\uDC1F" to "\uD83C\uDF5C Comida",
    "\u2708\uFE0F Avi\u00E3o" to "\uD83D\uDE96 Transport")

/** Money Manager account per country: only in the "Viagem" profile, by the record currency. */
internal fun mmConta(perfil: String, moeda: String): String {
    if (perfil != "Viagem") return perfil
    return when (moeda) {
        "THB" -> "Tail\u00E2ndia \uD83C\uDDF9\uD83C\uDDED"
        "MYR" -> "Mal\u00E1sia \uD83C\uDDF2\uD83C\uDDFE"
        else -> "Laos \uD83C\uDDF1\uD83C\uDDE6"   // LAK and EUR/others: current trip country
    }
}

/** The format's single sub-currency: Money Manager has only ONE sub-currency per row
 * e o Graveto guarda sempre o equivalente em EUR. */
private const val SUB_EUR = "EUR"

internal fun buildCsv(
    rows: List<ExpenseRow>,
    lookup: CsvLookup = CsvLookup(emptyMap(), emptyMap()),
    expenseLabel: String = "Despesa"
): String {
    val df = SimpleDateFormat("dd/MM/yyyy", Locale.US)
    val tf = SimpleDateFormat("HH:mm", Locale.US)
    val sb = StringBuilder()
    sb.append(CSV_HEADER).append("\r\n")
    rows.forEach { r ->
        val d = Date(r.dataHora)
        val pai = lookup.parent(r.profileId, r.categoria)      // non-null = SUBCATEGORY record
        val eur = r.valorEur
        val comSub = eur != null && r.moeda != SUB_EUR         // row with original currency + EUR equivalent
        val mmPai = if (pai == null) MM_PARENT_OF_SUB[r.categoria] else null

        val rawCategory = lookup.exportName(r.categoria)
        var mainCategory = rawCategory
        var subCategory = ""
        if (pai != null) {
            val parentExport = lookup.exportName(pai)
            mainCategory = parentExport
            subCategory = rawCategory
        } else if (mmPai != null) {
            mainCategory = lookup.exportName(mmPai)
            subCategory = rawCategory
        } else {
            val slashIdx = rawCategory.indexOf('/')
            if (slashIdx > 0 && slashIdx < rawCategory.length - 1) {
                mainCategory = rawCategory.substring(0, slashIdx).trim()
                subCategory = rawCategory.substring(slashIdx + 1).trim()
            }
        }

        sb.append(df.format(d)).append('\t')                 // Date = dd/MM/yyyy (slashes, no time)
        sb.append(csvEscape(mmConta(lookup.perfil(r.profileId), r.moeda))).append('\t')
        sb.append(csvEscape(mainCategory)).append('\t')
        sb.append(csvEscape(subCategory)).append('\t')
        sb.append(csvEscape(r.nota)).append('\t')
        sb.append(csvNum(if (comSub) eur!! else r.valor)).append('\t')   // Amount = EUR (the app main currency)
        sb.append(csvEscape(expenseLabel)).append('\t')                 // Income/Expense
        sb.append(tf.format(d)).append('\t')                             // Description = HH:mm
        sb.append(if (comSub) csvNum(r.valor) else "").append('\t')      // Amount Sub
        sb.append(if (comSub) r.moeda else "").append("\r\n")           // Currency
    }
    return sb.toString()
}

/** Writes the .txt (UTF-16 LE + BOM, CRLF) to the cache and returns the file; null = no
 * records OR error (never leaves an empty/partial file: deletes it and says so). */
internal fun MainActivity.exportCsvFile(): File? {
    val rows = listExpenses(this)
    if (rows.isEmpty()) { toast(t(R.string.ui_050)); return null }
    val dir = File(cacheDir, "exports").apply { mkdirs() }
    val nome = "graveto-despesas-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
    val f = File(dir, nome)
    return try {
        val expenseLabel = getSharedPreferences("graveto", Context.MODE_PRIVATE).getString("mm_expense_label", "Despesa") ?: "Despesa"
        // BOM FF FE + body in UTF-16 LE: this is how Money Manager reads the .txt
        val corpo = buildCsv(rows, csvLookup(this), expenseLabel).toByteArray(Charsets.UTF_16LE)
        f.writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + corpo)
        if (f.length() == 0L) throw java.io.IOException("empty file")
        f
    } catch (e: Exception) {
        f.delete()
        toast(t(R.string.export_failed_msg, e.message ?: "erro"))
        null
    }
}

/** Shares the file via the system sheet (content:// URI from the app provider). */
internal fun MainActivity.shareCsv(f: File) {
    val uri = Uri.parse("content://" + packageName + ".results/" + f.name)
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, t(R.string.share_records_subject))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(i, t(R.string.export_title)))
}
