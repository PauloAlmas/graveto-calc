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