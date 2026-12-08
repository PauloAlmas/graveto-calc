package pt.graveto.calc

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Ações do menu lateral para exportar/importar definições.
 *  Funções de nível superior acessíveis de NavDrawer.kt.
 */

/** Exporta definições atuais para JSON e partilha via Android SHARE. */
internal fun MainActivity.exportSettingsFile() {
    val prefs = getSharedPreferences("graveto", Context.MODE_PRIVATE)
    val expenseLabel = prefs.getString("mm_expense_label", "Despesa") ?: "Despesa"
    val mmCur = org.json.JSONArray()
    for (c in loadMmSupportedCurrencies(this)) mmCur.put(c)
    val json = org.json.JSONObject().apply {
        put("mm_expense_label", expenseLabel)
        put("mm_supported_currencies", mmCur)
    }.toString()

    // Salvar em cacheDir/exports/ e partilhar
    val nome = "graveto-definicoes-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"
    val dir = File(cacheDir, "exports").apply { mkdirs() }
    val f = File(dir, nome)
    try {
        f.writeText(json, Charset.forName("UTF-8"))
        if (f.length() > 0L) {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, Uri.parse("content://" + packageName + ".results/" + f.name))
                putExtra(Intent.EXTRA_SUBJECT, "Graveto Calc — definições")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(i, "Partilhar definições"))
        }
    } catch (e: Exception) {
        toast("Erro no backup", 4000)
    }
}

/** Abre seletor de ficheiros para importar definições. */
internal fun MainActivity.importSettingsFile() {
    uiConfirm(
        t(R.string.import_settings),
        t(R.string.import_settings_confirm),
        t(R.string.ui_008),
        false
    ) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        }
        try { startActivityForResult(i, 4203) } catch (e: Exception) {
            toast("Não foi possível abrir o seletor", 4000)
        }
    }
}

/** Chamado por MainActivity.onActivityResult para importação de definições. */
internal fun MainActivity.handleImportResult(requestCode: Int, resultCode: Int, data: Intent?) {
    if (requestCode != 4203 || resultCode != Activity.RESULT_OK) return
    val uri = data?.data ?: return
    try {
        val input = contentResolver.openInputStream(uri) ?: return
        val text = input.bufferedReader(Charset.forName("UTF-8")).use { it.readText() }
        if (text.length > 80_000_000) { toast("Ficheiro demasiado grande", 4000); return }
        val obj = org.json.JSONObject(text)
        val label = obj.optString("mm_expense_label", "").trim()
        if (label.isNotEmpty()) {
            getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().putString("mm_expense_label", label).apply()
        }
        val arr = obj.optJSONArray("mm_supported_currencies")
        if (arr != null) {
            val list = ArrayList<String>()
            for (k in 0 until arr.length()) list.add(arr.optString(k, ""))
            if (list.isNotEmpty()) saveMmSupportedCurrencies(this, list)
        }
        toast("Definições importadas", 2000)
    } catch (e: Exception) {
        toast("Erro ao ler ficheiro: " + (e.message ?: "erro"), 4000)
    }
}

/** Após importar definições: recarregar UI e validar. */
internal fun MainActivity.afterImportSettings() {
    toast("Importação concluída", 2000)
}

/** Abre seletor de ficheiros para importar estrutura Money Manager (XLSX, CSV, TXT). */
internal fun MainActivity.importMoneyManagerStructure() {
    uiConfirm(
        t(R.string.import_mm_structure),
        t(R.string.import_mm_confirm),
        t(R.string.ui_008),
        false
    ) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        }
        try {
            startActivityForResult(i, 4204)
        } catch (e: Exception) {
            toast("Não foi possível abrir o seletor", 4000)
        }
    }
}

internal data class MMImportResult(
    val accounts: List<String>,
    val categories: List<String>,
    val activeProfileName: String,
    val expenseLabel: String,
    val currencies: List<String> = emptyList()
)

/** Importa contas e categorias do ficheiro exportado pelo Money Manager.
 *  Suporta XLSX (ZIP+XML), CSV e TSV.
 *  Extrai contas/categorias apenas de linhas onde Receita/Despesa == "Despesa" (ou vazio).
 *  Dentro de transação SQLite: limpa categorias, importa ordenadas por frequência, atualiza perfis. */
internal fun MainActivity.handleImportMMResult(requestCode: Int, resultCode: Int, data: Intent?) {
    if (requestCode != 4204 || resultCode != Activity.RESULT_OK) return
    val uri = data?.data ?: return
    val bytes = try {
        contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }
    if (bytes == null || bytes.isEmpty()) {
        toast("Ficheiro vazio ou ilegível", 3000)
        return
    }
    if (isSqliteBytes(bytes)) {
        try {
            val codes = readMmCurrenciesFromSqlite(this, bytes)
            if (codes.isEmpty()) {
                toast("Sem moedas ativas na tabela CURRENCY", 4000)
                return
            }
            saveMmSupportedCurrencies(this, codes)
            AlertDialog.Builder(this)
                .setTitle("Moedas do Money Manager")
                .setMessage("Moedas ativas (" + codes.size + "):\n" + codes.joinToString(", "))
                .setPositiveButton("OK") { d, _ -> d.dismiss() }
                .show()
        } catch (e: Exception) {
            toast("Erro ao ler backup: " + (e.message ?: "erro"), 4000)
        }
        return
    }
    try {
        val result = importMMStructureFromBytes(this, bytes)
        val msg = buildString {
            append("Contas ativas:\n")
            for (a in result.accounts) {
                append("- ")
                append(a)
                append("\n")
            }
            append("\nCategorias (mais usadas primeiro):\n")
            val maxShow = 12
            var shown = 0
            for (cat in result.categories) {
                append("- ")
                append(cat)
                append("\n")
                shown++
                if (shown >= maxShow) break
            }
            if (result.categories.size > maxShow) {
                append("... (+")
                append(result.categories.size - maxShow)
                append(")\n")
            }
            append("\nPerfil ativo: ")
            append(result.activeProfileName)
            if (result.currencies.isNotEmpty()) {
                append("\n\nMoedas no ficheiro: ")
                append(result.currencies.joinToString(", "))
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Estrutura importada")
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ -> recreate() }
            .show()
    } catch (e: Exception) {
        toast("Erro ao importar: ${e.message}", 4000)
    }
}

internal fun importMMStructureFromBytes(context: Context, bytes: ByteArray): MMImportResult {
    val rows = if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
        parseXlsxRows(bytes, context.cacheDir)
    } else {
        parseDelimitedRows(bytes)
    }
    if (rows.size < 2) throw IllegalArgumentException("Sem registos válidos no ficheiro")
    val header = rows[0].map { it.trim().lowercase() }
    val colAcc = header.indexOfFirst { it == "conta" || it == "account" }
    val colCat = header.indexOfFirst { it == "categoria" || it == "category" }
    val colType = header.indexOfFirst { it == "receita/despesa" || it == "income/expense" || it == "type" }
    val colCur = header.indexOfFirst { it == "currency" || it == "moeda" }
    val fileCurrencies = currenciesFromRows(rows, colCur)
    if (colAcc < 0 || colCat < 0) throw IllegalArgumentException("Colunas Conta/Categoria não encontradas")

    val accounts = LinkedHashSet<String>()
    val catFreq = LinkedHashMap<String, Int>()
    val typeFreq = LinkedHashMap<String, Int>()
    var firstAccount: String? = null

    // 1ª passagem: frequências de tipo para aprender o rótulo de despesa (universal, sem lista de idiomas)
    for (r in 1 until rows.size) {
        val row = rows[r]
        val kind = if (colType >= 0 && colType < row.size) row[colType].trim() else ""
        if (kind.isNotEmpty()) typeFreq[kind] = (typeFreq[kind] ?: 0) + 1
    }
    val knownExpense = setOf("despesa", "expenses", "expense")
    var learnedExpenseLabel: String? = null
    for (entry in typeFreq.entries) {
        if (knownExpense.contains(entry.key.lowercase())) {
            learnedExpenseLabel = entry.key
            break
        }
    }
    if (learnedExpenseLabel == null && typeFreq.isNotEmpty()) {
        // Universal: quando só há 1-2 tipos, a despesa é o mais frequente (ou o único).
        // Sem hardcodes de idioma (funciona para مصروف/支出/etc).
        learnedExpenseLabel = typeFreq.entries.sortedByDescending { it.value }.first().key
    }
    val expenseLabel = learnedExpenseLabel ?: (context.getSharedPreferences("graveto", Context.MODE_PRIVATE).getString("mm_expense_label", "Despesa") ?: "Despesa")

    for (r in 1 until rows.size) {
        val row = rows[r]
        val kind = if (colType >= 0 && colType < row.size) row[colType].trim() else ""
        val isExpense = kind.isEmpty() || kind == expenseLabel || knownExpense.contains(kind.lowercase())
        if (isExpense) {
            val acc = if (colAcc >= 0 && colAcc < row.size) row[colAcc].trim() else ""
            val cat = if (colCat >= 0 && colCat < row.size) row[colCat].trim() else ""
            if (acc.isNotEmpty()) {
                accounts.add(acc)
                if (firstAccount == null) firstAccount = acc
            }
            if (cat.isNotEmpty()) {
                catFreq[cat] = (catFreq[cat] ?: 0) + 1
            }
        }
    }
    if (accounts.isEmpty() && catFreq.isEmpty()) throw IllegalArgumentException("Sem registos de despesa válidos no ficheiro")

    val orderedCategories = catFreq.entries.sortedByDescending { it.value }.map { it.key }

    // guarda o rótulo literal aprendido (universal) para exportação
    context.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit()
        .putString("mm_expense_label", expenseLabel)
        .apply()
    if (fileCurrencies.isNotEmpty()) {
        saveMmSupportedCurrencies(context, loadMmSupportedCurrencies(context) + fileCurrencies)
    }

    val db = Expenses.get(context).writableDatabase
    var activeId: Long = activeProfileId(context)
    var activeName: String = firstAccount ?: ""
    db.beginTransaction()
    try {
        val importedIds = HashSet<Long>()
        for (acc in accounts) {
            val c = db.rawQuery("SELECT id FROM profiles WHERE export_account = ? OR nome = ?", arrayOf(acc, acc))
            val exists = c.moveToFirst()
            val id = if (exists) c.getLong(0) else -1L
            c.close()
            val profileId = if (exists) {
                val cv = ContentValues().apply {
                    put("nome", acc)
                    put("export_account", acc)
                }
                db.update("profiles", cv, "id = ?", arrayOf(id.toString()))
                id
            } else {
                val cv = ContentValues().apply {
                    put("nome", acc)
                    put("is_default", 0)
                    put("export_account", acc)
                }
                db.insert("profiles", null, cv)
            }
            importedIds.add(profileId)
            if (firstAccount != null && acc == firstAccount) {
                activeId = profileId
                activeName = acc
            }
        }

        // Remove perfis vazios antigos sem despesas (exceto importados e built-ins com despesas)
        val toDelete = ArrayList<Long>()
        val pc = db.rawQuery("SELECT id FROM profiles", null)
        while (pc.moveToNext()) {
            val pid = pc.getLong(0)
            if (importedIds.contains(pid)) continue
            val ec = db.rawQuery("SELECT COUNT(*) FROM expenses WHERE profile_id = ?", arrayOf(pid.toString()))
            val hasExpenses = ec.moveToFirst() && ec.getLong(0) > 0
            ec.close()
            if (!hasExpenses) toDelete.add(pid)
        }
        pc.close()
        for (pid in toDelete) {
            db.delete("profiles", "id = ?", arrayOf(pid.toString()))
        }

        // Limpa categorias para evitar "salada" antigo+novo (expenses ficam intactas)
        db.delete("categories", null, null)

        val targetProfileId = if (importedIds.contains(activeId)) activeId else (importedIds.firstOrNull() ?: activeProfileId(context))
        val palette = PALETTE_VIBRANT
        var pos = 0
        for (cat in orderedCategories) {
            val cleanName = cat.replace(Regex("^[^\\p{L}\\p{N}]+"), "").trim().ifEmpty { cat }
            val cv = ContentValues().apply {
                put("profile_id", targetProfileId)
                putNull("parent_id")
                put("nome", cleanName)
                put("icon", pickIconForCategory(cat))
                put("cor", palette[pos % palette.size])
                put("pos", pos)
                put("export_name", cat)
            }
            db.insert("categories", null, cv)
            pos++
        }
        db.setTransactionSuccessful()

        if (importedIds.contains(activeId)) {
            setActiveProfileId(context, activeId)
        } else if (importedIds.isNotEmpty()) {
            val firstId = importedIds.first()
            setActiveProfileId(context, firstId)
            activeId = firstId
        }
        if (activeName.isEmpty()) {
            val nc = db.rawQuery("SELECT nome FROM profiles WHERE id = ?", arrayOf(activeId.toString()))
            if (nc.moveToFirst()) activeName = nc.getString(0) ?: ""
            nc.close()
        }
    } finally {
        db.endTransaction()
    }
    return MMImportResult(accounts.toList(), orderedCategories, activeName, expenseLabel, fileCurrencies.toList())
}

private fun pickIconForCategory(name: String): Int {
    val s = name.lowercase()
    return when {
        s.contains("comida") || s.contains("food") || s.contains("restaur") || s.contains("cafe") || s.contains("bebida") -> R.drawable.ic_cat_food
        s.contains("transport") || s.contains("taxi") || s.contains("bus") || s.contains("uber") || s.contains("aviao") || s.contains("avião") -> R.drawable.ic_cat_bus
        s.contains("alojamento") || s.contains("hotel") || s.contains("casa") || s.contains("home") -> R.drawable.ic_cat_home
        s.contains("saúde") || s.contains("saude") || s.contains("health") || s.contains("farm") -> R.drawable.ic_cat_health
        s.contains("higiene") || s.contains("beauty") || s.contains("beleza") || s.contains("wash") -> R.drawable.ic_cat_hygiene
        s.contains("vestuário") || s.contains("vestuario") || s.contains("roupa") || s.contains("clothes") -> R.drawable.ic_cat_shirt
        s.contains("lazer") || s.contains("cultura") || s.contains("fun") || s.contains("cinema") -> R.drawable.ic_cat_zstar
        s.contains("gift") || s.contains("presente") || s.contains("compras") || s.contains("shopping") -> R.drawable.ic_cat_cart
        else -> R.drawable.ic_cat_ztag
    }
}

private fun parseXlsxRows(bytes: ByteArray, cacheDir: File? = null): List<List<String>> {
    var sharedXml: ByteArray? = null
    var sheetXml: ByteArray? = null
    var tmpFile: File? = null
    try {
        tmpFile = File.createTempFile("mm_import_", ".xlsx", cacheDir)
        FileOutputStream(tmpFile).use { it.write(bytes) }
        ZipFile(tmpFile).use { zip ->
            val sharedEntry = zip.getEntry("xl/sharedStrings.xml")
            if (sharedEntry != null) {
                sharedXml = zip.getInputStream(sharedEntry).use { it.readBytes() }
            }
            val sheetEntry = zip.getEntry("xl/worksheets/sheet1.xml")
                ?: zip.getEntry("xl/worksheets/sheet.xml")
            if (sheetEntry != null) {
                sheetXml = zip.getInputStream(sheetEntry).use { it.readBytes() }
            }
        }
    } finally {
        tmpFile?.delete()
    }
    val shared = ArrayList<String>()
    if (sharedXml != null) {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(ByteArrayInputStream(sharedXml), "UTF-8")
        var inSi = false
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "si") {
                inSi = true
                sb.setLength(0)
            } else if (event == XmlPullParser.START_TAG && parser.name == "t" && inSi) {
                sb.append(parser.nextText())
            } else if (event == XmlPullParser.END_TAG && parser.name == "si") {
                shared.add(sb.toString())
                inSi = false
            }
            event = parser.next()
        }
    }
    val result = ArrayList<List<String>>()
    val sBytes = sheetXml ?: return result
    val parser = XmlPullParserFactory.newInstance().newPullParser()
    parser.setInput(ByteArrayInputStream(sBytes), "UTF-8")
    var curRow = ArrayList<String>()
    var cellType = ""
    var colIdx = 0
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        if (event == XmlPullParser.START_TAG) {
            when (parser.name) {
                "row" -> {
                    curRow = ArrayList()
                    colIdx = 0
                }
                "c" -> {
                    cellType = parser.getAttributeValue(null, "t") ?: ""
                    val ref = parser.getAttributeValue(null, "r") ?: ""
                    val letters = ref.takeWhile { it.isLetter() }
                    if (letters.isNotEmpty()) {
                        var idx = 0
                        for (ch in letters) {
                            idx = idx * 26 + (ch.uppercaseChar() - 'A' + 1)
                        }
                        colIdx = idx - 1
                    }
                    while (curRow.size <= colIdx) curRow.add("")
                }
                "v" -> {
                    val raw = parser.nextText()
                    val v = if (cellType == "s") shared.getOrElse(raw.toIntOrNull() ?: -1) { "" } else raw
                    if (colIdx in curRow.indices) curRow[colIdx] = v
                    colIdx++
                }
                "t" -> {
                    val v = parser.nextText()
                    if (colIdx in curRow.indices) curRow[colIdx] = v
                }
            }
        } else if (event == XmlPullParser.END_TAG && parser.name == "row") {
            result.add(curRow)
        }
        event = parser.next()
    }
    return result
}

private fun parseDelimitedRows(bytes: ByteArray): List<List<String>> {
    val text = if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    } else {
        String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }
    val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
    val sep = if (first.count { it == '\t' } >= first.count { it == ',' }) '\t' else ','
    val rows = ArrayList<List<String>>()
    val curRow = ArrayList<String>()
    val sb = StringBuilder()
    var inQuotes = false
    for (ch in text) {
        when {
            ch == '"' -> inQuotes = !inQuotes
            ch == sep && !inQuotes -> {
                curRow.add(sb.toString())
                sb.setLength(0)
            }
            (ch == '\n' || ch == '\r') && !inQuotes -> {
                if (sb.isNotEmpty() || curRow.isNotEmpty()) {
                    curRow.add(sb.toString())
                    sb.setLength(0)
                    rows.add(ArrayList(curRow))
                    curRow.clear()
                }
            }
            else -> sb.append(ch)
        }
    }
    if (sb.isNotEmpty() || curRow.isNotEmpty()) {
        curRow.add(sb.toString())
        rows.add(curRow)
    }
    return rows
}
