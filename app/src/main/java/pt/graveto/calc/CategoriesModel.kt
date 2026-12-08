package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray

/**
 * CategoriesModel - the dynamic category list (027, Paulo's request 15:31:53).
 *
 * Single source for the ActionBar, the selection BottomSheet and the editor.
 * Persisted in SharedPreferences ("graveto", key "categories") as JSON.
 * The default is EXACTLY the approved list (12:12:09) with the current colours/icons:
 * the approved UI stays pixel-identical until Paulo edits it.
 */

/**
 * Category. [parent] = NAME of the main category when this is a SUBCATEGORY (one level only);
 * null = main. Names are unique within each profile (see ProfilesModel.kt). The extra
 * parameter has a default value, so `CatDef(nome, icon, cor)` still compiles and compares
 * the same where there are no subcategories.
 */
internal data class CatDef(val nome: String, val icon: Int, val cor: Int, val parent: String? = null)

/** Icons available for picking in the editor (the app's real vectors). */
internal val CAT_ICONS = intArrayOf(
    R.drawable.ic_cat_cart, R.drawable.ic_cat_food, R.drawable.ic_cat_hygiene,
    R.drawable.ic_cat_health, R.drawable.ic_cat_shirt, R.drawable.ic_cat_home,
    R.drawable.ic_cat_bus,
    // icons of the travel categories (Paulo 05-11 22:08), in the editor picker
    R.drawable.ic_cat_zplane, R.drawable.ic_cat_zbag, R.drawable.ic_cat_zcoffee,
    R.drawable.ic_cat_zdrink, R.drawable.ic_cat_zstar, R.drawable.ic_cat_zcamera,
    R.drawable.ic_cat_zreceipt, R.drawable.ic_cat_zwash, R.drawable.ic_cat_ztag,
    R.drawable.ic_cat_zticket, R.drawable.ic_cat_zplate, R.drawable.ic_cat_zexchange,
    // new icons (drawn in code, stable keys 9001+ - see CatGlyphs.kt)
    CatGlyphs.CAR, CatGlyphs.SCOOTER, CatGlyphs.BOAT, CatGlyphs.FUEL,
    CatGlyphs.GIFT, CatGlyphs.PHONE, CatGlyphs.BED, CatGlyphs.BEER,
    // expanded library (08-11)
    CatGlyphs.GYM, CatGlyphs.BOOK, CatGlyphs.MUSIC, CatGlyphs.FILM,
    CatGlyphs.PILL, CatGlyphs.HEART, CatGlyphs.PAW, CatGlyphs.HAMMER,
    CatGlyphs.SCISSORS, CatGlyphs.UMBRELLA, CatGlyphs.SUN, CatGlyphs.MOUNTAIN,
    CatGlyphs.BIKE, CatGlyphs.TRAIN, CatGlyphs.CARD, CatGlyphs.WALLET,
    CatGlyphs.BRIEFCASE, CatGlyphs.LAPTOP, CatGlyphs.GAMEPAD, CatGlyphs.STORE,
    CatGlyphs.TOOTH, CatGlyphs.MARTINI, CatGlyphs.ICECREAM, CatGlyphs.WIFI,
    // themes (08-11)
    CatGlyphs.COINS, CatGlyphs.BANK, CatGlyphs.PIGGY, CatGlyphs.HOSPITAL,
    CatGlyphs.BULB, CatGlyphs.KEY, CatGlyphs.PIZZA)

/** Tool icons excluded from the picker. The user's old categories
 * are neither deleted nor filtered just for using these icons. */

/** Icon-picker theme: title (string) + icons. ALL CAT_ICONS belong to a theme. */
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

/** Index of the theme containing [icon] (if none, the last one: "Other"). */
internal fun themeIndexOf(icon: Int): Int {
    val t = iconThemes()
    for (i in t.indices) if (t[i].icons.contains(icon)) return i
    return t.size - 1
}

/** Vibrant palette - the bar current colours (approved default). */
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

/** Drawable ids compiled in versions vc55-vc73 (type 0x7f01, verified in the
 * R.txt of the archived source). New dependencies with resources shift ALL
 * compiled ids; the ints stored in prefs/DB stop pointing to the right
 * icon. This map restores the SAME drawable from the legacy id - without it the
 * saved icons fell into the fallback (or worse: drew another icon). */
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

/** Saved icon -> CURRENT drawable id: valid ids pass through; legacy ids from
 * builds vc55-vc73 are remapped to the same drawable; the rest falls to the 1st. */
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
    // fresh install: the 7 approved ones stay in the bar; the travel ones join AFTER
    base7.addAll(travelCategories())
    return base7
}

/** Travel categories (Paulo 05-11 22:08): added at the END of the list -
 * they NEVER override the user's bar order (INSERT OR IGNORE in the migration). */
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

/** Categories of the "Fim de Semana" profile (08-11 seed): going out, drinking, strolling. */
internal fun weekendCategories(): List<CatDef> = listOf(
    CatDef("Restaurantes", R.drawable.ic_cat_zplate, PALETTE_VIBRANT[1]),
    CatDef("Bebidas", R.drawable.ic_cat_zdrink, PALETTE_VIBRANT[2]),
    CatDef("Café", R.drawable.ic_cat_zcoffee, PALETTE_PASTEL[1]),
    CatDef("Entretenimento", R.drawable.ic_cat_zticket, PALETTE_PASTEL[3]),
    CatDef("Atividades", R.drawable.ic_cat_zstar, PALETTE_VIBRANT[3]),
    CatDef("Compras", R.drawable.ic_cat_zbag, PALETTE_VIBRANT[4]),
    CatDef("Transporte", R.drawable.ic_cat_bus, PALETTE_VIBRANT[6]),
    CatDef("Geral", R.drawable.ic_cat_ztag, PALETTE_MONOCHROME[4]))

// ------------------------------------------------------------ hierarchy (subcategories)

/** Tidies the list: each main category followed by its subcategories (relative order kept).
 * A sub with a missing parent, itself as parent, or whose parent is already a sub -> promoted to main
 * (there is only ONE level). */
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

/** Only the main categories (the ones shown in the bar). */
internal fun topLevelCats(list: List<CatDef>): List<CatDef> = list.filter { it.parent == null }

/** Subcategories of [nome]. */
internal fun childrenOf(list: List<CatDef>, nome: String): List<CatDef> = list.filter { it.parent == nome }

/** Moves main category [from] to position [to] (among mains), taking its subcategories along. */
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

/** Parser of the LEGACY prefs JSON (kept for the non-destructive migration). */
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

// ------------------------------------------------------------ SQLite persistence (Paulo 16:59:30)
// The category list now lives in the "graveto.db" database, "categories" table
// (nome PK, icon, cor, pos) - the SAME database as the expenses. NON-destructive
// import of the legacy prefs: the prefs "categories" key is NEVER deleted.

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

/** Rewrites the categories OF ONE PROFILE in a transaction (order = pos; subcategories linked
 * to the parent by id). The other profiles and the records are not touched. */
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

/** Called in onUpgrade v<3: imports the legacy prefs if they exist; never deletes anything. */
internal fun importLegacyCategories(ctx: Context, db: SQLiteDatabase) {
    if (queryCategories(db).isNotEmpty()) return
    val prefs = ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE)
    if (!prefs.contains("categories")) return   // no legacy: the 1st load inserts the default
    persistCategories(db, loadCategoriesFromPrefs(prefs))
}

/** Reads the categories from the database from any Context (History is another Activity). */
internal fun loadCategoriesFromDb(ctx: Context, profileId: Long = activeProfileId(ctx)): MutableList<CatDef> {
    val db = Expenses.get(ctx).writableDatabase
    var pid = profileId
    if (pid != PROFILE_DEFAULT_ID && !profileExists(db, pid)) {   // deleted profile: fall back to "Dia a Dia"
        pid = PROFILE_DEFAULT_ID
        setActiveProfileId(ctx, pid)
    }
    var out = queryCategories(db, pid)
    if (out.isEmpty() && pid == PROFILE_DEFAULT_ID) {
        // 1st read of the default profile: imports the prefs legacy or seeds the approved default
        out = loadCategoriesFromPrefs(ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE))
        persistCategories(db, out, pid)
    }
    return out
}

/**
 * Category -> (colour, icon) from the PERSISTED MODEL - shared by History and
 * Quick View (Editor integration, main 16:40). If the name no longer exists in the
 * modelo (categoria apagada depois de registos gravados), cai no fallback neutro
 * - old RECORDS are never rewritten.
 */
internal fun catDefFor(ctx: Context, nome: String): Pair<Int, Int> {
    val c = loadCategoriesFromDb(ctx).firstOrNull { it.nome == nome }
        ?: return 0xFF9AA1AB.toInt() to R.drawable.ic_cat_plus
    return c.cor to c.icon
}

internal fun MainActivity.saveCategories() {
    // Persists to the SQLite database (categories table) in the ACTIVE PROFILE; the legacy prefs stay intact.
    categories = normalizeCats(categories)
    persistCategories(Expenses.get(this).writableDatabase, categories, activeProfileId(this))
}

/** Aplica uma paleta a TODAS as categorias (cicla as cores) e propaga para a barra. */
internal fun MainActivity.applyPalette(palette: IntArray) {
    categories = categories.mapIndexed { i, c -> c.copy(cor = palette[i % palette.size]) }.toMutableList()
    saveCategories(); refreshActionBar()
}

/** Icon+colour for a saved category (history); neutral grey if it no longer exists. */
internal fun MainActivity.catDefOf(nome: String): CatDef =
    categories.firstOrNull { it.nome == nome } ?: CatDef(nome, R.drawable.ic_cat_cart, 0xFF9AA1AB.toInt())
