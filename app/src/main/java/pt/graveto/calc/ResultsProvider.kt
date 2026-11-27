package pt.graveto.calc

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

class ResultsProvider : ContentProvider() {
    override fun onCreate() = true
    private fun result(uri: Uri): File {
        require(uri.pathSegments.size == 1)
        val name = uri.lastPathSegment ?: throw java.io.FileNotFoundException()
        return when {
            Regex("resultado-[0-9]+[.]png").matches(name) ->
                File(context!!.cacheDir, "shared-results/$name")
            // Exportação Money Manager (Paulo 27-11-2026): .txt UTF-16 gerados pela opção «Exportar CSV».
            Regex("graveto-despesas-[0-9]{8}-[0-9]{6}[.]txt").matches(name) ->
                File(context!!.cacheDir, "exports/$name")
            else -> throw java.io.FileNotFoundException()
        }.also { if(!it.isFile) throw java.io.FileNotFoundException() }
    }
    override fun getType(uri: Uri) =
        if (uri.lastPathSegment?.endsWith(".txt") == true) "text/plain" else "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r")
        return ParcelFileDescriptor.open(result(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val file = result(uri)
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply { addRow(columns.map { when(it) { OpenableColumns.DISPLAY_NAME -> file.name; OpenableColumns.SIZE -> file.length(); else -> null } }.toTypedArray()) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = throw UnsupportedOperationException()
}
