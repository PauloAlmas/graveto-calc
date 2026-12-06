package pt.graveto.calc

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

/**
 * DatabaseModule — lógica de guardar os dados.
 *
 * Carrega e guarda o estado da app em SharedPreferences («graveto»): taxas,
 * moedas personalizadas, linha selecionada, favoritos e expressão em edição.
 * Inclui também a atualização das taxas de câmbio (rede) e o seu cache local.
 *
 * E a gravação de DESPESAS em base SQLite própria («graveto.db», tabela
 * «expenses»: id, valor, moeda, categoria, data_hora, nota), com anular (undo).
 * A listagem das despesas guardadas entra no HistoryScreen (fase futura).
 */

// ------------------------------------------------------------ estado
internal fun MainActivity.loadState() {
    prefs = getSharedPreferences("graveto", Context.MODE_PRIVATE)
    val r = prefs.getString("rates", null)
    if (r != null) {
        val o = JSONObject(r)
        o.keys().forEach { perEur[it] = o.getDouble(it) }
        updated = prefs.getString("updated", updated)!!
    } else {
        // valores INDICATIVOS (aproximados) só para a 1.ª abertura sem rede
        perEur.putAll(mapOf("EUR" to 1.0, "THB" to 37.5, "BRL" to 6.12, "CNY" to 7.5,
            "LAK" to 24920.0, "USD" to 1.10, "GBP" to 0.85))
    }
    val c = prefs.getString("customs", "[]")!!
    val arr = JSONArray(c)
    for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        customs.add(MainActivity.Custom(o.getString("s"), o.getString("n"), o.getString("b"), o.getDouble("r")))
    }
    // Ordem das moedas: ORIGEM = base SQLite kv.sel (Paulo 17:06:24). Se a base
    // ainda não tem a chave, importa a ordem legada das prefs (aditivo — a chave
    // das prefs fica intacta) e semeia a base.
    normalSelected.addAll(loadCurrencyOrder(this, prefs.getString("sel", "THB,EUR,BRL,CNY,LAK")!!))
    prefs.getString("favs", "")!!.split(",").filter { it.isNotBlank() }.forEach { favs.add(it) }
    expr = prefs.getString("lastExpression", "") ?: ""
    // Modo viagem (07-11): lista própria de 2 moedas [país, nossa]; vazia até ser ligado 1.ª vez.
    prefs.getString("travelList", "")!!.split(",").filter { it.isNotBlank() }.take(2).forEach { travelSelected.add(it) }
    if (travelSelected.size < 2) travelSelected.clear()
    normalSel = prefs.getInt("activeCell",0).coerceIn(0,(normalSelected.size-1).coerceAtLeast(0))
    travelSel = prefs.getInt("travelSel",0).coerceIn(0,1)
    travelHomeIdx = prefs.getInt("travelHomeIdx", 1).coerceIn(0,1)
    travelMode = prefs.getBoolean("travelMode", false) && travelSelected.size == 2
    sel = if (travelMode) travelSel else normalSel
    retainedValue = prefs.getString("preciseValue",null)?.toDoubleOrNull()?.takeIf { it.isFinite() }
    lastValidResult = prefs.getString("lastValidResult",null)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
    savedCursor = prefs.getInt("lastCursor",expr.length).coerceIn(0,expr.length)
    base = prefs.getString("base", "EUR")!!
    haptic = prefs.getBoolean("haptic", true)
    clearAfterSave = prefs.getBoolean("clearAfterSave", true)   // 066: defeito LIGADO
    loadCategories()    // categorias persistidas (defeito = lista aprovada, UI igual até edição)
}

internal fun MainActivity.saveState() {
    val arr = JSONArray()
    customs.forEach { arr.put(JSONObject().put("s", it.sym).put("n", it.name).put("b", it.base).put("r", it.rate)) }
    prefs.edit().putString("customs", arr.toString())
        .putString("sel", normalSelected.joinToString(","))   // espelho legado; a ORIGEM é kv.sel na base
        .putString("travelList", travelSelected.joinToString(","))
        .putBoolean("travelMode", travelMode)
        .putInt("travelSel", if (travelMode) sel else travelSel)
        .putInt("travelHomeIdx", travelHomeIdx)
        .putString("favs", favs.joinToString(","))
        .putString("base", base).putBoolean("haptic", haptic)
        .putBoolean("clearAfterSave", clearAfterSave)
        .putString("lastExpression",expr).putInt("activeCell", if (travelMode) normalSel else sel)
        .putString("preciseValue",retainedValue?.toString())
        .putString("lastValidResult",lastValidResult.toString())
        .putInt("lastCursor",activeEditor?.selectionStart?.coerceIn(0,expr.length) ?: expr.length).apply()
    saveCurrencyOrder(this, normalSelected.joinToString(","))
}

/** Ordem das moedas na base (kv.sel) — origem única (Paulo 17:06:24). */
internal fun saveCurrencyOrder(ctx: android.content.Context, order: String) {
    Expenses.get(ctx).writableDatabase.execSQL(
        "INSERT OR REPLACE INTO kv (key, value) VALUES ('sel', ?)", arrayOf(order))
}

/** Lê a ordem da base; se a chave ainda não existir, usa o legado das prefs
 * (importação ADITIVA — nada é apagado) e semeia a base. */
internal fun loadCurrencyOrder(ctx: android.content.Context, legacySel: String): List<String> {
    val db = Expenses.get(ctx).writableDatabase
    db.rawQuery("SELECT value FROM kv WHERE key='sel'", null).use {
        if (it.moveToFirst()) return it.getString(0).split(",")
    }
    saveCurrencyOrder(ctx, legacySel)   // semeia a base; prefs ficam intactas
    return legacySel.split(",")
}

// ------------------------------------------------------------ rede
internal fun MainActivity.refresh() {
    if(refreshing) return
    refreshing=true
    if(ratesBoxReady() && !onConverter) renderRates()
    Thread {
        try {
            val c = URL("https://open.er-api.com/v6/latest/EUR").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            if (o.getString("result") != "success") throw Exception("api")
            val rr = o.getJSONObject("rates")
            val m = HashMap<String, Double>()
            rr.keys().forEach { m[it] = rr.getDouble(it) }
            val stamp = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.US).format(Date())
            runOnUiThread {
                refreshing=false
                history.clear(); historyFailed.clear()
                perEur.clear(); perEur.putAll(m); updated = stamp
                prefs.edit().putString("rates", rr.toString()).putString("updated", stamp).apply()
                renderAll(); toast(t(R.string.ui_052))
            }
        } catch (e: Exception) {
            runOnUiThread { refreshing=false; if(!onConverter) renderRates(); toast(t(R.string.ui_053)) }
        }
    }.apply { isDaemon = true }.start()   // neutro no Android; nos testes JVM
    // uma espera de DNS sem rede não impede o worker de terminar
}

// ------------------------------------------------------------ gravação de despesas (SQLite)

/**
 * Base de dados SQLite das despesas.
 * Tabela «expenses»: id, valor, moeda, categoria, data_hora, nota.
 * Singleton simples: abre na primeira utilização e acompanha a vida da app.
 * NÃO toca nas SharedPreferences existentes (estado da app fica intacto).
 */
internal class ExpenseDb(private val appCtx: Context) : SQLiteOpenHelper(appCtx, "graveto.db", null, 7) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE expenses (" +
                "id INTEGER PRIMARY KEY, " +
                "valor REAL NOT NULL, " +
                "moeda TEXT NOT NULL, " +
                "categoria TEXT NOT NULL, " +
                "data_hora INTEGER NOT NULL, " +
                "nota TEXT NOT NULL DEFAULT '', " +
                "valor_eur REAL, " +        // EUR à taxa do MOMENTO da gravação; NULL se sem taxa
                "profile_id INTEGER)"       // perfil ativo no momento do registo (v5); NULL = antigo
        )
        db.execSQL("CREATE TABLE kv (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        createProfilesTable(db)
        createCategoriesTable(db)
        seedBuiltinProfiles(db)
        seedProfileCategories(db)           // «Fim de Semana» e «Viagem»; «Dia a Dia» semeia-se no 1.º load
    }
    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        if (oldV < 2) db.execSQL("ALTER TABLE expenses ADD COLUMN valor_eur REAL")
        // Registos antigos ficam com valor_eur NULL — NUNCA preenchidos com conversão posterior.
        if (oldV < 3) db.execSQL("CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        // v5: perfis + categorias com id/perfil/pai + expenses.profile_id. Corre ANTES dos passos
        // antigos abaixo, que já usam o esquema novo (perfil 1 = «Dia a Dia»).
        if (oldV < 5) migrateToProfiles(db, hadCategories = oldV >= 3)
        if (oldV < 3) {
            // Migração NÃO destrutiva das prefs legadas (Paulo 16:59:30): importa
            // nomes/cores/ícones/ordem existentes; a chave das prefs fica intacta.
            importLegacyCategories(appCtx, db)
        }
        if (oldV < 4) {
            // Categorias de viagem (Paulo 05-11 22:08): INSERT OR IGNORE no FIM da
            // lista — preserva SEMPRE ordem/nomes/cores existentes e os registos.
            seedTravelCategories(db)
        }
        if (oldV < 5) seedProfileCategories(db)   // «Fim de Semana» e «Viagem» (se vazios)
        // v6 (Paulo 03-12-2026): nomes iguais aos do Money Manager. Só em bases já na v5 (a dele).
        if (oldV == 5) renameCategoriesToMoneyManager(db)
        // v7 (Paulo 03-12-2026): ordem da entrada rápida pela frequência do export do Money Manager.
        if (oldV in 5..6) reorderQuickEntryMM(db)
    }
}

/** Seed aditivo das categorias de viagem NO PERFIL «DIA A DIA»: ignora nomes existentes
 * (UNIQUE perfil+nome) e acrescenta as novas com pos a seguir à última — ordem do utilizador intacta. */
internal fun seedTravelCategories(db: SQLiteDatabase) {
    travelCategories().forEach { c ->
        db.execSQL("INSERT OR IGNORE INTO categories (profile_id, nome, icon, cor, pos) " +
            "SELECT ?, ?, ?, ?, COALESCE(MAX(pos), -1) + 1 FROM categories WHERE profile_id = ?",
            arrayOf(PROFILE_DEFAULT_ID, c.nome, c.icon, c.cor, PROFILE_DEFAULT_ID))
    }
}

internal object Expenses {
    @Volatile private var db: ExpenseDb? = null
    @Synchronized fun get(ctx: Context): ExpenseDb = db ?: ExpenseDb(ctx.applicationContext).also { db = it }
}

/**
 * Guarda uma despesa: valor da linha em edição, moeda da linha selecionada,
 * categoria tocada, data/hora atual e nota (vazia nesta fase — edição futura).
 * Mostra a barra «Despesa Registada / Desfazer». Protegido contra duplo toque acidental.
 */
internal fun MainActivity.saveExpense(categoria: String): Boolean {
    val now = System.currentTimeMillis()
    // Debounce 400 ms POR ÍCONE (Paulo 16:14:10, faixa 300–500): toques acidentais
    // no MESMO ícone são ignorados; cliques intencionais >400 ms gravam cada um
    // uma despesa nova, mesmo com o mesmo valor (ex: 3 cafés iguais).
    if (now - (lastTapAt[categoria] ?: 0L) < 400) return false
    val v = valueForSaving() ?: return false                  // expressão que não avalia: NÃO grava resultado anterior (07-11)
    if (v == 0.0) return false                                // valor 0 NÃO grava (Paulo 06-11)
    val moeda = selected.getOrNull(sel) ?: base               // moeda da linha selecionada
    // Mesma moeda (EUR em EUR): guarda só UMA vez — sem duplicar valor_eur (Paulo 06-11).
    val valorEur = if (moeda == "EUR") null else conv(v, moeda, "EUR")?.takeIf { it.isFinite() }   // taxa do MOMENTO da gravação
    if (!insertExpense(this, now, v, moeda, categoria, pendingNote, valorEur)) {   // nota do modal Lápis
        toast(t(R.string.ui_049))
        return false
    }
    lastTapAt[categoria] = now
    lastExpenseId = now                                       // id visível no aviso «Guardado»
    // 066 (Paulo 02:26): «Limpar valor após guardar» (Definições, defeito ON).
    // ON: o valor da moeda ativa volta a vazio depois de guardar; OFF: mantém
    // (comportamento 16:14:10). AwaitingNewInput continua: a 1.ª tecla inicia
    // um NOVO número em ambos os casos.
    if (clearAfterSave) {
        // Paulo 06-11 06:45 (ponto 13): o valor ANTIGO faz fade out (350ms) e
        // SÓ DEPOIS aparece o 0,00 — o cérebro regista o guardar. Os dados já
        // ficam limpos de imediato (teclas durante a animação não se perdem).
        expr = ""; retainedValue = null; lastValidResult = 0.0
        val ev = activeEditor
        if (ev != null) {
            ev.animate().alpha(0f).setDuration(700).withEndAction {
                if (expr.isEmpty()) {   // tecla durante o fade: o novo valor fica
                    updatingEditor = true; ev.setText(""); updatingEditor = false
                    refreshAmounts()
                }
                ev.animate().alpha(1f).setDuration(120).start()
            }.start()
        } else refreshAmounts()
        saveState()
    }
    awaitingNewInput = true
    pendingNote = ""                                          // a nota é de UMA gravação só
    refreshInfoRow()                                          // «Hoje: x EUR» atualiza de imediato
    showSavedSnack(now, v, moeda, categoria)
    // 06-11 06:45 (ponto 13): o pulso 90/140ms dos dois casos é SUBSTITUÍDO —
    // ON: fade 350ms acima; OFF: valor fica SEM qualquer animação.
    // A confirmação visual continua na pílula «Guardado» (snackbar).
    return true
}

/** Lista todos os registos, mais recentes primeiro (para Histórico / Visão Rápida). */
/** Renomeia a categoria em TODOS os registos do histórico (escolha explícita do
 * utilizador ao renomear na folha Editar): só a coluna «categoria» muda —
 * valores, moedas, datas, notas e valor_eur ficam intactos. Devolve as linhas tocadas. */
internal fun renameExpensesCategory(db: SQLiteDatabase, oldNome: String, newNome: String): Int {
    if (oldNome == newNome) return 0
    val cv = ContentValues().apply { put("categoria", newNome) }
    return db.update("expenses", cv, "categoria = ?", arrayOf(oldNome))
}

/** Renomeia a categoria SÓ nos registos do perfil [profileId] (registos antigos, profile_id NULL,
 * contam como «Dia a Dia»). Evita mexer no histórico de outro perfil com a mesma categoria. */
internal fun renameExpensesCategoryInProfile(db: SQLiteDatabase, oldNome: String, newNome: String, profileId: Long): Int {
    if (oldNome == newNome) return 0
    val cv = ContentValues().apply { put("categoria", newNome) }
    return if (profileId == PROFILE_DEFAULT_ID)
        db.update("expenses", cv, "categoria = ? AND (profile_id = ? OR profile_id IS NULL)",
            arrayOf(oldNome, profileId.toString()))
    else
        db.update("expenses", cv, "categoria = ? AND profile_id = ?", arrayOf(oldNome, profileId.toString()))
}

internal fun listExpenses(ctx: android.content.Context): List<ExpenseRow> {
    val out = ArrayList<ExpenseRow>()
    val c = Expenses.get(ctx).readableDatabase.rawQuery(
        "SELECT id, valor, moeda, categoria, data_hora, nota, valor_eur, profile_id FROM expenses ORDER BY data_hora DESC", null)
    c.use {
        val eurIdx = it.getColumnIndex("valor_eur")
        val profIdx = it.getColumnIndex("profile_id")
        while (it.moveToNext()) {
            out.add(ExpenseRow(
                it.getLong(0), it.getDouble(1), it.getString(2), it.getString(3),
                it.getLong(4), it.getString(5) ?: "",
                if (it.isNull(eurIdx)) null else it.getDouble(eurIdx),
                if (it.isNull(profIdx)) null else it.getLong(profIdx)))
        }
    }
    return out
}

/** Apaga UM registo por id (swipe do Histórico). */
internal fun deleteExpense(ctx: android.content.Context, id: Long) {
    Expenses.get(ctx).writableDatabase.delete("expenses", "id = ?", arrayOf(id.toString()))
}

/** Atualiza a nota de UM registo por id (swipe direito / edição rápida do Histórico). */
internal fun updateExpenseNote(ctx: android.content.Context, id: Long, nota: String): Boolean {
    val cv = ContentValues().apply {
        put("nota", nota)
    }
    return try {
        Expenses.get(ctx).writableDatabase.update("expenses", cv, "id = ?", arrayOf(id.toString())) > 0
    } catch (e: Exception) { false }
}

/** Apaga TODOS os registos — só via «Limpar Tudo» com confirmação. */
internal fun deleteAllExpenses(ctx: android.content.Context) {
    Expenses.get(ctx).writableDatabase.delete("expenses", null, null)
}

/** Apaga SÓ os registos dentro de [ini, fim) — «Limpar Hoje/Ontem» (05-11 21:35),
 * com o MESMO critério de intervalo usado pela lista e pela contagem X. */
internal fun deleteExpensesInRange(ctx: android.content.Context, ini: Long, fim: Long) {
    Expenses.get(ctx).writableDatabase.delete("expenses", "data_hora >= ? AND data_hora < ?",
        arrayOf(ini.toString(), fim.toString()))
}

/** Grava UMA despesa (usado pela app e pela janela flutuante). Devolve false se a base falhar. */
internal fun insertExpense(
    ctx: android.content.Context, id: Long, valor: Double, moeda: String,
    categoria: String, nota: String, valorEur: Double?,
    profileId: Long = activeProfileId(ctx)          // perfil ativo no momento do registo
): Boolean {
    val cv = ContentValues().apply {
        put("id", id); put("valor", valor); put("moeda", moeda)
        put("categoria", categoria); put("data_hora", id); put("nota", nota)
        if (valorEur == null) putNull("valor_eur") else put("valor_eur", valorEur)
        put("profile_id", profileId)
    }
    return try {
        Expenses.get(ctx).writableDatabase.insertOrThrow("expenses", null, cv)
        true
    } catch (e: Exception) { false }
}

/** Nomes das [n] categorias mais usadas (mais registos primeiro; empate = a mais recente). */
internal fun topCategoryNames(ctx: android.content.Context, n: Int): List<String> {
    val out = ArrayList<String>()
    val c = Expenses.get(ctx).readableDatabase.rawQuery(
        "SELECT categoria FROM expenses GROUP BY categoria ORDER BY COUNT(*) DESC, MAX(data_hora) DESC LIMIT ?",
        arrayOf(n.toString()))
    c.use { cur -> while (cur.moveToNext()) out.add(cur.getString(0)) }
    return out
}

/** Apaga EXATAMENTE o filtro do Histórico: período [ini, fim) e, se houver, só essa categoria. */
internal fun deleteExpensesFiltered(ctx: android.content.Context, ini: Long, fim: Long, categoria: String?) {
    val db = Expenses.get(ctx).writableDatabase
    if (categoria == null) {
        db.delete("expenses", "data_hora >= ? AND data_hora < ?", arrayOf(ini.toString(), fim.toString()))
    } else {
        db.delete("expenses", "data_hora >= ? AND data_hora < ? AND categoria = ?",
            arrayOf(ini.toString(), fim.toString(), categoria))
    }
}

/** Arredonda a 2 casas EXATAMENTE como o export (String.format %.2f): a app e o
 * ficheiro mostram sempre o mesmo valor por linha (Paulo 27-11). */
internal fun round2Export(v: Double): Double = String.format(Locale.US, "%.2f", v).toDouble()

/** Soma de valores EUR linha a linha JÁ arredondados como no export — o total na app
 * bate certo com a soma do ficheiro (Paulo 27-11: 234,09 = 234,09, nunca 234,11). */
internal fun sumEurLineRounded(values: List<Double>): Double = values.fold(0.0) { a, v -> a + round2Export(v) }

/** Total em EUR e nº de registos num intervalo [ini, fim) — EUR em EUR = o valor;
 * outra moeda = só o valor_eur gravado no ato (sem taxa não soma).
 * Soma linha a linha JÁ arredondada como o export (Paulo 27-11) — nunca a soma crua. */
internal fun totalEurInRange(ctx: android.content.Context, ini: Long, fim: Long): Pair<Double, Int> {
    val c = Expenses.get(ctx).readableDatabase.rawQuery(
        "SELECT CASE WHEN moeda = 'EUR' THEN valor ELSE COALESCE(valor_eur, 0) END " +
            "FROM expenses WHERE data_hora >= ? AND data_hora < ?",
        arrayOf(ini.toString(), fim.toString()))
    return c.use { cur ->
        var total = 0.0
        while (cur.moveToNext()) total += round2Export(cur.getDouble(0))
        Pair(total, cur.count)
    }
}

/** Formata o valor para o aviso: 2 casas com vírgula, zeros finais cortados (1,33 · 900,3 · 5). */
internal fun fmtValorSnack(v: Double): String {
    var t = String.format(Locale.US, "%.2f", v).replace('.', ',')
    if (t.contains(',')) t = t.trimEnd('0').trimEnd(',')
    return t
}

/**
 * Aviso «Guardado: <valor> <moeda> - <categoria> / Desfazer» (5 s), branco de
 * cantos arredondados (referência 15:44:37), NO TOPO logo abaixo da barra azul,
 * a flutuar sobre a lista (Paulo 16:14:07). A moeda mostrada é a do PRÓPRIO
 * registo (linha selecionada) — nunca o código EUR colado a outro montante.
 * Cada aviso transporta o SEU id: «Desfazer» apaga apenas o registo visível.
 */
internal fun MainActivity.showSavedSnack(id: Long, v: Double, moeda: String, categoria: String) {
    snackView?.let { contentBox.removeView(it) }; snackView = null
    snackHandler.removeCallbacksAndMessages(null)
    val bar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), 0, dp(8), 0)
        background = GradientDrawable().apply { setColor(0xFFFFFFFF.toInt()); cornerRadius = dp(24).toFloat() }
        elevation = dp(4).toFloat()
    }
    bar.addView(TextView(this).apply {
        text = t(R.string.ui_048) + fmtValorSnack(v) + " " + moeda + " - " + categoria
        textSize = 15f; setTextColor(0xFF1B1E24.toInt()); setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
    }, LinearLayout.LayoutParams(0, WC, 1f))
    bar.addView(TextView(this).apply {
        text = t(R.string.ui_047); textSize = 15f; setTextColor(0xFF1E7BD6.toInt()); setPadding(dp(16), 0, dp(8), 0)
        setOnClickListener {
            deleteExpense(this@showSavedSnack, id)            // apaga SÓ o registo deste aviso
            refreshInfoRow()
            if (lastExpenseId == id) lastExpenseId = -1L
            if (snackView === bar) { contentBox.removeView(bar); snackView = null }
        }
    }, LinearLayout.LayoutParams(WC, MP))
    // PÍLULA flutuante (Paulo 16:25:03): wrap-content centrado, margens laterais,
    // cantos de pílula — não cobre a lista toda nem a 1.ª moeda de lado a lado.
    // Largura máxima = ecrã − 32dp, com o texto elipsado: «Desfazer» fica SEMPRE visível.
    contentBox.addView(bar, FrameLayout.LayoutParams(WC, dp(48), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(6) })
    bar.post {
        val maxW = contentBox.width - dp(32)
        if (bar.width > maxW) { bar.layoutParams.width = maxW; bar.layoutParams = bar.layoutParams }
    }
    snackView = bar
    bar.translationY = -dp(60).toFloat()
    bar.animate().translationY(0f).setDuration(200).start()  // desliza de cima
    snackHandler.postDelayed({
        if (snackView === bar) {
            snackView = null
            bar.animate().translationY(-dp(60).toFloat()).setDuration(180)
                .withEndAction { contentBox.removeView(bar) }.start()
        }
    }, 5000)
}

/** Graveto → nome exacto no Money Manager do Paulo (strings do xlsx dele). Sem equivalente
 * claro, ficam como estão: Café, Compras, Turismo, Atividades, Entretenimento, Geral,
 * Taxas e Impostos, Lavandaria, Taxas de Câmbio. */
internal val MM_RENAMES: List<Pair<String, String>> = listOf(
    "Comida de Rua" to "Comida \uD83C\uDF2E",
    "Restaurantes" to "Restaurantes \uD83C\uDF7D\uFE0F",
    "Bebidas" to "Bebidas \uD83C\uDF7E",
    "Higiene" to "Higiene \uD83E\uDEA5",
    "Saúde" to "\uD83E\uDDD8\uD83C\uDFFC Sa\u00FAde",
    "Roupa" to "Roupa",
    "Alojamento" to "\uD83D\uDECC Alojamento",
    "Transporte" to "\uD83D\uDE96 Transport",
    "Voos" to "\u2708\uFE0F Avi\u00E3o")

/** Renomeia, em CADA perfil, categorias e registos. Não apaga nada: se o nome novo já existir
 * no perfil, a categoria antiga fica como está (o UNIQUE perfil+nome não se viola). */
internal fun renameCategoriesToMoneyManager(db: SQLiteDatabase) {
    val profiles = ArrayList<Long>()
    db.rawQuery("SELECT DISTINCT profile_id FROM categories", null).use { while (it.moveToNext()) profiles.add(it.getLong(0)) }
    for (p in profiles) for ((old, new) in MM_RENAMES) {
        if (old == new) continue
        val has = db.rawQuery("SELECT 1 FROM categories WHERE profile_id = ? AND nome = ?", arrayOf(p.toString(), old)).use { it.moveToFirst() }
        val clash = db.rawQuery("SELECT 1 FROM categories WHERE profile_id = ? AND nome = ?", arrayOf(p.toString(), new)).use { it.moveToFirst() }
        if (!has || clash) continue
        db.execSQL("UPDATE categories SET nome = ? WHERE profile_id = ? AND nome = ?", arrayOf(new, p, old))
        renameExpensesCategoryInProfile(db, old, new, p)
    }
}

/** Entrada rápida (barra e «+»), por esta ordem e com os nomes originais do Money Manager
 * (Paulo, WhatsApp 03-12-2026 20:44). Strings copiadas do export dele. */
internal val MM_QUICK_ORDER: List<CatDef> = listOf(
    CatDef("Comida \uD83C\uDF2E", R.drawable.ic_cat_food, 0xFFE53935.toInt()),
    CatDef("Bebidas \uD83C\uDF7E", R.drawable.ic_cat_zdrink, 0xFF8E24AA.toInt()),
    CatDef("Supermercado", R.drawable.ic_cat_cart, 0xFF1E88E5.toInt()),
    CatDef("Restaurantes \uD83C\uDF7D\uFE0F", R.drawable.ic_cat_zplate, 0xFFFB8C00.toInt()),
    CatDef("Doces e Gelados \uD83C\uDF67", R.drawable.ic_cat_zcoffee, 0xFFEC407A.toInt()),
    CatDef("Fruta e Vegetais \uD83E\uDD6D", R.drawable.ic_cat_zbag, 0xFF43A047.toInt()),
    CatDef("Carne \uD83C\uDF56 Peixe \uD83D\uDC1F", R.drawable.ic_cat_ztag, 0xFF6D4C41.toInt()),
    CatDef("\uD83E\uDDE5 Vestu\u00E1rio e Cal\u00E7ado", R.drawable.ic_cat_shirt, 0xFF3949AB.toInt()),
    CatDef("\uD83D\uDE96 Transport", R.drawable.ic_cat_bus, 0xFF00897B.toInt()))

/** Põe as 9 do Money Manager no início da lista de CADA perfil (cria as que faltam; «Roupa» passa a
 * «Vestuário e Calçado», com os registos). Não apaga nem renomeia mais nada; as outras ficam a seguir, pela ordem atual. */
internal fun reorderQuickEntryMM(db: SQLiteDatabase) {
    val vest = MM_QUICK_ORDER[7].nome
    val profiles = ArrayList<Long>()
    db.rawQuery("SELECT DISTINCT profile_id FROM categories", null).use { while (it.moveToNext()) profiles.add(it.getLong(0)) }
    for (p in profiles) {
        fun exists(n: String) = db.rawQuery("SELECT 1 FROM categories WHERE profile_id = ? AND nome = ?", arrayOf(p.toString(), n)).use { it.moveToFirst() }
        if (exists("Roupa") && !exists(vest)) {
            db.execSQL("UPDATE categories SET nome = ? WHERE profile_id = ? AND nome = ?", arrayOf(vest, p, "Roupa"))
            renameExpensesCategoryInProfile(db, "Roupa", vest, p)
        }
        MM_QUICK_ORDER.forEach { c ->
            if (!exists(c.nome)) db.execSQL(
                "INSERT OR IGNORE INTO categories (profile_id, nome, icon, cor, pos) VALUES (?, ?, ?, ?, 100000)",
                arrayOf(p, c.nome, c.icon, c.cor))
        }
        val all = ArrayList<String>()
        db.rawQuery("SELECT nome FROM categories WHERE profile_id = ? ORDER BY pos, id", arrayOf(p.toString())).use { while (it.moveToNext()) all.add(it.getString(0)) }
        val first = MM_QUICK_ORDER.map { it.nome }
        (first + all.filter { it !in first }).forEachIndexed { i, n ->
            db.execSQL("UPDATE categories SET pos = ? WHERE profile_id = ? AND nome = ?", arrayOf(i, p, n))
        }
    }
}
