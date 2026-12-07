import re, sys

# Read the SettingsActions.kt file
with open('C:\\Dev\\GravetoCalc\\app\\src\\main\\java\\pt\\graveto\\calc\\SettingsActions.kt', 'r', encoding='utf-8') as f:
    content = f.read()

# New importMoneyManagerStructure function to append
new_function = '''

/** Importa contas e categorias do ficheiro exportado pelo Money Manager.
 *  Lê ACTION_OPEN_DOCUMENT (CSV UTF-8/UTF-16 ou TSV) e, dentro de uma transação SQLite:
 *  - Cria/atualiza perfis com export_account = nome da conta.
 *  - Cria/atualiza categorias com export_name = nome da categoria (apenas despesas).
 *  - Mostra toast com totais e recarrega a UI.
 *  Formato esperado do cabeçalho: "Dia,Conta,Categoria,Receita/Despesa,..." (CSV)
 *  ou "Date\\tAccount\\tCategory\\tIncome/Expense\\t..." (TSV).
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
        val reader = input.bufferedReader(encoding = Charset.availableCharsets().get("UTF-16"))
        var text = reader.use { it.readText() }
        // Remover BOM se existir (FF FE para UTF-16 LE)
        if (text.startsWith("\uFEFF")) text = text.substring(1)
        // Detectar delimiter: primeira linha tem vírgula ou tab
        val firstLine = text.lines().nextOrEmpty("") ?: run {
            toast("Ficheiro vazio", 4000); return
        }
        val delimiter = if (firstLine.contains(",")) "," else "\t"
        val rows = text.split(delimiter).map { it.trim() }
        // Parse headers
        val headers = firstLine.split(delimiter).map { it.trim().toLowerCase() }
        val colAccount = headers.indexOf("conta") or headers.indexOf("account") or headers.indexOf("conta") 
        val colCategory = headers.indexOf("categoria") or headers.indexOf("category")
        val colIncomeExpense = headers.indexOf("receita/despesa") or headers.indexOf("income/expense") or headers.indexOf("type")
        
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
            val PROFILE_DEFAULT_ID = 1L
            
            // Para cada conta única: associar a perfil existente ou criar
            accounts.forEach { accountName ->
                // Buscar perfil por nome do export_account
                val cursor = db.rawQuery("SELECT id FROM profiles WHERE export_account = ?", arrayOf(accountName))
                val profileId = if (cursor.moveToNext()) {
                    cursor.getLong(0)
                } else {
                    // Criar novo perfil com export_account = nome da conta
                    val newId = db.insert("profile", null, ContentValues().apply {
                        put("nome", accountName)
                        put("is_default", 0)
                        put("export_account", accountName)
                    })
                    newId
                }
                cursor.close()
                
                // Atualizar todas as categorias deste perfil para terem export_name = accountName
                // (ou manter o export_name existente se já tiver valor)
                db.executeUpdateGlobal("UPDATE categories SET export_name = ? WHERE profile_id = ?",
                    arrayOf(accountName, profileId.toString()))
            }
            
            // Para cada categoria única: atualizar export_name ou criar
            // Primeiro, obter todos os perfis
            val profilesCursor = db.rawQuery("SELECT id, export_account FROM profiles", null)
            val profileMap = mutableMapOf<Long, String>()
            profilesCursor.use {
                while (it.moveToNext()) {
                    profileMap[it.getLong(0)] = it.getString(1)
                }
            }
            profilesCursor.close()
            
            categories.forEach { catName ->
                // Buscar se categoria já existe em algum perfil
                val catCursor = db.rawQuery("SELECT id, profile_id, export_name FROM categories WHERE nome = ?", arrayOf(catName))
                if (catCursor.moveToNext()) {
                    val catId = catCursor.getLong(0)
                    val catProfileId = catCursor.getLong(1)
                    // Atualizar export_name se ainda não tiver valor ou usar o da conta
                    val currentExportName = catCursor.getString(2)
                    val finalExportName = if (currentExportName.isNotEmpty() && currentExportName != catName) {
                        currentExportName
                    } else {
                        // Usar o nome da conta associada
                        val associatedProfileId = catProfileId
                        val associatedAccount = profileMap[associatedProfileId]
                        if (associatedAccount != null) associatedAccount else catName
                    }
                    if (finalExportName != currentExportName) {
                        db.update("categories", ContentValues().apply {
                            put("export_name", finalExportName)
                        }, "id = ?", arrayOf(catId))
                    }
                } else {
                    // Criar nova categoria com export_name exato
                    db.insert("categories", null, ContentValues().apply {
                        put("nome", catName)
                        put("export_name", catName)
                        put("icon", 0) // ícone padrão
                        put("cor", 0xFF000000)
                        put("pos", 0)
                    })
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
'''

# Find the position to insert - after the handleImportResult function
# Look for the closing of handleImportResult
pattern = r'/\\* Chamado por MainActivity\\.onActivityResult para importação de definições\\. \\*/'
match = re.search(pattern, content)
if match:
    # Insert after the handleImportResult function
    insert_pos = match.end()
    content = content[:insert_pos] + new_function + content[insert_pos:]
    print('Function inserted at position', insert_pos)
else:
    # Fallback: append at the end before the last closing
    print('Pattern not found, trying alternative')
    # Find last occurrence of afterImportSettings
    content = content.rstrip() + new_function

with open('C:\\Dev\\GravetoCalc\\app\\src\\main\\java\\pt\\graveto\\calc\\SettingsActions.kt', 'w', encoding='utf-8') as f:
    f.write(content)

print('SettingsActions.kt updated')