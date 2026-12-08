package pt.graveto.calc

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * MarketPhrases - "Market Mode" data (phrases to show the vendor).
 *
 * No UI. Each LANGUAGE has a list of phrases (local text + meaning in Portuguese).
 * The active currency picks the language (LAK->Lao, THB->Thai, CNY->Chinese, VND->Vietnamese, rest->English).
 * Persistence: a single JSON in SharedPreferences ("market_phrases"), which also goes into the
 * JSON backup (Backup.kt, "phrases" field). While a language was never edited it uses the stock
 * phrases; once edited the saved list rules (even when empty).
 */

internal data class MarketPhrase(val local: String, val meaning: String)

internal class MarketLang(
    val key: String,            // stable key stored in the JSON
    val localeTag: String,      // para TextToSpeech
    val labelPt: String,        // "Lao", "Thai"...
    val codes: String,          // «LAK», «USD/EUR»…
    val flagCode: String        // currency used for the flag
)

internal object MarketPhrases {
    const val PREF_KEY = "market_phrases"

    val langs: List<MarketLang> = listOf(
        MarketLang("lo", "lo-LA", "Lao", "LAK", "LAK"),
        MarketLang("th", "th-TH", "Tailandês", "THB", "THB"),
        MarketLang("zh", "zh-CN", "Chinês", "CNY", "CNY"),
        MarketLang("vi", "vi-VN", "Vietnamita", "VND", "VND"),
        MarketLang("en", "en-US", "Inglês", "USD/EUR", "USD")
    )

    fun lang(key: String): MarketLang = langs.firstOrNull { it.key == key } ?: langs.last()

    /** Language associated with a currency; currencies without their own language use English. */
    fun langKeyForCurrency(code: String): String = when (code.uppercase()) {
        "LAK" -> "lo"
        "THB" -> "th"
        "CNY" -> "zh"
        "VND" -> "vi"
        else -> "en"
    }

    fun defaults(key: String): List<MarketPhrase> = when (key) {
        "lo" -> listOf(
            MarketPhrase("ລາຄາເທົ່າໃດ?", "Quanto custa isto?"),
            MarketPhrase("ຫຼຸດໄດ້ບໍ່?", "Pode fazer um desconto?"),
            MarketPhrase("ແພງຫຼາຍ.", "É muito caro."))
        "th" -> listOf(
            MarketPhrase("ราคาเท่าไหร่?", "Quanto custa isto?"),
            MarketPhrase("ลดได้ไหม?", "Pode fazer um desconto?"),
            MarketPhrase("แพงเกินไป", "É muito caro."))
        "zh" -> listOf(
            MarketPhrase("多少钱？", "Quanto custa isto?"),
            MarketPhrase("能便宜一点吗？", "Pode fazer um desconto?"),
            MarketPhrase("太贵了。", "É muito caro."))
        "vi" -> listOf(
            MarketPhrase("Cái này bao nhiêu tiền?", "Quanto custa isto?"),
            MarketPhrase("Giảm giá được không?", "Pode fazer um desconto?"),
            MarketPhrase("Đắt quá.", "É muito caro."))
        else -> listOf(
            MarketPhrase("How much is this?", "Quanto custa isto?"),
            MarketPhrase("Can you give me a discount?", "Pode fazer um desconto?"),
            MarketPhrase("That is too expensive.", "É muito caro."))
    }

    /** Saved JSON -> map of language -> phrases. Empty/invalid text -> empty map. */
    fun parse(json: String?): Map<String, List<MarketPhrase>> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(json)
            val out = LinkedHashMap<String, List<MarketPhrase>>()
            for (k in root.keys()) {
                val arr = root.optJSONArray(k) ?: continue
                val list = ArrayList<MarketPhrase>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val l = o.optString("l", "").trim()
                    if (l.isNotEmpty()) list.add(MarketPhrase(l, o.optString("p", "").trim()))
                }
                out[k] = list
            }
            out
        } catch (e: Exception) { emptyMap() }
    }

    fun serialize(map: Map<String, List<MarketPhrase>>): String {
        val root = JSONObject()
        for ((k, list) in map) {
            val arr = JSONArray()
            for (p in list) arr.put(JSONObject().put("l", p.local).put("p", p.meaning))
            root.put(k, arr)
        }
        return root.toString()
    }

    /** Frases de um idioma: as guardadas, ou as de origem se esse idioma nunca foi editado. */
    fun load(prefs: SharedPreferences, key: String): List<MarketPhrase> =
        parse(prefs.getString(PREF_KEY, null))[key] ?: defaults(key)

    fun save(prefs: SharedPreferences, key: String, list: List<MarketPhrase>) {
        val map = LinkedHashMap(parse(prefs.getString(PREF_KEY, null)))
        map[key] = list
        prefs.edit().putString(PREF_KEY, serialize(map)).apply()
    }

    /** Only what was customized (for the backup). Empty if nothing was edited. */
    fun rawForBackup(prefs: SharedPreferences): String? = prefs.getString(PREF_KEY, null)?.takeIf { it.isNotBlank() }
}
