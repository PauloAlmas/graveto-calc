package pt.graveto.calc

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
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
 * TaxasScreen — o ecrã «Taxas».
 *
 * Lista de taxas de câmbio, histórico com gráfico e favoritos.
 */

internal fun MainActivity.renderRates() {
    ratesBox.removeAllViews()
    val status=TextView(this).apply { text=if(refreshing) t(R.string.ui_055) else t(R.string.ui_056); textSize=13f; setTextColor(0xCCFFFFFF.toInt()); gravity=Gravity.CENTER; setPadding(0,dp(8),0,dp(8)) }
    refreshLabel=status
    ratesBox.addView(status)
    fun btn(txt: String, click: () -> Unit) = TextView(this).apply {
        text = txt; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(dp(10), dp(12), dp(10), dp(12))
        background = GradientDrawable().apply { setColor(0x33FFFFFF); cornerRadius = dp(6).toFloat() }
        setOnClickListener { click() }
    }
    val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    head.addView(btn("Base: $base ▸") { pick(t(R.string.base_currency)) { base = it; saveState(); renderRates() } })
    head.addView(TextView(this).apply { text = t(R.string.updated_at, updated); textSize = 12f; setTextColor(0xCCFFFFFF.toInt()); gravity = Gravity.END },
        LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dp(8) })
    ratesBox.addView(head)
    val two = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    two.addView(btn(t(R.string.add_custom)) { customsDialog() }, LinearLayout.LayoutParams(0, WC, 1f).apply { setMargins(0, dp(8), dp(4), dp(8)) })
    two.addView(btn(t(R.string.favourites_button)) { pick(t(R.string.toggle_favourite)) { toggleFav(it); renderRates() } }, LinearLayout.LayoutParams(0, WC, 1f).apply { setMargins(dp(4), dp(8), 0, dp(8)) })
    ratesBox.addView(two)

    val pairKey="$chartCode/$base/$chartPeriod"
    val points=history[pairKey]
    val stats=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    val statValues=if(points != null) listOf(points.minOf { it.second },points.maxOf { it.second },points.map { it.second }.average()) else listOf(null,null,null)
    listOf(t(R.string.min),t(R.string.max),t(R.string.avg)).forEachIndexed { i,label ->
        stats.addView(TextView(this).apply {
            text=label+"\n"+(statValues[i]?.let { "%.4f".format(it) } ?: "-")
            textSize=11f; gravity=Gravity.CENTER
            setTextColor(listOf(0xFFFF8A78.toInt(),0xFF60B8FF.toInt(),0xFFCCCCD5.toInt())[i])
            contentDescription=t(R.string.chart_description, label, chartCode, base, chartPeriod)
        },LinearLayout.LayoutParams(0,MP,1f))
    }
    ratesBox.addView(stats,LinearLayout.LayoutParams(MP,dp(36)))
    val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    chartPlot=null
    val periods=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
    listOf("5D","1M","3M","1Y","3Y","5Y","10Y").forEach { period ->
        periods.addView(TextView(this).apply {
            text=period; textSize=12f; gravity=Gravity.CENTER; setTextColor(Color.WHITE)
            if(chartPeriod==period) background=GradientDrawable().apply { setColor(0x664AABF5); cornerRadius=dp(14).toFloat() }
            setOnClickListener { chartPeriod=period; renderRates() }
            contentDescription=t(R.string.history_period, period)
        },LinearLayout.LayoutParams(0,MP,1f))
    }
    panel.addView(periods,LinearLayout.LayoutParams(MP,dp(32)))
    if(points != null && points.size>=2) {
        val plot=HistoryChart(this,points,base)
        chartPlot=plot
        panel.addView(plot,LinearLayout.LayoutParams(MP,0,1f))
    } else {
        panel.addView(TextView(this).apply {
            text=if(pairKey in historyFailed) t(R.string.ui_063) else t(R.string.ui_064)
            textSize=13f; setTextColor(Color.WHITE); gravity=Gravity.CENTER
        },LinearLayout.LayoutParams(MP,0,1f))
        if(pairKey !in historyFailed) loadHistory(chartCode,base,chartPeriod)
    }
    ratesBox.addView(panel,LinearLayout.LayoutParams(MP,dp(175)))
    ratesBox.addView(TextView(this).apply {
        text=t(R.string.chart_source, chartCode, base)
        textSize=11f; setTextColor(0xCCFFFFFF.toInt()); setSingleLine()
    })
    ratesBox.addView(TextView(this).apply { text=t(R.string.ui_065); textSize=12f; setTextColor(0xCCFFFFFF.toInt()); setPadding(0,dp(8),0,dp(8)) })

    fun label(s: String) = TextView(this).apply { text = s; textSize = 15f; setTextColor(0xB3FFFFFF.toInt()); setPadding(0, dp(10), 0, dp(4)) }
    fun item(c: String) = TextView(this).apply {
        val x = conv(100.0, c, base)
        text = (if (c in favs) "★ " else "") + "${flag(c)}  100 $c = ${if (x == null) "?" else fmt(x)} $base"
        textSize = 18f; setTextColor(Color.WHITE); setPadding(dp(8), dp(11), dp(8), dp(11))
        setBackgroundColor(0x22FFFFFF)
        setOnClickListener { chartCode=c; renderRates(); ratesScroll.smoothScrollTo(0,0) }
        setOnLongClickListener { toggleFav(c); renderRates(); true }
    }
    fun addItem(c: String) = ratesBox.addView(item(c), LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = dp(3) })

    val all = allCodes()
    val fl = favs.filter { it in all }
    if (fl.isNotEmpty()) { ratesBox.addView(label(t(R.string.ui_061))); fl.forEach { addItem(it) } }
    ratesBox.addView(label(t(R.string.ui_062)))
    all.forEach { addItem(it) }
}

internal fun MainActivity.loadHistory(from: String, to: String, period: String) {
    val key="$from/$to/$period"
    if(!historyBusy.add(key)) return
    Thread {
        try {
            val calendar=Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            val format=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { timeZone=TimeZone.getTimeZone("UTC") }
            val end=format.format(calendar.time)
            when(period) {
                "5D" -> calendar.add(Calendar.DAY_OF_YEAR,-5)
                "1M" -> calendar.add(Calendar.MONTH,-1)
                "3M" -> calendar.add(Calendar.MONTH,-3)
                "1Y" -> calendar.add(Calendar.YEAR,-1)
                "3Y" -> calendar.add(Calendar.YEAR,-3)
                "5Y" -> calendar.add(Calendar.YEAR,-5)
                "10Y" -> calendar.add(Calendar.YEAR,-10)
            }
            val start=format.format(calendar.time)
            if(from==to) throw Exception("same currency, no market history")
            val points=run {
                val url="https://api.frankfurter.dev/v2/rates?from=$start&to=$end&base=$from&quotes=$to"
                val connection=URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout=8000; connection.readTimeout=20000
                val data=JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
                (0 until data.length()).map { i -> val o=data.getJSONObject(i); o.getString("date") to o.getDouble("rate")*100 }.sortedBy { it.first }
            }
            if(points.size<2) throw Exception("no history")
            runOnUiThread { historyBusy.remove(key); history[key]=points; if(!onConverter && "$chartCode/$base/$chartPeriod"==key) renderRates() }
        } catch(e: Exception) { runOnUiThread { historyBusy.remove(key); historyFailed.add(key); if(!onConverter && "$chartCode/$base/$chartPeriod"==key) renderRates() } }
    }.start()
}

internal fun MainActivity.toggleFav(c: String) { if (!favs.remove(c)) favs.add(c); saveState() }
