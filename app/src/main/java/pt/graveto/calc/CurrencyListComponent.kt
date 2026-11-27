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
 * CurrencyListComponent — a lista de moedas do topo.
 *
 * Constrói e atualiza as linhas de moedas (bandeira, nome, valor), a linha
 * selecionada (gradiente + aro pulsante) e as conversões/formatação de valores.
 */

// ------------------------------------------------------------ moedas
internal fun MainActivity.rateOf(c: String): Double? =
    perEur[c] ?: customs.firstOrNull { it.sym == c }?.let { cu -> perEur[cu.base]?.times(cu.rate) }

internal fun MainActivity.conv(v: Double, from: String, to: String): Double? {
    val a = rateOf(from) ?: return null
    val b = rateOf(to) ?: return null
    if (a == 0.0) return null
    return v / a * b
}

internal fun MainActivity.allCodes(): List<String> = (perEur.keys + customs.map { it.sym }).toSortedSet().toList()

internal fun MainActivity.name(c: String): String {
    customs.firstOrNull { it.sym == c }?.let { return it.name }
    return try { Currency.getInstance(c).getDisplayName(resources.configuration.locales[0]) } catch (e: Exception) { c }
}

internal fun MainActivity.flag(c: String): String {
    if (c == "EUR") return "\uD83C\uDDEA\uD83C\uDDFA"
    if (c.length != 3 || c.startsWith("X") || customs.any { it.sym == c }) return "\uD83E\uDE99"
    val a = 0x1F1E6 + (c[0] - 'A'); val b = 0x1F1E6 + (c[1] - 'A')
    return String(Character.toChars(a)) + String(Character.toChars(b))
}

internal fun MainActivity.fmt(v: Double): String = AmountEditing.display(v)

internal fun MainActivity.fmtRaw(v: Double): String = AmountEditing.raw(v)

/** AUTO-SHRINK (Paulo 17:10:54/56, crítico): o valor NUNCA sai pela margem
 * direita — o tamanho do texto desce até caber na largura disponível da célula
 * (mín. 12sp; reticências como rede de segurança nas linhas não editáveis).
 * Só muda o TAMANHO VISUAL: o valor numérico e a precisão ficam intactos.
 * Aplica-se também ao editor da linha selecionada (caret/lupa acompanham o
 * Layout do próprio editor, por isso ajustam-se ao novo tamanho). */
/** Matemática do auto-shrink, isolada para teste unitário exato (px reais):
 * se o texto medido à base não couber na largura disponível, reduz em
 * proporção até ao mínimo. Nunca toca no valor numérico — só no tamanho. */
internal fun shrinkTextSize(baseSp: Float, availPx: Float, measuredPx: Float, minSp: Float = 12f): Float =
    if (availPx > 0f && measuredPx > availPx) (baseSp * availPx / measuredPx).coerceAtLeast(minSp) else baseSp

private fun MainActivity.fitValueText(tv: TextView, baseSp: Float = amountSp(), minSp: Float = 12f) {
    fun apply() {
        val avail = tv.width - tv.paddingLeft - tv.paddingRight
        if (avail <= 0) return
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, baseSp)
        val w = tv.paint.measureText(tv.text.toString())
        val fitted = shrinkTextSize(baseSp, avail.toFloat(), w, minSp)
        if (fitted != baseSp) tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fitted)
    }
    if (tv.width > 0) apply() else tv.post { apply() }
}

internal fun MainActivity.refreshAmounts() {
    val value = currentValue() ?: 0.0
    titleViews.getOrNull(sel)?.text = if(LiveExpression.isCalculation(expr)) "${selected[sel]} ${fmt(value)}" else "${selected[sel]} ${name(selected[sel])}"
    amountViews.forEachIndexed { i, view ->
        if(i != sel) {
            // CORREÇÃO (bug display 059): sem taxa NUNCA mostrar 0,00 (enganador)
            // — mostra «—» (glifo escolhido: decisão minha a validar). O valor
            // gravado continua valor_eur=NULL; só muda a APRESENTAÇÃO.
            view.text = conv(value, selected[sel], selected[i])?.let { fmt(it) } ?: "—"
            fitValueText(view)
        }
    }
    (activeEditor as? TextView)?.let { fitValueText(it) }
}

internal fun MainActivity.select(i: Int) {
    if (i == sel) return
    val v = currentValue() ?: 0.0
    val nv = conv(v, selected[sel], selected[i])
    // Sem taxa E com valor digitado: NÃO troca de linha — o número nunca zera nem
    // muda de moeda em silêncio (27-11). Com valor 0/vazio a troca é livre.
    if (nv == null && v != 0.0) { toast(t(R.string.ui_080)); return }
    sel = i
    retainedValue = nv ?: 0.0
    expr = if (v == 0.0) "" else AmountEditing.editDisplay(nv ?: 0.0)
    renderConverter(); saveState()
}

/** Toque numa linha: o 1.º seleciona-a; um 2.º toque (≤ 320 ms) na MESMA linha abre a
 * folha «Guardar rápido» (valor + nota + todas as categorias). Toques no número
 * (editor) não passam por aqui: o duplo toque no número continua a selecionar tudo. */
internal fun MainActivity.rowTap(i: Int) {
    val now = android.os.SystemClock.uptimeMillis()
    val dbl = i == lastRowTapIdx && now - lastRowTapAt < 320
    lastRowTapIdx = i
    lastRowTapAt = if (dbl) 0L else now
    if (dbl) openSheet() else select(i)
}

internal fun MainActivity.renderConverter() {
    pulse?.cancel(); pulse = null; selRowBg = null
    rowsBox.removeAllViews(); rowViews.clear(); amountViews.clear(); titleViews.clear(); activeEditor = null; placeholderView = null
    val v = currentValue() ?: 0.0
    val n = selected.size
    // ---- Drag & drop de moedas (Paulo 17:06:24): LONG PRESS na zona da
    // BANDEIRA/NOME levanta a linha (elevation); arrastar na vertical reordena;
    // ao largar, a ordem é persistida na BASE (kv.sel) e a lista re-renderiza.
    // O valor/número (editor+lupa) e o toque-select ficam intactos.
    var dragIdx = -1; var dragTarget = -1; var dragRawY0 = 0f; var rowH = 0
    for (i in 0 until n) {
        val c = selected[i]
        val t = if (n > 1) i / (n - 1f) else 0f
        fun lerp(a: Int, b: Int) = (a + (b - a) * t).toInt()
        val bg = if (i == sel) 0xFF22254A.toInt()
        else Color.rgb(lerp(0x45, 0x9A), lerp(0x40, 0x7B), lerp(0x6F, 0x93))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            if (i == sel) {
                val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xFF0D2B66.toInt(), 0xFF3A6EF0.toInt()))
                g.cornerRadius = dp(6).toFloat()
                g.setStroke(dp(2), Color.argb(255, 0x5A, 0xA9, 0xFF))
                background = g
                selRowBg = g
            } else setBackgroundColor(bg)
            setOnClickListener { rowTap(i) }
            // Swipe Up/Down na célula (Paulo 15:51:13 + 17:54:22): UP abre a Visão
            // Rápida REAL; DOWN (07-11, substitui o «Fixar Moeda» que não fazia nada)
            // repõe o valor do ÚLTIMO registo — «repetir último» (TravelMode.kt).
            // Não dispara durante drag de reordenação (dragIdx>=0) nem interfere
            // com toque (select), editor, lupa ou gestos horizontais.
            var gDownX = 0f; var gDownY = 0f; var gDownT = 0L; var gFling = false
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> { gDownX = ev.rawX; gDownY = ev.rawY; gDownT = ev.eventTime; gFling = false; false }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        if (!gFling) {
                            val gdx = ev.rawX - gDownX; val gdy = ev.rawY - gDownY
                            if (dragIdx < 0 && kotlin.math.abs(gdy) > dp(48) && kotlin.math.abs(gdy) > kotlin.math.abs(gdx) * 1.5f && ev.eventTime - gDownT < 400) {
                                gFling = true
                                if (gdy < 0) showQuickHistory() else repeatLastExpense()
                            }
                        }
                        gFling
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { val c = gFling; gFling = false; c }
                    else -> false
                }
            }
        }
        val flagView = TextView(this).apply { text = flag(c); textSize = if (travelMode) 40f else 32f }
        row.addView(flagView)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rowTitle = TextView(this).apply {
            text = if(i == sel && LiveExpression.isCalculation(expr)) "$c ${fmt(v)}" else "$c ${name(c)}"
            textSize = if (travelMode) 15f else 13f; setTextColor(0xB3FFFFFF.toInt()); setSingleLine()
        }
        titleViews.add(rowTitle); col.addView(rowTitle)
        // Zona de arrasto: bandeira + nome (nunca o valor — preserva editor/lupa/select).
        // Tocar na bandeira/nome também seleciona (e conta para o duplo toque).
        for (grip in listOf(flagView, rowTitle)) grip.setOnClickListener { rowTap(i) }
        // Arrastar = reordenar (long press na bandeira/nome). Em modo viagem (2 linhas) troca a
        // ordem e a identidade país/nossa acompanha (travelHomeIdx); a ordem é persistida.
        for (grip in listOf(flagView, rowTitle)) {
            grip.setOnLongClickListener {
                if (dragIdx < 0) {
                    dragIdx = i; dragTarget = i; rowH = row.height
                    row.elevation = dp(8).toFloat()   // a linha «levanta» (Paulo 17:06:24)
                    if (haptic) it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    true
                } else false
            }
            grip.setOnTouchListener { gv, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { dragRawY0 = ev.rawY; false }  // não consome: long press/toque seguem normais
                    MotionEvent.ACTION_MOVE -> if (dragIdx >= 0) {
                        row.parent.requestDisallowInterceptTouchEvent(true)   // o scroll não rouba o arrasto
                        val dy = ev.rawY - dragRawY0
                        row.translationY = dy
                        if (rowH > 0) {
                            dragTarget = (dragIdx + Math.round(dy / rowH)).coerceIn(0, selected.size - 1)
                            rowViews.forEachIndexed { j, rv ->
                                if (rv != row) rv.translationY = when {
                                    dragTarget > dragIdx && j in (dragIdx + 1)..dragTarget -> -rowH.toFloat()
                                    dragTarget < dragIdx && j in dragTarget until dragIdx -> rowH.toFloat()
                                    else -> 0f
                                }
                            }
                        }
                        true
                    } else false
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (dragIdx >= 0) {
                            row.parent.requestDisallowInterceptTouchEvent(false)
                            val from = dragIdx; val to = dragTarget
                            dragIdx = -1; dragTarget = -1
                            if (ev.actionMasked == MotionEvent.ACTION_UP && to in selected.indices && to != from) {
                                val selCode = selected[sel]              // a MOEDA selecionada mantém-se (identidade, não índice)
                                val moved = selected.removeAt(from)
                                selected.add(to, moved)
                                if (travelMode && selected.size == 2) travelHomeIdx = 1 - travelHomeIdx
                                sel = selected.indexOf(selCode).coerceAtLeast(0)
                                saveState()                              // persiste ordem na BASE (kv.sel) + espelho legado
                            }
                            renderConverter()                            // lista atualiza imediatamente
                            true
                        } else false
                    }
                    else -> dragIdx >= 0
                }
            }
        }
        val value: TextView = if(i == sel) CalcAmountEditor(this).apply {
            textSize = amountSp(); setTextColor(Color.WHITE); setSingleLine()
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = null; setPadding(0,0,0,0)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            showSoftInputOnFocus = false
            isCursorVisible = false; isFocusableInTouchMode = true
            setSelectAllOnFocus(false)
            if(android.os.Build.VERSION.SDK_INT >= 29) textCursorDrawable = GradientDrawable().apply {
                setColor(Color.WHITE); setSize(dp(2),dp(amountSp().toInt()))
            }
            setText(expr.replace('.', ',')); setSelection(if(savedCursor>=0) savedCursor.coerceIn(0,text.length) else text.length)
            savedCursor=-1
            addTextChangedListener(object: TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(e: Editable?) {
                    if(!updatingEditor) { retainedValue = null; expr = e.toString().replace(',','.'); refreshAmounts(); saveState(); pausePulseAtMax() }
                    placeholderView?.visibility = if (e.isNullOrBlank()) android.view.View.VISIBLE else android.view.View.GONE
                    fitValueText(this@apply)   // a linha selecionada também faz auto-shrink (Paulo 17:10:54)
                }
            })
            activeEditor = this
        } else TextView(this).apply {
            textSize = amountSp(); setTextColor(Color.WHITE); setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END   // rede de segurança ao shrink
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            text = conv(v, selected[sel], c)?.let { fmt(it) } ?: "—"   // sem taxa: «—», nunca 0,00 (bug display 059)
            setOnClickListener { rowTap(i) }
            post { fitValueText(this) }
        }
        amountViews.add(value)
        if (i == sel) {
            val ph = TextView(this).apply {
                text = t(R.string.ui_034); textSize = 14f
                setTextColor(0x80B8CCDD.toInt()); setSingleLine()
                visibility = if (expr.isBlank()) android.view.View.VISIBLE else android.view.View.GONE
                setOnClickListener { select(i) }
            }
            placeholderView = ph
            val fl = android.widget.FrameLayout(this).apply {
                addView(value)
                addView(ph, android.widget.FrameLayout.LayoutParams(WC, WC, Gravity.CENTER_VERTICAL))
            }
            col.addView(fl)
        } else col.addView(value)
        row.addView(col, LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dp(14) })
        rowsBox.addView(row, LinearLayout.LayoutParams(MP, 0, 1f))
        rowViews.add(row)
    }
    activeEditor?.requestFocus()
    if (selRowBg != null && pulse == null && pulseResume == null) startPulse()
}
