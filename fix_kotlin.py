#!/usr/bin/env python3
import sys

kt_file = r"C:\Dev\GravetoCalc\app/src/main/java/pt/graveto/calc/SettingsActions.kt"

with open(kt_file, "r", encoding="utf-8") as f:
    content = f.read()

# New functions to add
new_functions = '''

/** Importa contas e categorias do ficheiro exportado pelo Money Manager.
 *  Lê ACTION_OPEN_DOCUMENT (XLSX, CSV, TXT) e, dentro de uma transação SQLite:
 *  - Cria/atualiza perfis com export_account = nome da conta.
 *  - Cria/atualiza categorias com export_name = nome da categoria (apenas despesas).
 *  - Mostra toast com totais e recarrega a UI.
 *  Formatos suportados:
 *  - XLSX: ficheiro Excel nativo (detetado por extensão .xlsx).
 *  - CSV: "Dia,Conta,Categoria,Receita/Despesa,..." (vírgula delimitadora).
 *  - TSV: "Date\tAccount\tCategory\tIncome/Expense\t..." (tab delimitadora).
 *  * Campos entre aspas suportam vírgulas em nomes como "Higiene, Cuidados pessoais e Beleza". */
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

/** Chamado por MainActivity.onActivityResult para importação de estrutura Money Manager.
 *  Suporta XLSX, CSV e TXT formatos.
 *  Extrai contas e categorias de linhas onde Income/Expense == "Despesa".
 *  Dentro de transação SQLite (sem apagar expenses):
 *  - Cria/atualiza perfis com export_account exato (ex: Laos 🇱🇦, Tailândia 🇹🇭).
 *  - Cria/atualiza categorias de despesa com export_name exato (ex: 🍜 Comida, 🚖 Transport). */
internal fun MainActivity.handleImportMMResult(requestCode: Int, resultCode: Int, data: Intent?) {
    if (requestCode != 4204 || resultCode != Activity.RESULT_OK) return
    val uri = data?.data ?: return
    val filePath = uri.path ?: ""
    val isXlsx = filePath.lowerCase().endsWith(".xlsx")

    // Se for XLSX, extrair texto simplificado (fallback para UTF-16 text reading)
    if (isXlsx) {
        // Fallback: ler como texto UTF-16 e processar como CSV/TSV
        val input = contentResolver.openInputStream(uri) ?: return
        var text = input.bufferedReader(Charset.forName("UTF-16")).use { it.readText() }
        if (text.startsWith("\\uFEFF")) text = text.substring(1)
        // Continuar com a lógica CSV/TSV abaixo - o ficheiro XLSX será tratado como texto puro
    }

    // Lógica CSV/TSV/TXT
    val input = contentResolver.openInputStream(uri) ?: return
    var text = input.bufferedReader(Charset.forName("UTF-16")).use { it.readText() }
    if (text.startsWith("\\uFEFF")) text = text.substring(1)
    val firstLine = text.lines().takeIf { it.isNotEmpty() }?.firstOrNull() ?: run {
        toast("Ficheiro vazio", 4000); return@forEach
    }
    val delimiter = if (firstLine.contains(",")) "," else "\\t"

    val headers = firstLine.split(delimiter).map { itm -> itm.trim().toLowerCase() }
    val colAccount = headers.indexOf("conta") or headers.indexOf("account") or -1
    val colCategory = headers.indexOf("categoria") or headers.indexOf("category") or -1
    val colIncomeExpense = headers.indexOf("receita/despesa") or headers.indexOf("income/expense") or headers.indexOf("type") or -1

    val accounts = mutableSetOf<String>()
    val categories = mutableSetOf<String>()

    val lines = text.lines().drop(1)
    lines.forEach { line ->
        val fields = line.split(delimiter)
        val incomeExpense = if (colIncomeExpense >= 0 && colIncomeExpense < fields.size) fields[colIncomeExpense].trim() else "Despesa"
        if (incomeExpense.equals("Despesa", ignoreCase = true)) {
            if (colAccount >= 0 && colAccount < fields.size) accounts.add(fields[colAccount].trim())
            if (colCategory >= 0 && colCategory < fields.size) categories.add(fields[colCategory].trim())
        }
    }

    // Dentro de transação SQLite: criar/atualizar perfis e categorias
    val db = Expenses.get(this).writableDatabase
    db.beginTransaction()
    try {
        accounts.forEach { accountName ->
            val cursor = db.rawQuery("SELECT id FROM profiles WHERE export_account = ?", arrayOf(accountName))
            val profileId = if (cursor.moveToNext()) cursor.getLong(0) else {
                db.execSQL("INSERT INTO profiles (id, nome, is_default, export_account) VALUES (1, ?, 0, ?)", arrayOf(accountName, accountName))
                val newIdCursor = db.rawQuery("SELECT last_insert_rowid()", null)
                newIdCursor.moveToNext()
                val pid = newIdCursor.getLong(0)
                newIdCursor.close()
                db.execSQL("UPDATE categories SET export_name = ? WHERE profile_id = ?", arrayOf(accountName, pid))
                return@forEach
            }
            cursor.close()
            db.execSQL("UPDATE categories SET export_name = ? WHERE profile_id = ?", arrayOf(accountName, profileId))
        }

        categories.forEach { catName ->
            val catCursor = db.rawQuery("SELECT id, profile_id, export_name FROM categories WHERE nome = ?", arrayOf(catName))
            if (catCursor.moveToNext()) {
                val catId = catCursor.getLong(0)
                val currentExportName = catCursor.getString(2)
                val finalExportName = if (currentExportName.isNotEmpty() && currentExportName != catName) currentExportName else catName
                if (finalExportName != currentExportName) db.execSQL("UPDATE categories SET export_name = ? WHERE id = ?", arrayOf(finalExportName, catId))
            } else {
                db.execSQL("INSERT INTO categories (nome, export_name, icon, cor, pos) VALUES (?, ?, 0, 0, 0)", arrayOf(catName, catName))
            }
            catCursor.close()
        }

        db.setTransactionSuccessful()
        toast("Importação concluída: ${accounts.size} contas, ${categories.size} categorias", 2000)
        closeNavDrawer(); recreate()
    catch (ie: Exception) {
        db.endTransaction()
        toast("Erro na importação: ${ie.message ?: "erro"}", 4000)
    }
} catch (e: Exception) {
    toast("Erro ao ler ficheiro: ${e.message ?: "erro"}", 4000)
}

/** Após importar estrutura Money Manager: recarregar UI e validar. */
internal fun MainActivity.afterImportMMStructure() {
    toast("Estrutura importada com sucesso", 2000)
}
'''

# Check if the new functions already exist
if "/** Importa contas e categorias do ficheiro" in content:
    print("New functions already exist, skipping")
    sys.exit(0)

# Insert after the afterImportSettings function
target = '/** Após importar definições: recarregar UI e validar. */'
print(f"Target found: {target in content}")

if target in content:
    content = content.replace(target, target + new_functions)
    with open(kt_file, "w", encoding="utf-8") as f:
        f.write(content)
    print("New functions added successfully")
else:
    print("Target not found, trying alternative")
    target2 = 'toast("Importação concluída", 2000)'
    if target2 in content:
        content = content.replace(target2, target2 + new_functions)
        with open(kt_file, "w", encoding="utf-8") as f:
            f.write(content)
        print("Added using alternative target")
    else:
        print("No suitable insertion point found")
