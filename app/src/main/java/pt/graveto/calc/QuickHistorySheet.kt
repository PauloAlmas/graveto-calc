package pt.graveto.calc

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * QuickHistorySheet - "Quick View" (swipe UP on a currency).
 *
 * Standardized sheet (Ui.kt): handle, row with the first 4 categories (quick filter -
 * tapping filters the list by that category, tapping again removes the filter; non-
 * destructive), the last 5 REAL records from the database ("amount currency - pill with the
 * category in the category colour") and "Open full history >", which opens the
 * History sheet (no longer a full screen).
 */

internal fun MainActivity.showQuickHistory() {
    if (sheet != null) return
    val s = uiSheetShell(t(R.string.ui_026)) { closeSheet() }
    val panel = s.panel
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(2), dp(16), dp(16))
    }

    var filtro: String? = null
    val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val chipsCats = topLevelCats(categories).take(4)   // first 4 TOP-LEVEL of the active profile - follows edits/reordering
    val defsAll = allCategoryDefs(this)
    val iconViews = HashMap<String, CatGlyphView>()

    fun renderLista() {
        listBox.removeAllViews()
        val rows = listExpenses(this).let { l -> if (filtro == null) l else l.filter { it.categoria == filtro } }.take(5)
        if (rows.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = t(R.string.ui_045); textSize = 14f; setTextColor(UI_TEXT_FAINT)
                setPadding(0, dp(10), 0, dp(10))
            })
            return
        }
        rows.forEach { r ->
            val cor = defsAll[r.categoria]?.cor ?: 0xFF9AA1AB.toInt()
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            line.addView(TextView(this).apply {
                text = fmt(r.valor) + " " + r.moeda; textSize = 15f; setTextColor(Color.WHITE); setSingleLine()
            })
            line.addView(TextView(this).apply {
                text = "  -  "; textSize = 15f; setTextColor(0xFF9AA1AB.toInt())
            })
            line.addView(TextView(this).apply {
                text = r.categoria; textSize = 13f; setTextColor(0xFF1B1E24.toInt())
                setTypeface(typeface, Typeface.BOLD); setSingleLine()
                background = uiRounded(cor, 14)
                setPadding(dp(10), dp(3), dp(10), dp(3))
            })
            listBox.addView(line)
        }
    }

    // Row of the 4 icons (quick filter - tap toggles; white ring = active)
    val iconRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    chipsCats.forEach { cat ->
        val cell = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val iv = CatGlyphView(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cat.cor) }
            icon = cat.icon
            glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
            contentDescription = cat.nome
            setOnClickListener {
                filtro = if (filtro == cat.nome) null else cat.nome
                iconViews.forEach { (n, v) ->
                    (v.background as GradientDrawable).setStroke(if (n == filtro) dp(2) else 0, Color.WHITE)
                }
                renderLista()
            }
        }
        iconViews[cat.nome] = iv
        cell.addView(iv, LinearLayout.LayoutParams(dp(52), dp(52)))
        iconRow.addView(cell, LinearLayout.LayoutParams(0, WC, 1f))
    }
    body.addView(iconRow, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = dp(12) })
    body.addView(listBox, LinearLayout.LayoutParams(MP, WC))

    // "Open full history >" -> opens the History sheet
    body.addView(TextView(this).apply {
        text = t(R.string.ui_076); textSize = 14f; setTextColor(UI_ACCENT)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(2))
        setOnClickListener { closeSheet(); showHistorySheet() }
    }, LinearLayout.LayoutParams(MP, WC))

    panel.addView(body, LinearLayout.LayoutParams(MP, WC))
    uiSheetPresent(s, WC, false)
    renderLista()
}
