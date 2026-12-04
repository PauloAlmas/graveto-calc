package pt.graveto.calc

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backup — «Fazer backup da base de dados» / «Restaurar backup» (Definições, v0.1.49).
 *
 * FORMATO: um ficheiro .json legível e independente da versão do SQLite/da app:
 *   { format:"graveto-backup", version:1, exportedAt, appVersion, activeProfile,
 *     profiles:[{id,nome,isDefault}],
 *     categories:[{profile,pos,nome,parent(nome|null),icon,iconKey,cor}],
 *     expenses:[{id,valor,moeda,categoria,dataHora,nota,valorEur|null,profileId|null}],
 *     phrases:{<idioma>:[{l,p}]}  (opcional: frases do Modo Mercado, só se personalizadas) }
 * O ícone leva também uma CHAVE estável («cart», «food»…): os ints de R.drawable podem mudar entre
 * compilações; ao restaurar a chave tem prioridade (os ícones novos usam ints estáveis 9001+).
 *
 * DESTINO/ORIGEM: Storage Access Framework (ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT) — o
 * utilizador escolhe onde guardar/ler, sem permissões de armazenamento.
 *
 * RESTAURO: o ficheiro é lido e VALIDADO por inteiro antes de tocar na base; depois SUBSTITUI
 * perfis, categorias e despesas numa única transação (se algo falhar, nada muda). Não inclui
 * preferências da app (ordem das 5 moedas, favoritas, taxas personalizadas, idioma).
 */

internal const val BACKUP_FORMAT = "graveto-backup"
internal const val BACKUP_VERSION = 1
internal const val REQ_BACKUP_EXPORT = 4201
internal const val REQ_BACKUP_RESTORE = 4202

internal class BackupExpense(
    val id: Long, val valor: Double, val moeda: String, val categoria: String,
    val dataHora: Long, val nota: String, val valorEur: Double?, val profileId: Long?)

internal class BackupData(
    val exportedAt: Long, val appVersion: String, val activeProfile: Long,
    val profiles: List<CategoryProfile>,
    val categories: Map<Long, List<CatDef>>,
    val expenses: List<BackupExpense>,
    /** Frases do Modo Mercado (JSON do objeto «phrases»); null = o backup não as traz (versões antigas). */
    val phrases: String? = null)

// ------------------------------------------------------------ chaves estáveis dos ícones

/** Ícones antigos (R.drawable) → chave estável. */
private fun iconKeys(): Map<Int, String> = mapOf(
    R.drawable.ic_cat_cart to "cart", R.drawable.ic_cat_food to "food",
    R.drawable.ic_cat_hygiene to "hygiene", R.drawable.ic_cat_health to "health",
    R.drawable.ic_cat_shirt to "shirt", R.drawable.ic_cat_home to "home", R.drawable.ic_cat_bus to "bus",
    R.drawable.ic_cat_zplane to "plane", R.drawable.ic_cat_zbag to "bag",
    R.drawable.ic_cat_zcoffee to "coffee", R.drawable.ic_cat_zdrink to "drink",
    R.drawable.ic_cat_zstar to "star", R.drawable.ic_cat_zcamera to "camera",
    R.drawable.ic_cat_zreceipt to "receipt", R.drawable.ic_cat_zwash to "wash",
    R.drawable.ic_cat_ztag to "tag", R.drawable.ic_cat_zticket to "ticket",
    R.drawable.ic_cat_zplate to "plate", R.drawable.ic_cat_zexchange to "exchange",
    R.drawable.ic_cat_pencil to "pencil", R.drawable.ic_cat_plus to "plus", R.drawable.ic_cat_zgrid to "grid")

// ------------------------------------------------------------ exportar

/** Lê a base e devolve o JSON do backup. */
internal fun buildBackupJson(ctx: Context, appVersion: String): String {
    val db = Expenses.get(ctx).readableDatabase
    val keys = iconKeys()
    val root = JSONObject()
    root.put("format", BACKUP_FORMAT)
    root.put("version", BACKUP_VERSION)
    root.put("exportedAt", System.currentTimeMillis())
    root.put("appVersion", appVersion)
    root.put("activeProfile", activeProfileId(ctx))

    val profiles = JSONArray()
    val cats = JSONArray()
    for (p in queryProfiles(db)) {
        profiles.put(JSONObject().put("id", p.id).put("nome", p.nome).put("isDefault", p.isDefault))
        queryCategories(db, p.id).forEachIndexed { i, c ->
            cats.put(JSONObject()
                .put("profile", p.id).put("pos", i).put("nome", c.nome)
                .put("icon", c.icon).put("iconKey", keys[c.icon] ?: JSONObject.NULL)
                .put("cor", c.cor).put("parent", c.parent ?: JSONObject.NULL))
        }
    }
    root.put("profiles", profiles)
    root.put("categories", cats)

    val exps = JSONArray()
    db.rawQuery(
        "SELECT id, valor, moeda, categoria, data_hora, nota, valor_eur, profile_id FROM expenses ORDER BY data_hora",
        null).use {
        while (it.moveToNext()) {
            exps.put(JSONObject()
                .put("id", it.getLong(0)).put("valor", it.getDouble(1)).put("moeda", it.getString(2))
                .put("categoria", it.getString(3)).put("dataHora", it.getLong(4))
                .put("nota", it.getString(5) ?: "")
                .put("valorEur", if (it.isNull(6)) JSONObject.NULL else it.getDouble(6))
                .put("profileId", if (it.isNull(7)) JSONObject.NULL else it.getLong(7)))
        }
    }
    root.put("expenses", exps)
    // Frases do Modo Mercado (só se foram personalizadas): campo novo, aditivo, versão do formato igual
    MarketPhrases.rawForBackup(ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE))?.let {
        try { root.put("phrases", JSONObject(it)) } catch (e: Exception) { }
    }
    return root.toString(1)
}

// ------------------------------------------------------------ ler e validar

/**
 * Interpreta e VALIDA o texto de um backup. Lança [IllegalArgumentException] (ou JSONException) se
 * não for um backup do Graveto Calc válido — antes de a base ser tocada.
 */
internal fun parseBackup(text: String): BackupData {
    val root = JSONObject(text)
    require(root.optString("format") == BACKUP_FORMAT) { "não é um backup do Graveto Calc" }
    val version = root.optInt("version", -1)
    require(version in 1..BACKUP_VERSION) { "versão de backup não suportada: $version" }

    val profiles = ArrayList<CategoryProfile>()
    val profileIds = HashSet<Long>()
    val pArr = root.getJSONArray("profiles")
    for (i in 0 until pArr.length()) {
        val o = pArr.getJSONObject(i)
        val id = o.getLong("id")
        val nome = o.getString("nome").trim()
        require(nome.isNotEmpty()) { "perfil sem nome" }
        require(profileIds.add(id)) { "perfil repetido: $id" }
        profiles.add(CategoryProfile(id, nome, o.optBoolean("isDefault", id == PROFILE_DEFAULT_ID)))
    }

    val byIconKey = HashMap<String, Int>()
    iconKeys().forEach { (icon, key) -> byIconKey[key] = icon }
    val cats = LinkedHashMap<Long, MutableList<CatDef>>()
    val cArr = root.getJSONArray("categories")
    val ordered = ArrayList<JSONObject>()
    for (i in 0 until cArr.length()) ordered.add(cArr.getJSONObject(i))
    ordered.sortBy { it.optInt("pos", 0) }
    val seen = HashSet<String>()
    for (o in ordered) {
        val pid = o.getLong("profile")
        require(profileIds.contains(pid)) { "categoria de um perfil que não existe: $pid" }
        val nome = o.getString("nome").trim()
        require(nome.isNotEmpty()) { "categoria sem nome" }
        require(seen.add("$pid|$nome")) { "categoria repetida: $nome" }
        val key = if (o.isNull("iconKey")) null else o.getString("iconKey")
        val icon = (if (key != null) byIconKey[key] else null) ?: remapLegacyIcon(o.getInt("icon"))
        val parent = if (o.isNull("parent")) null else o.getString("parent").trim()
        cats.getOrPut(pid) { ArrayList() }.add(CatDef(nome, icon, o.getInt("cor"), parent))
    }

    val expenses = ArrayList<BackupExpense>()
    val eArr = root.getJSONArray("expenses")
    for (i in 0 until eArr.length()) {
        val o = eArr.getJSONObject(i)
        val valor = o.getDouble("valor")
        require(!valor.isNaN() && !valor.isInfinite()) { "valor inválido" }
        val moeda = o.getString("moeda")
        val categoria = o.getString("categoria")
        require(moeda.isNotEmpty() && categoria.isNotEmpty()) { "registo sem moeda/categoria" }
        expenses.add(BackupExpense(
            o.getLong("id"), valor, moeda, categoria, o.getLong("dataHora"), o.optString("nota", ""),
            if (o.isNull("valorEur")) null else o.getDouble("valorEur"),
            if (o.isNull("profileId")) null else o.getLong("profileId")))
    }
    val phrasesJson = root.optJSONObject("phrases")?.toString()
    return BackupData(root.optLong("exportedAt", 0L), root.optString("appVersion", ""),
        root.optLong("activeProfile", PROFILE_DEFAULT_ID), profiles, cats, expenses, phrasesJson)
}

// ------------------------------------------------------------ restaurar

/** Substitui perfis, categorias e despesas pelos do backup — TUDO numa só transação. */
internal fun restoreBackup(ctx: Context, data: BackupData) {
    val db = Expenses.get(ctx).writableDatabase
    db.beginTransaction()
    try {
        db.delete("expenses", null, null)
        db.delete("categories", null, null)
        db.delete("profiles", null, null)
        for (p in data.profiles) {
            db.insertOrThrow("profiles", null, ContentValues().apply {
                put("id", p.id); put("nome", p.nome); put("is_default", if (p.isDefault) 1 else 0)
            })
        }
        seedBuiltinProfiles(db)                       // garante «Dia a Dia», «Fim de Semana» e «Viagem»
        for ((pid, list) in data.categories) persistCategories(db, list, pid)
        for (e in data.expenses) {
            val cv = ContentValues().apply {
                put("id", e.id); put("valor", e.valor); put("moeda", e.moeda)
                put("categoria", e.categoria); put("data_hora", e.dataHora); put("nota", e.nota)
                if (e.valorEur == null) putNull("valor_eur") else put("valor_eur", e.valorEur)
                if (e.profileId == null) putNull("profile_id") else put("profile_id", e.profileId)
            }
            db.insertWithOnConflict("expenses", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
        db.setTransactionSuccessful()
    } finally { db.endTransaction() }
    // Frases do Modo Mercado: só se o backup as traz; um backup antigo não apaga as atuais
    if (data.phrases != null) {
        ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().putString(MarketPhrases.PREF_KEY, data.phrases).apply()
    }
}

// ------------------------------------------------------------ lado da Activity (Definições)

/** «Fazer backup»: pede ao utilizador onde guardar o .json. */
internal fun MainActivity.startBackupExport() {
    val nome = "graveto-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"
    val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "application/json"
        putExtra(Intent.EXTRA_TITLE, nome)
    }
    try { startActivityForResult(i, REQ_BACKUP_EXPORT) } catch (e: Exception) { toast(t(R.string.backup_no_picker), 4000) }
}

/** «Restaurar backup»: pede ao utilizador o ficheiro. */
internal fun MainActivity.startBackupRestore() {
    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
    }
    try { startActivityForResult(i, REQ_BACKUP_RESTORE) } catch (e: Exception) { toast(t(R.string.backup_no_picker), 4000) }
}

/** Chamado por MainActivity.onActivityResult. */
internal fun MainActivity.handleBackupResult(requestCode: Int, resultCode: Int, data: Intent?) {
    if (requestCode != REQ_BACKUP_EXPORT && requestCode != REQ_BACKUP_RESTORE) return
    if (resultCode != Activity.RESULT_OK) return
    val uri = data?.data ?: return
    if (requestCode == REQ_BACKUP_EXPORT) writeBackup(uri) else readBackupAndConfirm(uri)
}

private fun MainActivity.writeBackup(uri: Uri) {
    try {
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
        val json = buildBackupJson(this, ver)
        val check = parseBackup(json)                  // o que exportamos TEM de ser restaurável
        val out = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("sem destino")
        out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        toast(t(R.string.backup_done, check.expenses.size, check.profiles.size), 4500)
    } catch (e: Exception) {
        toast(t(R.string.backup_failed) + " (" + (e.message ?: e.javaClass.simpleName) + ")", 5500)
    }
}

private fun MainActivity.readBackupAndConfirm(uri: Uri) {
    val data: BackupData = try {
        val input = contentResolver.openInputStream(uri) ?: throw IOException("sem origem")
        val text = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
        require(text.length < 80_000_000) { "ficheiro demasiado grande" }
        parseBackup(text)
    } catch (e: Exception) {
        toast(t(R.string.backup_invalid), 5500)
        return
    }
    val quando = if (data.exportedAt > 0L)
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "PT")).format(Date(data.exportedAt)) else "?"
    uiConfirm(
        t(R.string.backup_restore),
        t(R.string.backup_restore_confirm, quando, data.expenses.size, data.profiles.size),
        t(R.string.backup_restore_go), true
    ) {
        try {
            restoreBackup(this, data)
            afterRestore(data)
            toast(t(R.string.backup_restored, data.expenses.size), 4500)
        } catch (e: Exception) {
            toast(t(R.string.backup_failed) + " (" + (e.message ?: e.javaClass.simpleName) + ")", 5500)
        }
    }
}

/** Depois de restaurar: perfil ativo válido, categorias, barra e «Hoje» recarregados. */
private fun MainActivity.afterRestore(data: BackupData) {
    val db = Expenses.get(this).readableDatabase
    val ativo = if (profileExists(db, data.activeProfile)) data.activeProfile else PROFILE_DEFAULT_ID
    setActiveProfileId(this, ativo)
    if (barOrganize) exitOrganize()
    loadCategories()
    refreshActionBar()
    refreshInfoRow()
}
