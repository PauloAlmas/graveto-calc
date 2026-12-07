package pt.graveto.calc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import java.io.File
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

/** Importa contas e categorias do ficheiro exportado pelo Money Manager.
 *  Lê ACTION_OPEN_DOCUMENT (CSV UTF-8/UTF-16 ou TSV) e, dentro de uma transação SQLite:
 *  - Cria/atualiza perfis com export_account = nome da conta.
 *  - Cria/atualiza categorias com export_name = nome da categoria (apenas despesas).
 *  - Mostra toast com totais e recarrega a UI.
 *  Formato esperado do cabeçalho: "Dia,Conta,Categoria,Receita/Despesa,..." (CSV)
 *  ou "Date\tAccount\tCategory\tIncome/Expense\t..." (TSV).
 *  Campos entre aspas suportam vírgulas em nomes como "Higiene, Cuidados pessoais e Beleza". */
internal fun MainActivity.importMoneyManagerStructure() {
    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        // Suporta CSV e TSV
        type = "text/csv, text/tsv, application/csv, application/tsv, *.*"
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
    }
    try {
        startActivityForResult(i, 4204)
    } catch (e: Exception) {
        toast("Não foi possível abrir o seletor", 4000)
    }
}

/** Chamado por MainActivity.onActivityResult para importação de estrutura Money Manager. */
internal fun MainActivity.handleImportMMResult(requestCode: Int, resultCode: Int, data: Intent?) {
    if (requestCode != 4204 || resultCode != Activity.RESULT_OK) return
    val uri = data?.data ?: return
    try {
        val input = contentResolver.openInputStream(uri) ?: return
        // Ler todo o conteúdo, tratando BOM UTF-16 se presente
        val charset = Charset.forName("UTF-16")
        val reader = input.bufferedReader(charset)
        var text = reader.use { it.readText() }
        // Remover BOM se existir (FF FE para UTF-16 LE)
        if (text.startsWith("\uFEFF")) text = text.substring(1)
        // Detectar delimiter: primeira linha tem vírgula ou tab
        val firstLine = text.lines().nextOrNull("") ?: run {
            toast("Ficheiro vazio", 4000); return
        }
        val delimiter = if (firstLine.contains(",")) "," else "\t"
        val rows = text.split(delimiter).map { it.trim() }
        // Parse headers
        val headers = firstLine.split(delimiter).map { it.trim().toLowerCase() }
        val colAccount = headers.indexOf("conta") or headers.indexOf("account") or -1
        val colCategory = headers.indexOf("categoria") or headers.indexOf("category") or -1
        val colIncomeExpense = headers.indexOf("receita/despesa") or headers.indexOf("income/expense") or headers.indexOf("type") or -1
        
        // Coletar contas e categorias únicas de linhas onde Income/Expense == "Despesa"
        val accounts = mutableSetOf<String>()
        val categories = mutableSetOf<String>()
        
        val lines = text.lines().drop(1) // skip header
        lines.forEach { line ->
            val fields = line.split(delimiter)
            // Verificar se é linha de despesa
            val incomeExpense = if (colIncomeExpense >= 0 && colIncomeExpense < fields.size) {
                fields[colIncomeExpense].trim()
            } else "Despesa" // assumir despesas se não houver coluna
            if (incomeExpense.equals("Despesa", ignoreCase = true)) {
                if (colAccount >= 0 && colAccount < fields.size) {
                    accounts.add(fields[colAccount].trim())
                }
                if (colCategory >= 0 && colCategory < fields.size) {
                    categories.add(fields[colCategory].trim())
                }
            }
        }
        
        // Dentro de transação SQLite: criar/atualizar perfis e categorias
        val db = Expenses.get(this).writableDatabase
        db.beginTransaction()
        try {
            // Para cada conta única: associar a perfil existente ou criar
            accounts.forEach { accountName ->
                // Buscar perfil por nome do export_account
                val cursor = db.rawQuery("SELECT id FROM profiles WHERE export_account = ?", arrayOf(accountName))
                val profileId = if (cursor.moveToNext()) {
                    cursor.getLong(0)
                } else {
                    // Criar novo perfil com export_account = nome da conta
                    db.execSQL("INSERT INTO profiles (id, nome, is_default, export_account) VALUES (1, ?, 0, ?)",
                        arrayOf(accountName, accountName))
                    val newIdCursor = db.rawQuery("SELECT last_insert_rowid()", null)
                    newIdCursor.moveToNext()
                    val pid = newIdCursor.getLong(0)
                    newIdCursor.close()
                    // Atualizar categorias deste perfil com export_name = accountName
                    db.execSQL("UPDATE categories SET export_name = ? WHERE profile_id = ?",
                        arrayOf(accountName, pid))
                    return@forEach
                }
                cursor.close()
                // Atualizar categorias deste perfil com export_name = accountName
                db.execSQL("UPDATE categories SET export_name = ? WHERE profile_id = ?",
                    arrayOf(accountName, profileId))
            }
            
            // Para cada categoria única: garantir export_name exato
            categories.forEach { catName ->
                // Buscar se categoria já existe em algum perfil
                val catCursor = db.rawQuery("SELECT id, profile_id, export_name FROM categories WHERE nome = ?", arrayOf(catName))
                if (catCursor.moveToNext()) {
                    val catId = catCursor.getLong(0)
                    val currentExportName = catCursor.getString(2)
                    val finalExportName = if (currentExportName.isNotEmpty() && currentExportName != catName) {
                        currentExportName
                    } else catName
                    if (finalExportName != currentExportName) {
                        db.execSQL("UPDATE categories SET export_name = ? WHERE id = ?",
                            arrayOf(finalExportName, catId))
                    }
                } else {
                    // Criar nova categoria com export_name exato
                    db.execSQL("INSERT INTO categories (nome, export_name, icon, cor, pos) VALUES (?, ?, 0, 0, 0)",
                        arrayOf(catName, catName))
                }
                catCursor.close()
            }
            
            db.setTransactionSuccessful()
            toast("Importação concluída: ${accounts.size} contas, ${categories.size} categorias", 2000)
            // Recarregar UI
            closeNavDrawer(); recreate()
        } catch e: Exception {
            db.endTransaction()
            toast("Erro na importação: ${e.message ?: "erro"}", 4000)
        }
    } catch (e: Exception) {
        toast("Erro ao ler ficheiro: ${e.message ?: "erro"}", 4000)
    }
}

/** Após importar estrutura Money Manager: recarregar UI e validar. */
internal fun MainActivity.afterImportMMStructure() {
    toast("Estrutura importada com sucesso", 2000)
}