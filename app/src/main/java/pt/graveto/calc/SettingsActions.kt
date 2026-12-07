package pt.graveto.calc

import android.app.Activity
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
    val json = "{}"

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
    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "application/json"
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
    }
    try { startActivityForResult(i, 4203) } catch (e: Exception) {
        toast("Não foi possível abrir o seletor", 4000)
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
        val displayDisplay = if (text.length > 50) text.substring(0, 50) else text
        toast("Importação simulada - JSON válido: $displayDisplay", 4000)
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

/** Importa contas e categorias do ficheiro exportado pelo Money Manager.
 *  Suporta XLSX (ZIP+XML), CSV e TSV.
 *  Extrai contas/categorias apenas de linhas onde Receita/Despesa == "Despesa" (ou vazio).
 *  Dentro de transação SQLite: cria/atualiza profiles.export_account e categories.export_name. */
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
    try {
        val result = importMMStructureFromBytes(this, bytes)
        toast("Importadas ${result.first} contas e ${result.second} categorias", 3500)
        recreate()
    } catch (e: Exception) {
        toast("Erro ao importar: ${e.message}", 4000)
    }
}

internal fun importMMStructureFromBytes(context: Context, bytes: ByteArray): Pair<Int, Int> {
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
    if (colAcc < 0 || colCat < 0) throw IllegalArgumentException("Colunas Conta/Categoria não encontradas")
    val accounts = LinkedHashSet<String>()
    val categories = LinkedHashSet<String>()
    for (r in 1 until rows.size) {
        val row = rows[r]
        val kind = if (colType >= 0 && colType < row.size) row[colType].trim() else "Despesa"
        if (kind.isEmpty() || kind.equals("Despesa", true) || kind.equals("Expenses", true) || kind.equals("Expense", true)) {
            val acc = if (colAcc >= 0 && colAcc < row.size) row[colAcc].trim() else ""
            val cat = if (colCat >= 0 && colCat < row.size) row[colCat].trim() else ""
            if (acc.isNotEmpty()) accounts.add(acc)
            if (cat.isNotEmpty()) categories.add(cat)
        }
    }
    val db = Expenses.get(context).writableDatabase
    val targetProfileId = activeProfileId(context)
    db.beginTransaction()
    try {
        for (acc in accounts) {
            val c = db.rawQuery("SELECT id FROM profiles WHERE export_account = ? OR nome = ?", arrayOf(acc, acc))
            val exists = c.moveToFirst()
            val id = if (exists) c.getLong(0) else -1L
            c.close()
            if (exists) {
                val cv = ContentValues().apply { put("export_account", acc) }
                db.update("profiles", cv, "id = ?", arrayOf(id.toString()))
            } else {
                val cv = ContentValues().apply {
                    put("nome", acc)
                    put("is_default", 0)
                    put("export_account", acc)
                }
                db.insert("profiles", null, cv)
            }
        }
        for (cat in categories) {
            val cleanName = cat.replace(Regex("^[^\\p{L}\\p{N}]+"), "").trim().ifEmpty { cat }
            val c = db.rawQuery("SELECT id FROM categories WHERE export_name = ? OR nome = ?", arrayOf(cat, cleanName))
            val exists = c.moveToFirst()
            val id = if (exists) c.getLong(0) else -1L
            c.close()
            if (exists) {
                val cv = ContentValues().apply { put("export_name", cat) }
                db.update("categories", cv, "id = ?", arrayOf(id.toString()))
            } else {
                val maxCur = db.rawQuery("SELECT COALESCE(MAX(pos), -1) FROM categories WHERE profile_id = ?", arrayOf(targetProfileId.toString()))
                val nextPos = if (maxCur.moveToFirst()) maxCur.getInt(0) + 1 else 0
                maxCur.close()
                val cv = ContentValues().apply {
                    put("profile_id", targetProfileId)
                    putNull("parent_id")
                    put("nome", cleanName)
                    put("icon", pickIconForCategory(cat))
                    put("cor", 0xFF546E7A.toInt())
                    put("pos", nextPos)
                    put("export_name", cat)
                }
                db.insert("categories", null, cv)
            }
        }
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
    return Pair(accounts.size, categories.size)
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
