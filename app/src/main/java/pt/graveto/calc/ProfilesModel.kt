package pt.graveto.calc

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase

/**
 * ProfilesModel — PERFIS DE CONTEXTO das categorias (08-11).
 *
 * Um perfil é um conjunto próprio de categorias (com subcategorias): «Dia a Dia», «Fim de Semana»,
 * «Viagem» (sementes, ids 1–3, não se apagam) e os que o utilizador criar (duplicar / editar /
 * apagar). O perfil ATIVO vive nas preferências («activeProfile»); a barra, a grelha «todas as
 * categorias», o editor e a janela flutuante mostram as categorias do perfil ativo. Cada despesa
 * guarda o `profile_id` do perfil usado no momento do registo (coluna nova em «expenses»).
 *
 * Esquema (base v5):
 *   profiles(id, nome, is_default)
 *   categories(id, profile_id, parent_id, nome, icon, cor, pos, UNIQUE(profile_id, nome))
 *   expenses(..., profile_id)   — NULL nos registos antigos = «Dia a Dia»
 * Implementado sobre SQLite (a app não usa Room): migração aditiva, sem apagar registos.
 */

internal const val PROFILE_DEFAULT_ID = 1L        // «Dia a Dia»
internal const val PROFILE_WEEKEND_ID = 2L        // «Fim de Semana»
internal const val PROFILE_TRAVEL_ID = 3L         // «Viagem»
internal const val PROFILE_BUILTIN_MAX_ID = 3L    // 1..3: sementes — não se apagam

internal data class CategoryProfile(val id: Long, val nome: String, val isDefault: Boolean)

// ------------------------------------------------------------ esquema / sementes

internal fun createCategoriesTable(db: SQLiteDatabase) {
    db.execSQL(
        "CREATE TABLE categories (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "profile_id INTEGER NOT NULL DEFAULT 1, " +
            "parent_id INTEGER, " +
            "nome TEXT NOT NULL, " +
            "icon INTEGER NOT NULL, " +
            "cor INTEGER NOT NULL, " +
            "pos INTEGER NOT NULL, " +
            "export_name TEXT, " +
            "UNIQUE (profile_id, nome))"
    )
}

internal fun createProfilesTable(db: SQLiteDatabase) {
    db.execSQL(
        "CREATE TABLE IF NOT EXISTS profiles (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "nome TEXT NOT NULL, " +
            "is_default INTEGER NOT NULL DEFAULT 0, " +
            "export_account TEXT)"
    )
}

/** Os 3 perfis base (INSERT OR IGNORE: nunca duplica nem sobrepõe nomes editados). */
internal fun seedBuiltinProfiles(db: SQLiteDatabase) {
    db.execSQL("INSERT OR IGNORE INTO profiles (id, nome, is_default, export_account) VALUES (1, 'Dia a Dia', 1, '')")
    db.execSQL("INSERT OR IGNORE INTO profiles (id, nome, is_default, export_account) VALUES (2, 'Fim de Semana', 0, '')")
    db.execSQL("INSERT OR IGNORE INTO profiles (id, nome, is_default, export_account) VALUES (3, 'Viagem', 0, '')")
}

/** Categorias iniciais de «Fim de Semana» e «Viagem» (só se o perfil ainda não tem nenhuma).
 * «Dia a Dia» NÃO é semeado aqui: mantém o fluxo antigo (loadCategoriesFromDb). */
internal fun seedProfileCategories(db: SQLiteDatabase) {
    val seeds = listOf(PROFILE_WEEKEND_ID to weekendCategories(), PROFILE_TRAVEL_ID to travelCategories())
    for ((pid, list) in seeds) {
        val n = db.rawQuery("SELECT COUNT(*) FROM categories WHERE profile_id = ?", arrayOf(pid.toString())).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        if (n == 0) {
            list.forEachIndexed { i, c ->
                db.execSQL(
                    "INSERT OR IGNORE INTO categories (profile_id, nome, icon, cor, pos) VALUES (?, ?, ?, ?, ?)",
                    arrayOf(pid, c.nome, c.icon, c.cor, i))
            }
        }
    }
}

/**
 * Migração v4 → v5 (ou criação a partir de bases antigas): cria «profiles», refaz «categories»
 * com id/perfil/pai (a chave deixa de ser o nome), acrescenta «expenses.profile_id» e semeia os
 * perfis. As categorias existentes passam para «Dia a Dia»; os registos antigos também.
 */
internal fun migrateToProfiles(db: SQLiteDatabase, hadCategories: Boolean) {
    createProfilesTable(db)
    if (hadCategories) db.execSQL("ALTER TABLE categories RENAME TO categories_old")
    createCategoriesTable(db)
    if (hadCategories) {
        db.execSQL("INSERT INTO categories (profile_id, nome, icon, cor, pos, export_name) " +
            "SELECT 1, nome, icon, cor, pos, '' FROM categories_old")
        db.execSQL("DROP TABLE categories_old")
    }
    db.execSQL("ALTER TABLE expenses ADD COLUMN profile_id INTEGER")
    db.execSQL("UPDATE expenses SET profile_id = 1 WHERE profile_id IS NULL")
    seedBuiltinProfiles(db)
}

// ------------------------------------------------------------ perfil ativo (prefs)

internal fun activeProfileId(ctx: Context): Long =
    ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).getLong("activeProfile", PROFILE_DEFAULT_ID)

internal fun setActiveProfileId(ctx: Context, id: Long) {
    ctx.getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().putLong("activeProfile", id).apply()
}

// ------------------------------------------------------------ operações

internal fun queryProfiles(db: SQLiteDatabase): List<CategoryProfile> {
    val out = ArrayList<CategoryProfile>()
    db.rawQuery("SELECT id, nome, is_default FROM profiles ORDER BY id", null).use {
        while (it.moveToNext()) out.add(CategoryProfile(it.getLong(0), it.getString(1), it.getInt(2) != 0))
    }
    return out
}

internal fun profileExists(db: SQLiteDatabase, id: Long): Boolean =
    db.rawQuery("SELECT COUNT(*) FROM profiles WHERE id = ?", arrayOf(id.toString())).use {
        it.moveToFirst() && it.getInt(0) > 0
    }

internal fun profileName(db: SQLiteDatabase, id: Long): String =
    db.rawQuery("SELECT nome FROM profiles WHERE id = ?", arrayOf(id.toString())).use {
        if (it.moveToFirst()) it.getString(0) else "Dia a Dia"
    }

/** Cria um perfil vazio e devolve o id. Nomes repetidos (sem maiúsculas) devem ser recusados pela UI. */
internal fun createProfile(db: SQLiteDatabase, nome: String): Long =
    db.insertOrThrow("profiles", null, ContentValues().apply { put("nome", nome); put("is_default", 0) })

internal fun renameProfile(db: SQLiteDatabase, id: Long, nome: String) {
    db.update("profiles", ContentValues().apply { put("nome", nome) }, "id = ?", arrayOf(id.toString()))
}

/** Duplica [srcId] (categorias e subcategorias incluídas) para um perfil novo chamado [nome]. */
internal fun duplicateProfile(db: SQLiteDatabase, srcId: Long, nome: String): Long {
    val newId = createProfile(db, nome)
    persistCategories(db, queryCategories(db, srcId), newId)
    return newId
}

/** Apaga um perfil PERSONALIZADO e as suas categorias. As despesas gravadas mantêm-se intactas
 * (guardam o nome da categoria e o id do perfil). Os perfis-semente (1–3) não se apagam. */
internal fun deleteProfile(db: SQLiteDatabase, id: Long): Boolean {
    if (id <= PROFILE_BUILTIN_MAX_ID) return false
    db.beginTransaction()
    try {
        db.delete("categories", "profile_id = ?", arrayOf(id.toString()))
        db.delete("profiles", "id = ?", arrayOf(id.toString()))
        db.setTransactionSuccessful()
    } finally { db.endTransaction() }
    return true
}

/** Cor/ícone de TODAS as categorias de TODOS os perfis, por nome (perfil ativo tem prioridade).
 * Serve o Histórico: um registo de «Viagem» continua a mostrar o seu ícone com outro perfil ativo. */
internal fun allCategoryDefs(ctx: Context): Map<String, CatDef> {
    val db = Expenses.get(ctx).readableDatabase
    val active = activeProfileId(ctx)
    val out = LinkedHashMap<String, CatDef>()
    db.rawQuery(
        "SELECT nome, icon, cor FROM categories ORDER BY (profile_id = ?) DESC, profile_id, pos",
        arrayOf(active.toString())).use {
        while (it.moveToNext()) {
            val nome = it.getString(0)
            if (!out.containsKey(nome)) out[nome] = CatDef(nome, remapLegacyIcon(it.getInt(1)), it.getInt(2))
        }
    }
    return out
}
