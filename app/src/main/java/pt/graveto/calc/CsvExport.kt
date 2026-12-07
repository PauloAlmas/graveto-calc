package pt.graveto.calc

import android.content.Context
import android.content.res.Resources
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exportação dos registos no formato de importação do Money Manager (Realbyte,
 * Android) — Paulo 27-11-2026: «export para vir no formato correcto», formato
 * validado no telemóvel dele com 102 movimentos importados sem erros.
 * (Formato anterior — .csv «;» UTF-8 para Excel — fica no histórico do git.)
 *
 * LOCAL: o ficheiro é escrito na cache da app e PARTILHADO pelo provider
 * próprio (ResultsProvider, authority já existente) — nunca vai para a cloud
 * nem para contactos por nossa iniciativa; o destino é escolha do utilizador
 * no painel de partilha do sistema.
 *
 * FORMATO VALIDADO (Money Manager → Mais → Backup → Import Excel File):
 *  - ficheiro .txt em UTF-16 LE COM BOM (FF FE): a app não lê .txt em UTF-8
 *    (0 linhas) e rejeita .csv à entrada («não é um arquivo Excel válido»);
 *  - separador TAB, fins de linha CRLF;
 *  - cabeçalho PT de 10 colunas (ver CSV_HEADER); datas dd/MM/aaaa SEM hora —
 *    a app segue o formato de data do dispositivo (mm/dd/aaaa, aaaa.MM.dd e
 *    aaaa-MM-dd ficam vermelhos); decimais com ponto (ex.: 70.0, 1.88).
 *
 * MAPEAMENTO (Graveto → Money Manager):
 *  - Dia = data do registo; Conta = nome do perfil Graveto («Dia a Dia»,
 *    «Viagem»…); Categoria/Subcategoria = principal/sub como antes; Nota = nota.
 *  - Montante = valor em EUR (moeda principal da app); Receita/Despesa =
 *    «Despesa» (o Graveto Calc regista despesas); Detalhes = hora do registo (HH:mm, v0.1.51:
 *    o Money Manager não lê hora na coluna Dia; validado: Nota e Detalhes aterram nos campos certos).
 *  - Montante Sub + Moeda = valor e moeda ORIGINAIS do registo, só quando a
 *    moeda não é EUR e existe equivalente EUR (evita duplicar o montante
 *    quando o registo já é em EUR). Mapeamento validado no telemóvel do Paulo
 *    29-11-2026: o Money Manager grava euros, valor original e moeda originais
 *    (o inverso — original no Montante com Moeda EUR — grava baht como euros).
 * Conta e categorias têm de existir no Money Manager com o MESMO
 *    nome, senão a app pede a decisão linha a linha (requisito da própria app;
 *    no ecrã de importação dá para criar o que falta com um toque).
 * Campos de texto com TAB, aspas ou quebras são citados («"» duplicadas).
 * Neutralização de fórmulas mantida: texto começado por = + - @ TAB CR ganha
 * prefixo «'» no FICHEIRO — os dados na base NUNCA são alterados.
 */
internal fun csvEscape(raw: String): String {
    var v = raw
    if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) v = "'" + v
    return if (v.any { it == '\t' || it == '"' || it == '\n' || it == '\r' })
        "\"" + v.replace("\"", "\"\"") + "\"" else v
}

internal fun csvNum(v: Double): String {
    // ponto decimal, sem separador de milhares, sem zeros supérfluos
    var t = String.format(Locale.US, "%.2f", v).trimEnd('0')
    if (t.endsWith(".")) t = t.dropLast(1)
    if (t.isEmpty() || t == "-0") t = "0"
    return t
}

internal const val CSV_HEADER = "Date\tAccount\tCategory\tSubcategory\tNote\tAmount\tIncome/Expense\tTag\tDescription\tAmount Sub\tCurrency"
internal const val CSV_PROFILE_DELETED = "Perfil apagado"

/**
 * Resolve, ao exportar, o NOME do perfil e a categoria PRINCIPAL de uma subcategoria.
 * [profileNames] = id → nome; [parents] = «idPerfil|subcategoria» → nome da principal.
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
 * Categorias do Graveto já com o NOME do Money Manager do Paulo (migração v6, 03-12-2026).
 * No Money Manager a sub vai sempre com a principal; no Graveto a barra é plana, por isso
 * a principal sai aqui pelo nome da sub (strings copiadas do xlsx dele).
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

/** Conta do Money Manager por país: só no perfil «Viagem», pela moeda do registo. */
internal fun mmConta(perfil: String, moeda: String): String {
    if (perfil != "Viagem") return perfil
    return when (moeda) {
        "THB" -> "Tail\u00E2ndia \uD83C\uDDF9\uD83C\uDDED"
        "MYR" -> "Mal\u00E1sia \uD83C\uDDF2\uD83C\uDDFE"
        else -> "Laos \uD83C\uDDF1\uD83C\uDDE6"   // LAK e EUR/outras: país atual da viagem
    }
}

/** Sub-moeda única do formato: o Money Manager só tem UMA sub-moeda por linha
 * e o Graveto guarda sempre o equivalente em EUR. */
private const val SUB_EUR = "EUR"

internal fun buildCsv(
    rows: List<ExpenseRow>,
    lookup: CsvLookup = CsvLookup(emptyMap(), emptyMap()),
    expenseLabel: String = "Despesa",
    dateFormatter: java.text.DateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
): String {
    val tf = SimpleDateFormat("HH:mm", Locale.US)
    val sb = StringBuilder()
    sb.append(CSV_HEADER).append("\r\n")
    rows.forEach { r ->
        val d = Date(r.dataHora)
        val pai = lookup.parent(r.profileId, r.categoria)      // não nulo = registo de SUBCATEGORIA
        val eur = r.valorEur
        val comSub = eur != null && r.moeda != SUB_EUR         // linha com moeda original + equivalente EUR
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

        sb.append(dateFormatter.format(d)).append('\t')                 // Date = formato do sistema (sem hora)
        sb.append(csvEscape(mmConta(lookup.perfil(r.profileId), r.moeda))).append('\t')
        sb.append(csvEscape(mainCategory)).append('\t')
        sb.append(csvEscape(subCategory)).append('\t')
        sb.append(csvEscape(r.nota)).append('\t')
        sb.append(csvNum(if (comSub) eur!! else r.valor)).append('\t')   // Montante = EUR
        sb.append(csvEscape(expenseLabel)).append('\t')                 // Income/Expense
        sb.append("").append('\t')                                      // Tag
        sb.append(tf.format(d)).append('\t')                             // Description = HH:mm
        sb.append(if (comSub) csvNum(r.valor) else "").append('\t')      // Amount Sub
        sb.append(if (comSub) r.moeda else "").append("\r\n")           // Currency
    }
    return sb.toString()
}

/** Escreve o .txt (UTF-16 LE + BOM, CRLF) na cache e devolve o ficheiro; null = sem
 * registos OU erro (nunca deixa ficheiro vazio/parcial: apaga e declara). */
internal fun MainActivity.exportCsvFile(): File? {
    val rows = listExpenses(this)
    if (rows.isEmpty()) { toast(t(R.string.ui_050)); return null }
    val dir = File(cacheDir, "exports").apply { mkdirs() }
    val nome = "graveto-despesas-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
    val f = File(dir, nome)
    return try {
        val expenseLabel = getSharedPreferences("graveto", Context.MODE_PRIVATE).getString("mm_expense_label", "Despesa") ?: "Despesa"
        // BOM FF FE + corpo em UTF-16 LE: é assim que o Money Manager lê o .txt
        val corpo = buildCsv(rows, csvLookup(this), expenseLabel).toByteArray(Charsets.UTF_16LE)
        f.writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + corpo)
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
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Graveto Calc — registos")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(i, "Exportar registos"))
}
