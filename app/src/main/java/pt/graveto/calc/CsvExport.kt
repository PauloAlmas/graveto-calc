package pt.graveto.calc

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exportação CSV dos registos (Paulo 17:34:41, opção no menu «Mais»).
 *
 * LOCAL: o ficheiro é escrito na cache da app e PARTILHADO pelo provider
 * próprio (ResultsProvider, authority já existente) — nunca vai para a cloud
 * nem para contactos por nossa iniciativa; o destino é escolha do utilizador
 * no painel de partilha do sistema.
 *
 * COLUNAS (v0.1.49): Data;Hora;Perfil;Categoria;Subcategoria;Moeda;Valor;Valor EUR;Nota.
 *  - Perfil = perfil ativo no momento do registo («Dia a Dia», «Viagem»…); registos antigos = «Dia a Dia».
 *  - Categoria = a categoria PRINCIPAL; Subcategoria = a sub (vazio se o registo é da principal).
 *    A despesa guarda só o nome da categoria usada; a hierarquia é lida da base ao exportar
 *    (CsvLookup). Categoria apagada depois → fica na coluna Categoria, sem subcategoria.
 * Formato PT: separador «;», decimais com vírgula, datas dd/MM/aaaa HH:mm,
 * UTF-8 SEM BOM (Paulo 07-11 13:12: com BOM o Excel mostrava «ï»¿Data» na 1.ª coluna).
 * Campos de texto com «;», aspas ou quebras são citados («"» duplicadas).
 * Neutralização de fórmulas: texto começado por = + - @ TAB CR ganha prefixo
 * «'» no FICHEIRO — os dados na base NUNCA são alterados.
 */
internal fun csvEscape(raw: String): String {
    var v = raw
    if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) v = "'" + v
    return if (v.any { it == ';' || it == '"' || it == '\n' || it == '\r' })
        "\"" + v.replace("\"", "\"\"") + "\"" else v
}

internal fun csvNum(v: Double): String {
    // PT: vírgula decimal, sem separador de milhares, sem zeros supérfluos
    var t = String.format(Locale.US, "%.2f", v).replace('.', ',').trimEnd('0').trimEnd(',')
    if (t.endsWith(",")) t = t.dropLast(1)
    if (t.isEmpty() || t == "-0") t = "0"
    return t
}

internal const val CSV_HEADER = "Data;Hora;Perfil;Categoria;Subcategoria;Moeda;Valor;Valor EUR;Nota"
internal const val CSV_PROFILE_DELETED = "Perfil apagado"

/**
 * Resolve, ao exportar, o NOME do perfil e a categoria PRINCIPAL de uma subcategoria.
 * [profileNames] = id → nome; [parents] = «idPerfil|subcategoria» → nome da principal.
 */
internal class CsvLookup(
    private val profileNames: Map<Long, String>,
    private val parents: Map<String, String>
) {
    fun perfil(profileId: Long?): String {
        val id = profileId ?: PROFILE_DEFAULT_ID
        return profileNames[id] ?: if (id == PROFILE_DEFAULT_ID) "Dia a Dia" else CSV_PROFILE_DELETED
    }
    fun parent(profileId: Long?, categoria: String): String? =
        parents[(profileId ?: PROFILE_DEFAULT_ID).toString() + "|" + categoria]
}

/** Lê da base os perfis e as relações sub → principal. */
internal fun csvLookup(ctx: Context): CsvLookup {
    val db = Expenses.get(ctx).readableDatabase
    val names = HashMap<Long, String>()
    queryProfiles(db).forEach { names[it.id] = it.nome }
    val parents = HashMap<String, String>()
    db.rawQuery(
        "SELECT c.profile_id, c.nome, p.nome FROM categories c JOIN categories p ON c.parent_id = p.id", null).use {
        while (it.moveToNext()) parents[it.getLong(0).toString() + "|" + it.getString(1)] = it.getString(2)
    }
    return CsvLookup(names, parents)
}

internal fun buildCsv(rows: List<ExpenseRow>, lookup: CsvLookup = CsvLookup(emptyMap(), emptyMap())): String {
    val df = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "PT"))
    val hf = SimpleDateFormat("HH:mm", Locale("pt", "PT"))
    val sb = StringBuilder()   // SEM BOM (Paulo 07-11 13:12: Excel mostrava «ï»¿Data»)
    sb.append(CSV_HEADER).append('\n')
    rows.forEach { r ->
        val d = Date(r.dataHora)
        val pai = lookup.parent(r.profileId, r.categoria)      // não nulo = o registo é de uma SUBCATEGORIA
        sb.append(df.format(d)).append(';')
        sb.append(hf.format(d)).append(';')
        sb.append(csvEscape(lookup.perfil(r.profileId))).append(';')
        sb.append(csvEscape(pai ?: r.categoria)).append(';')     // Categoria = principal
        sb.append(csvEscape(if (pai != null) r.categoria else "")).append(';')   // Subcategoria
        sb.append(csvEscape(r.moeda)).append(';')
        sb.append(csvNum(r.valor)).append(';')
        sb.append(r.valorEur?.let { csvNum(it) } ?: "").append(';')
        sb.append(csvEscape(r.nota)).append("\n")
    }
    return sb.toString()
}

/** Escreve o CSV na cache e devolve o ficheiro; null = sem registos OU erro
 * (nunca deixa ficheiro vazio/parcial: apaga e declara). */
internal fun MainActivity.exportCsvFile(): File? {
    val rows = listExpenses(this)
    if (rows.isEmpty()) { toast(t(R.string.ui_050)); return null }
    val dir = File(cacheDir, "exports").apply { mkdirs() }
    val nome = "graveto-despesas-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".csv"
    val f = File(dir, nome)
    return try {
        f.writeText(buildCsv(rows, csvLookup(this)), Charsets.UTF_8)
        if (f.length() == 0L) throw java.io.IOException("ficheiro vazio")
        f
    } catch (e: Exception) {
        f.delete()
        toast("Falha ao exportar: ${e.message ?: "erro"}")
        null
    }
}

/** Partilha o ficheiro via painel do sistema (URI content:// do provider próprio). */
internal fun MainActivity.shareCsv(f: File) {
    val uri = Uri.parse("content://" + packageName + ".results/" + f.name)
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Graveto Calc — registos")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(i, "Exportar registos (CSV)"))
}
