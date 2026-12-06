package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/**
 * CategoriesModel — a lista dinâmica de categorias (027, pedido Paulo 15:31:53).
 *
 * Origem única para a ActionBar, o BottomSheet de seleção e o editor.
 * Persistida em SharedPreferences («graveto», chave «categories») como JSON.
 * O defeito é EXATAMENTE a lista aprovada (12:12:09) com as cores/ícones atuais:
 * a UI aprovada fica pixel-a-pixel igual até Paulo a editar.
 */

/**
 * Categoria. [parent] = NOME da categoria principal quando é uma SUBCATEGORIA (um só nível);
 * null = principal. Os nomes são únicos dentro de cada perfil (ver ProfilesModel.kt). O parâmetro
 * extra tem valor por defeito, por isso `CatDef(nome, icon, cor)` continua a compilar e a comparar
 * igual onde não há subcategorias.
 */
internal data class CatDef(val nome: String, val icon: Int, val cor: Int, val parent: String? = null)

/** Ícones disponíveis para escolha no editor (vectors reais da app). */
internal val CAT_ICONS = intArrayOf(
    R.drawable.ic_cat_cart, R.drawable.ic_cat_food, R.drawable.ic_cat_hygiene,
    R.drawable.ic_cat_health, R.drawable.ic_cat_shirt, R.drawable.ic_cat_home,
    R.drawable.ic_cat_bus,
    // ícones das categorias de viagem (Paulo 05-11 22:08), no seletor do editor
    R.drawable.ic_cat_zplane, R.drawable.ic_cat_zbag, R.drawable.ic_cat_zcoffee,
    R.drawable.ic_cat_zdrink, R.drawable.ic_cat_zstar, R.drawable.ic_cat_zcamera,
    R.drawable.ic_cat_zreceipt, R.drawable.ic_cat_zwash, R.drawable.ic_cat_ztag,
    R.drawable.ic_cat_zticket, R.drawable.ic_cat_zplate, R.drawable.ic_cat_zexchange,
    // ícones novos (desenhados em código, chaves estáveis 9001+ — ver CatGlyphs.kt)
    CatGlyphs.CAR, CatGlyphs.SCOOTER, CatGlyphs.BOAT, CatGlyphs.FUEL,
    CatGlyphs.GIFT, CatGlyphs.PHONE, CatGlyphs.BED, CatGlyphs.BEER,
    // biblioteca expandida (08-11)
    CatGlyphs.GYM, CatGlyphs.BOOK, CatGlyphs.MUSIC, CatGlyphs.FILM,
    CatGlyphs.PILL, CatGlyphs.HEART, CatGlyphs.PAW, CatGlyphs.HAMMER,
    CatGlyphs.SCISSORS, CatGlyphs.UMBRELLA, CatGlyphs.SUN, CatGlyphs.MOUNTAIN,
    CatGlyphs.BIKE, CatGlyphs.TRAIN, CatGlyphs.CARD, CatGlyphs.WALLET,
    CatGlyphs.BRIEFCASE, CatGlyphs.LAPTOP, CatGlyphs.GAMEPAD, CatGlyphs.STORE,
    CatGlyphs.TOOTH, CatGlyphs.MARTINI, CatGlyphs.ICECREAM, CatGlyphs.WIFI,
    // temas (08-11)
    CatGlyphs.COINS, CatGlyphs.BANK, CatGlyphs.PIGGY, CatGlyphs.HOSPITAL,
    CatGlyphs.BULB, CatGlyphs.KEY, CatGlyphs.PIZZA)

/** Ícones de ferramentas excluídos do seletor. Categorias antigas do utilizador
 * não são apagadas nem filtradas só por usarem estes ícones. */

/** Tema do seletor de ícones: título (string) + ícones. TODOS os CAT_ICONS pertencem a um tema. */
internal class IconTheme(val titleRes: Int, val icons: IntArray)

internal fun iconThemes(): List<IconTheme> = listOf(
    IconTheme(R.string.theme_finance, intArrayOf(
        CatGlyphs.CARD, CatGlyphs.WALLET, R.drawable.ic_cat_zreceipt, R.drawable.ic_cat_zexchange,
        CatGlyphs.COINS, CatGlyphs.BANK, CatGlyphs.PIGGY, CatGlyphs.BRIEFCASE)),
    IconTheme(R.string.theme_transport, intArrayOf(
        R.drawable.ic_cat_bus, R.drawable.ic_cat_zplane, CatGlyphs.CAR, CatGlyphs.SCOOTER,
        CatGlyphs.BOAT, CatGlyphs.FUEL, CatGlyphs.BIKE, CatGlyphs.TRAIN)),
    IconTheme(R.string.theme_shopping, intArrayOf(
        R.drawable.ic_cat_cart, R.drawable.ic_cat_zbag, R.drawable.ic_cat_ztag, R.drawable.ic_cat_shirt,
        CatGlyphs.GIFT, CatGlyphs.STORE)),
    IconTheme(R.string.theme_food, intArrayOf(
        R.drawable.ic_cat_food, R.drawable.ic_cat_zplate, R.drawable.ic_cat_zcoffee, R.drawable.ic_cat_zdrink,
        CatGlyphs.BEER, CatGlyphs.MARTINI, CatGlyphs.ICECREAM, CatGlyphs.PIZZA)),
    IconTheme(R.string.theme_home, intArrayOf(
        R.drawable.ic_cat_home, CatGlyphs.BED, R.drawable.ic_cat_zwash, R.drawable.ic_cat_hygiene,
        CatGlyphs.BULB, CatGlyphs.KEY, CatGlyphs.HAMMER, CatGlyphs.WIFI)),
    IconTheme(R.string.theme_health, intArrayOf(
        R.drawable.ic_cat_health, CatGlyphs.PILL, CatGlyphs.TOOTH, CatGlyphs.GYM,
        CatGlyphs.HOSPITAL, CatGlyphs.HEART)),
    IconTheme(R.string.theme_leisure, intArrayOf(
        R.drawable.ic_cat_zstar, R.drawable.ic_cat_zcamera, R.drawable.ic_cat_zticket, CatGlyphs.MUSIC,
        CatGlyphs.FILM, CatGlyphs.GAMEPAD, CatGlyphs.BOOK, CatGlyphs.SUN, CatGlyphs.MOUNTAIN, CatGlyphs.UMBRELLA)),
    IconTheme(R.string.theme_other, intArrayOf(
        CatGlyphs.PAW, CatGlyphs.SCISSORS, CatGlyphs.PHONE, CatGlyphs.LAPTOP)))

/** Índice do tema que contém [icon] (se nenhum, o último: «Outros»). */
internal fun themeIndexOf(icon: Int): Int {
    val t = iconThemes()
    for (i in t.indices) if (t[i].icons.contains(icon)) return i
    return t.size - 1
}

/** Paleta Vibrant — as cores atuais da barra (defeito aprovado). */
internal val PALETTE_VIBRANT = intArrayOf(
    0xFF34C759.toInt(), 0xFFFF9F43.toInt(), 0xFF3BC8C3.toInt(),
    0xFFFF5A5A.toInt(), 0xFFFF7AB8.toInt(), 0xFFB07CFF.toInt(), 0xFF5AA9FF.toInt())

internal val PALETTE_PASTEL = intArrayOf(
    0xFFA8E6CF.toInt(), 0xFFFFD3B6.toInt(), 0xFFB5EAEA.toInt(),
    0xFFFFAAA5.toInt(), 0xFFFFC8DD.toInt(), 0xFFCDB4DB.toInt(), 0xFFA0C4FF.toInt())

internal val PALETTE_MONOCHROME = intArrayOf(
    0xFFF0F0F0.toInt(), 0xFFD6D6D6.toInt(), 0xFFBDBDBD.toInt(),
    0xFFA3A3A3.toInt(), 0xFF8A8A8A.toInt(), 0xFF707070.toInt(), 0xFF575757.toInt())

internal val PALETTES = linkedMapOf(
    "Monochrome" to PALETTE_MONOCHROME, "Pastel" to PALETTE_PASTEL, "Vibrant" to PALETTE_VIBRANT)

/** Ids de drawable compilados nas versões vc55–vc73 (type 0x7f01, verificados no
 * R.txt da fonte arquivada). Novas dependências com recursos deslocam TODOS os
 * ids compilados; os ints gravados em prefs/BD deixam de apontar para o ícone
 * certo. Este mapa repõe o MESMO drawable pelo id legado — sem ele os ícones
 * guardados caíam no fallback (ou pior: desenhavam outro ícone). */
private val LEGACY_DRAWABLE_IDS = mapOf(
    0x7f010000 to R.drawable.ic_cat_bus,  0x7f010001 to R.drawable.ic_cat_cart,
    0x7f010002 to R.drawable.ic_cat_food, 0x7f010003 to R.drawable.ic_cat_health,
    0x7f010004 to R.drawable.ic_cat_home, 0x7f010005 to R.drawable.ic_cat_hygiene,
    0x7f010006 to R.drawable.ic_cat_pencil, 0x7f010007 to R.drawable.ic_cat_plus,
    0x7f010008 to R.drawable.ic_cat_shirt, 0x7f010009 to R.drawable.ic_cat_zbag,
    0x7f01000A to R.drawable.ic_cat_zcamera, 0x7f01000B to R.drawable.ic_cat_zcoffee,
    0x7f01000C to R.drawable.ic_cat_zdrink, 0x7f01000D to R.drawable.ic_cat_zexchange,
    0x7f01000E to R.drawable.ic_cat_zgrid, 0x7f01000F to R.drawable.ic_cat_zplane,
    0x7f010010 to R.drawable.ic_cat_zplate, 0x7f010011 to R.drawable.ic_cat_zreceipt,
    0x7f010012 to R.drawable.ic_cat_zstar, 0x7f010013 to R.drawable.ic_cat_ztag,
    0x7f010014 to R.drawable.ic_cat_zticket, 0x7f010015 to R.drawable.ic_cat_zwash)

/** Ícone gravado → id de drawable ATUAL: ids válidos passam; ids legados das
 * builds vc55–vc73 são remapeados para o mesmo drawable; o resto cai no 1.º. */
internal fun remapLegacyIcon(ic: Int): Int =
    if (ic in CAT_ICONS || ic == R.drawable.ic_cat_pencil ||
        ic == R.drawable.ic_cat_plus || ic == R.drawable.ic_cat_zgrid) ic
    else LEGACY_DRAWABLE_IDS[ic] ?: CAT_ICONS[0]

internal fun defaultCategories(): MutableList<CatDef> {
    val base7 = mutableListOf(
        CatDef("Supermercado", R.drawable.ic_cat_cart, PALETTE_VIBRANT[0]),
        CatDef("Comida de Rua", R.drawable.ic_cat_food, PALETTE_VIBRANT[1]),
        CatDef("Higiene", R.drawable.ic_cat_hygiene, PALETTE_VIBRANT[2]),
        CatDef("Saúde", R.drawable.ic_cat_health, PALETTE_VIBRANT[3]),
        CatDef("Roupa", R.drawable.ic_cat_shirt, PALETTE_VIBRANT[4]),
        CatDef("Alojamento", R.drawable.ic_cat_home, PALETTE_VIBRANT[5]),
        CatDef("Transporte", R.drawable.ic_cat_bus, PALETTE_VIBRANT[6]))
    // instalação nova: as 7 aprovadas ficam na barra; as de viagem juntam-se DEPOIS
    base7.addAll(travelCategories())
    return base7
}

/** Categorias de viagem (Paulo 05-11 22:08): adicionadas ao FIM da lista —
 * NUNCA sobrepõem a ordem do utilizador na barra (INSERT OR IGNORE na migração). */
internal fun travelCategories(): List<CatDef> = listOf(
    CatDef("Restaurantes", R.drawable.ic_cat_zplate, PALETTE_VIBRANT[1]),
    CatDef("Compras", R.drawable.ic_cat_zbag, PALETTE_VIBRANT[4]),
    CatDef("Atividades", R.drawable.ic_cat_zstar, PALETTE_VIBRANT[3]),
    CatDef("Bebidas", R.drawable.ic_cat_zdrink, PALETTE_VIBRANT[2]),
    CatDef("Café", R.drawable.ic_cat_zcoffee, PALETTE_PASTEL[1]),
    CatDef("Voos", R.drawable.ic_cat_zplane, PALETTE_VIBRANT[6]),
    CatDef("Geral", R.drawable.ic_cat_ztag, PALETTE_MONOCHROME[4]),
    CatDef("Taxas e Impostos", R.drawable.ic_cat_zreceipt, PALETTE_VIBRANT[5]),
    CatDef("Turismo", R.drawable.ic_cat_zcamera, PALETTE_PASTEL[6]),
    CatDef("Entretenimento", R.drawable.ic_cat_zticket, PALETTE_PASTEL[3]),
    CatDef("Lavandaria", R.drawable.ic_cat_zwash, PALETTE_PASTEL[2]),
    CatDef("Taxas de Câmbio", R.drawable.ic_cat_zexchange, PALETTE_PASTEL[4]))

/** Categorias do perfil «Fim de Semana» (semente de 08-11): sair, beber, passear. */
internal fun weekendCategories(): List<CatDef> = listOf(
    CatDef("Restaurantes", R.drawable.ic_cat_zplate, PALETTE_VIBRANT[1]),
    CatDef("Bebidas", R.drawable.ic_cat_zdrink, PALETTE_VIBRANT[2]),
    CatDef("Café", R.drawable.ic_cat_zcoffee, PALETTE_PASTEL[1]),
    CatDef("Entretenimento", R.drawable.ic_cat_zticket, PALETTE_PASTEL[3]),
    CatDef("Atividades", R.drawable.ic_cat_zstar, PALETTE_VIBRANT[3]),
    CatDef("Compras", R.drawable.ic_cat_zbag, PALETTE_VIBRANT[4]),
    CatDef("Transporte", R.drawable.ic_cat_bus, PALETTE_VIBRANT[6]),
    CatDef("Geral", R.drawable.ic_cat_ztag, PALETTE_MONOCHROME[4]))

// ------------------------------------------------------------ hierarquia (subcategorias)

/** Arruma a lista: cada principal seguida das suas subcategorias (ordem relativa mantida).
 * Sub com pai inexistente, consigo própria ou cujo pai já é sub → promovida a principal
 * (só há UM nível). */
internal fun normalizeCats(list: List<CatDef>): MutableList<CatDef> {
    val names = HashSet<String>()
    val parentOf = HashMap<String, String?>()
    list.forEach { names.add(it.nome); parentOf[it.nome] = it.parent }
    val fixed = list.map { c ->
        val p = c.parent
        val ok = p != null && p != c.nome && names.contains(p) && parentOf[p] == null
        if (ok) c else if (p == null) c else c.copy(parent = null)
    }
    val out = ArrayList<CatDef>()
    for (c in fixed) {
        if (c.parent != null) continue
        out.add(c)
        for (k in fixed) if (k.parent == c.nome) out.add(k)
    }
    return out
}

/** Só as categorias principais (as que aparecem na barra). */
internal fun topLevelCats(list: List<CatDef>): List<CatDef> = list.filter { it.parent == null }

/** Subcategorias de [nome]. */
internal fun childrenOf(list: List<CatDef>, nome: String): List<CatDef> = list.filter { it.parent == nome }

/** Move a principal [from] para a posição [to] (entre principais), levando as suas subcategorias. */
internal fun moveTopLevel(list: List<CatDef>, from: Int, to: Int): MutableList<CatDef> {
    val groups = ArrayList<MutableList<CatDef>>()
    for (c in normalizeCats(list)) {
        if (c.parent == null) groups.add(mutableListOf(c)) else groups.lastOrNull()?.add(c)
    }
    if (from !in groups.indices || to !in groups.indices) return normalizeCats(list)
    val g = groups.removeAt(from)
    groups.add(to, g)
    val out = ArrayList<CatDef>()
    groups.forEach { out.addAll(it) }
    return out
}

/** Parser do JSON LEGADO das prefs (mantido para a migração não destrutiva). */
internal fun loadCategoriesFromPrefs(prefs: SharedPreferences): MutableList<CatDef> {
    val raw = prefs.getString("categories", null) ?: return defaultCategories()
    return try {
        val arr = JSONArray(raw)
        val out = ArrayList<CatDef>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val ic = o.optInt("icon", -1)
            out.add(CatDef(o.getString("nome"),
                remapLegacyIcon(ic),
                o.optInt("cor", PALETTE_VIBRANT[i % PALETTE_VIBRANT.size])))
        }
        if (out.isEmpty()) defaultCategories() else out
    } catch (e: Exception) { defaultCategories() }
}

internal fun MainActivity.loadCategories() {
    categories = loadCategoriesFromDb(this)
}

// ------------------------------------------------------------ persistência SQLite (Paulo 16:59:30)
// A lista de categorias passa a viver na base «graveto.db», tabela «categories»
// (nome PK, icon, cor, pos) — a MESMA base das despesas. Importação NÃO
// destrutiva das prefs legadas: a chave «categories» das prefs NUNCA é apagada.

internal fun queryCategories(db: SQLiteDatabase, profileId: Long = PROFILE_DEFAULT_ID): MutableList<CatDef> {
    val out = ArrayList<CatDef>()
    db.rawQuery(
        "SELECT c.nome, c.icon, c.cor, p.nome FROM categories c " +
            "LEFT JOIN categories p ON c.parent_id = p.id " +
            "WHERE c.profile_id = ? ORDER BY c.pos", arrayOf(profileId.toString())).use {
        while (it.moveToNext()) {
            out.add(CatDef(it.getString(0), remapLegacyIcon(it.getInt(1)), it.getInt(2),
                if (it.isNull(3)) null else it.getString(3)))
        }
    }
    return normalizeCats(out)
}

/** Reescreve as categorias DE UM PERFIL em transação (ordem = pos; subcategorias ligadas ao pai
 * por id). Os outros perfis e os registos não são tocados. */
internal fun persistCategories(db: SQLiteDatabase, cats: List<CatDef>, profileId: Long = PROFILE_DEFAULT_ID) {
    val ordered = normalizeCats(cats)
    db.beginTransaction()
    try {
        db.delete("categories", "profile_id = ?", arrayOf(profileId.toString()))
        val ids = HashMap<String, Long>()
        ordered.forEachIndexed { i, c ->
            ids[c.nome] = db.insertOrThrow("categories", null, ContentValues().apply {
                put("profile_id", profileId); put("nome", c.nome); put("icon", c.icon)
                put("cor", c.cor); put("pos", i)
            })
        }
        ordered.forEach { c ->
            val pid = c.parent?.let { ids[it] }
            val id = ids[c.nome]
            if (pid != null && id != null) {
                db.update("categories", ContentValues().apply { put("parent_id", pid) }, "id = ?", arrayOf(id.toString()))
            }
        }
        db.setTransactionSuccessful()
    } finally { db.endTransaction() }
}

/** Chamado no onUpgrade v<3: importa as prefs legadas se existirem; nunca apaga nada. */
internal fun importLegacyCategories(ctx: Context, db: SQLiteDatabase) {
    if (queryCategories(db).isNotEmpty()) return
    val prefs = ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE)
    if (!prefs.contains("categories")) return   // sem legado: o 1.º load insere o defeito
    persistCategories(db, loadCategoriesFromPrefs(prefs))
}

/** Lê as categorias da base a partir de qualquer Context (o Histórico é outra Activity). */
internal fun loadCategoriesFromDb(ctx: Context, profileId: Long = activeProfileId(ctx)): MutableList<CatDef> {
    val db = Expenses.get(ctx).writableDatabase
    var pid = profileId
    if (pid != PROFILE_DEFAULT_ID && !profileExists(db, pid)) {   // perfil apagado: volta ao «Dia a Dia»
        pid = PROFILE_DEFAULT_ID
        setActiveProfileId(ctx, pid)
    }
    var out = queryCategories(db, pid)
    if (out.isEmpty() && pid == PROFILE_DEFAULT_ID) {
        // 1.ª leitura do perfil por defeito: importa o legado das prefs ou semeia o defeito aprovado
        out = loadCategoriesFromPrefs(ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE))
        persistCategories(db, out, pid)
    }
    return out
}

/**
 * Categoria → (cor, ícone) pelo MODELO persistido — partilhado por Histórico e
 * Visão Rápida (integração do Editor, main 16:40). Se o nome já não existir no
 * modelo (categoria apagada depois de registos gravados), cai no fallback neutro
 * — os REGISTOS antigos nunca são reescritos.
 */
internal fun catDefFor(ctx: Context, nome: String): Pair<Int, Int> {
    val c = loadCategoriesFromDb(ctx).firstOrNull { it.nome == nome }
        ?: return 0xFF9AA1AB.toInt() to R.drawable.ic_cat_plus
    return c.cor to c.icon
}

internal fun MainActivity.saveCategories() {
    // Persiste na base SQLite (tabela categories) no PERFIL ATIVO; as prefs legadas ficam intactas.
    categories = normalizeCats(categories)
    persistCategories(Expenses.get(this).writableDatabase, categories, activeProfileId(this))
}

/** Aplica uma paleta a TODAS as categorias (cicla as cores) e propaga para a barra. */
internal fun MainActivity.applyPalette(palette: IntArray) {
    categories = categories.mapIndexed { i, c -> c.copy(cor = palette[i % palette.size]) }.toMutableList()
    saveCategories(); refreshActionBar()
}

/** Ícone+cor para uma categoria gravada (histórico); cinza neutro se já não existir. */
internal fun MainActivity.catDefOf(nome: String): CatDef =
    categories.firstOrNull { it.nome == nome } ?: CatDef(nome, R.drawable.ic_cat_cart, 0xFF9AA1AB.toInt())
