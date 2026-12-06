package pt.graveto.calc

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * HistorySheet — o «Histórico» como FOLHA INFERIOR (07-11), já não um ecrã inteiro.
 *
 * Abre por cima da calculadora (que fica visível, escurecida); fecha com ✕, tocando
 * no fundo, arrastando a pega para baixo ou com «voltar». Mais rápido que abrir uma
 * Activity e o utilizador não perde o sítio onde estava.
 *
 * FILTROS: período (Hoje · Ontem · 7 dias · Mês · Tudo) + categoria (tocar numa
 * pílula do resumo filtra; tocar de novo limpa). O total, a lista e o «Limpar»
 * usam SEMPRE o mesmo critério (período + categoria).
 * APAGAR: deslizar um cartão para a esquerda pede CONFIRMAÇÃO antes de apagar;
 * «Limpar» confirma com a contagem exata. Nada é apagado sem confirmar.
 * RÁPIDO: mostra 60 registos de cada vez («Mostrar mais»).
 * EUR: moeda EUR → o próprio valor; outra moeda → só valor_eur GRAVADO no ato
 * (registos antigos sem taxa ficam fora do total — nunca conversão inventada).
 */

internal data class ExpenseRow(
    val id: Long, val valor: Double, val moeda: String, val categoria: String,
    val dataHora: Long, val nota: String, val valorEur: Double?,
    /** perfil ativo no momento do registo (v5); null = registo antigo = «Dia a Dia» */
    val profileId: Long? = null)

internal fun historyDateLabel(ctx: Context, ts: Long): String {
    val now = Calendar.getInstance()
    val d = Calendar.getInstance().apply { timeInMillis = ts }
    val hm = SimpleDateFormat("HH:mm", Locale("pt", "PT")).format(Date(ts))
    return when {
        now.get(Calendar.YEAR) == d.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR) -> "${ctx.t(R.string.ui_038)} $hm"
        run { now.add(Calendar.DAY_OF_YEAR, -1); now.get(Calendar.YEAR) == d.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR) } -> "${ctx.t(R.string.ui_039)} $hm"
        else -> SimpleDateFormat("dd/MM, HH:mm", Locale("pt", "PT")).format(Date(ts))
    }
}

internal enum class HistPeriod { TODAY, YESTERDAY, WEEK, MONTH, ALL }

private const val HISTORY_PAGE = 60

/** Início/fim do dia civil LOCAL com deslocamento (Calendar trata virada de dia e DST). */
private fun dayBounds(offset: Int): Pair<Long, Long> {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    c.add(Calendar.DAY_OF_YEAR, offset)
    val ini = c.timeInMillis
    c.add(Calendar.DAY_OF_YEAR, 1)
    return ini to c.timeInMillis
}

/** Intervalo [início, fim) de cada período — o MESMO na lista, no total e no apagar. */
internal fun histBounds(p: HistPeriod): Pair<Long, Long> = when (p) {
    HistPeriod.TODAY -> dayBounds(0)
    HistPeriod.YESTERDAY -> dayBounds(-1)
    HistPeriod.WEEK -> dayBounds(-6).first to dayBounds(0).second      // últimos 7 dias, hoje incluído
    HistPeriod.MONTH -> {
        val c = Calendar.getInstance()
        c.set(Calendar.DAY_OF_MONTH, 1)
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        val ini = c.timeInMillis
        c.add(Calendar.MONTH, 1)
        ini to c.timeInMillis
    }
    HistPeriod.ALL -> Long.MIN_VALUE to Long.MAX_VALUE
}

/** EUR do registo: EUR em EUR = o próprio valor; senão a taxa gravada no ato; sem taxa = null. */
internal fun histEur(r: ExpenseRow): Double? = if (r.moeda == "EUR") r.valor else r.valorEur

private fun MainActivity.periodLabel(p: HistPeriod): String = when (p) {
    HistPeriod.TODAY -> t(R.string.ui_038)
    HistPeriod.YESTERDAY -> t(R.string.ui_039)
    HistPeriod.WEEK -> t(R.string.period_week)
    HistPeriod.MONTH -> t(R.string.period_month)
    HistPeriod.ALL -> t(R.string.ui_040)
}

private fun MainActivity.periodTotalLabel(p: HistPeriod): String = when (p) {
    HistPeriod.TODAY -> t(R.string.total_today)
    HistPeriod.YESTERDAY -> t(R.string.total_yesterday)
    HistPeriod.WEEK -> t(R.string.total_week)
    HistPeriod.MONTH -> t(R.string.total_month)
    HistPeriod.ALL -> t(R.string.total_all)
}

internal fun MainActivity.showHistorySheet() {
    if (sheet != null) return
    var period = HistPeriod.TODAY
    var catFilter: String? = null
    var shown = HISTORY_PAGE

    val s = uiSheetShell(null) { closeSheet() }
    val panel = s.panel

    // Cabeçalho: ✕ · Histórico · Limpar
    val titleRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), 0, dp(6), 0)
    }
    titleRow.addView(TextView(this).apply {
        text = "✕"; textSize = 18f; setTextColor(UI_TEXT_DIM); gravity = Gravity.CENTER
        contentDescription = t(R.string.ui_009)
        addTapRipple()
        setOnClickListener { closeSheet() }
    }, LinearLayout.LayoutParams(dp(56), dp(44)))
    titleRow.addView(TextView(this).apply {
        text = t(R.string.ui_019); textSize = 17f; setTextColor(UI_TEXT)
        setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
    }, LinearLayout.LayoutParams(0, WC, 1f))
    val clearBtn = TextView(this).apply {
        text = t(R.string.ui_041).trim(); textSize = 14f; setTextColor(UI_DANGER)
        setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        addTapRipple()
    }
    titleRow.addView(clearBtn, LinearLayout.LayoutParams(dp(56), dp(44)))
    panel.addView(titleRow, LinearLayout.LayoutParams(MP, dp(48)))

    // Filtros de período (desliza se não couber) e cartão de resumo
    val chipsBox = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), dp(4), dp(12), dp(8))
    }
    panel.addView(HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(chipsBox, LinearLayout.LayoutParams(WC, WC))
    }, LinearLayout.LayoutParams(MP, WC))
    val summaryBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    panel.addView(summaryBox, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(12), 0, dp(12), dp(4)) })

    val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(20)) }
    val scroll = ScrollView(this).apply { addView(listBox, LinearLayout.LayoutParams(MP, WC)) }
    panel.addView(scroll, LinearLayout.LayoutParams(MP, 0, 1f))

    fun chip(label: String, p: HistPeriod, onPick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 14f; setTextColor(Color.WHITE)
        setPadding(dp(14), dp(7), dp(14), dp(7))
        background = uiRounded(if (period == p) UI_ACCENT else UI_SURFACE_HI, 16)
        setOnClickListener { if (period != p) { period = p; catFilter = null; shown = HISTORY_PAGE; onPick() } }
    }

    fun render(keepScroll: Boolean) {
        val keepY = scroll.scrollY
        chipsBox.removeAllViews()
        listOf(HistPeriod.TODAY, HistPeriod.YESTERDAY, HistPeriod.WEEK, HistPeriod.MONTH, HistPeriod.ALL)
            .forEachIndexed { i, p ->
                chipsBox.addView(chip(periodLabel(p), p) { render(false) },
                    LinearLayout.LayoutParams(WC, WC).apply { if (i > 0) marginStart = dp(8) })
            }
        summaryBox.removeAllViews()
        listBox.removeAllViews()

        val all = listExpenses(this)
        val bounds = histBounds(period)
        val ini = bounds.first
        val fim = bounds.second
        val inPeriod = all.filter { it.dataHora >= ini && it.dataHora < fim }
        val rows = if (catFilter == null) inPeriod else inPeriod.filter { it.categoria == catFilter }

        if (rows.isEmpty()) {
            clearBtn.visibility = View.INVISIBLE
            listBox.addView(TextView(this).apply {
                text = when {
                    all.isEmpty() -> t(R.string.ui_042)
                    catFilter != null -> t(R.string.history_none_filter)
                    period == HistPeriod.TODAY -> t(R.string.ui_043)
                    period == HistPeriod.YESTERDAY -> t(R.string.ui_044)
                    else -> t(R.string.ui_045)
                }
                textSize = 16f; setTextColor(UI_TEXT_FAINT)
                gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0)
            })
            return
        }

        // «Limpar»: apaga EXATAMENTE o que está filtrado, depois de confirmar
        val filtroNome = periodLabel(period) + (catFilter?.let { " · $it" } ?: "")
        clearBtn.visibility = View.VISIBLE
        clearBtn.setOnClickListener {
            uiConfirm(t(R.string.ui_046), t(R.string.delete_records_confirm, rows.size, filtroNome),
                t(R.string.ui_010), true) {
                deleteExpensesFiltered(this, ini, fim, catFilter)
                shown = HISTORY_PAGE
                render(false)
            }
        }

        // Cartão de resumo: total EUR do filtro + pílulas por categoria (filtram ao tocar)
        // Soma linha a linha JÁ arredondada como o export (Paulo 27-11): bate certo com o ficheiro.
        val total = sumEurLineRounded(rows.mapNotNull { histEur(it) })
        val incompletos = rows.count { histEur(it) == null }
        // ícone/cor de TODAS as categorias de TODOS os perfis (perfil ativo primeiro): um registo de
        // «Viagem» continua a mostrar o seu ícone com outro perfil ativo.
        val defs = allCategoryDefs(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = uiRounded(UI_SURFACE, 14)
        }
        card.addView(TextView(this).apply {
            text = periodTotalLabel(period) + ": " + AmountEditing.display(total) + " EUR"
            textSize = 18f; setTextColor(UI_TEXT); setTypeface(typeface, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = t(R.string.records_count, rows.size) + (catFilter?.let { " · $it" } ?: "")
            textSize = 12f; setTextColor(UI_TEXT_DIM); setPadding(0, dp(2), 0, 0)
        })
        if (incompletos > 0) card.addView(TextView(this).apply {
            text = t(R.string.incomplete_records, incompletos)
            textSize = 12f; setTextColor(0xFFFFC107.toInt()); setPadding(0, dp(4), 0, 0)
        })
        val porCat = inPeriod.groupBy { it.categoria }
            .mapValues { entry -> entry.value.mapNotNull { histEur(it) }.sum() }
            .entries.sortedByDescending { it.value }
        if (porCat.size > 1 || catFilter != null) {
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            porCat.forEachIndexed { i, entry ->
                val catNome = entry.key
                val def = defs[catNome] ?: CatDef(catNome, R.drawable.ic_cat_ztag, 0xFF9AA1AB.toInt())
                val on = catFilter == catNome
                val pill = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(5), dp(4), dp(12), dp(4))
                    background = GradientDrawable().apply {
                        setColor(UI_SHEET_BG); cornerRadius = dp(16).toFloat()
                        if (on) setStroke(dp(2), Color.WHITE)
                    }
                    addView(CatGlyphView(this@showHistorySheet).apply {
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(def.cor) }
                        icon = def.icon
                        glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.62f
                    }, LinearLayout.LayoutParams(dp(24), dp(24)))
                    addView(TextView(this@showHistorySheet).apply {
                        text = if (entry.value > 0.0) AmountEditing.display(entry.value) + " €" else catNome
                        textSize = 13f; setTextColor(Color.WHITE); setPadding(dp(6), 0, 0, 0)
                    })
                    contentDescription = catNome
                    setOnClickListener {
                        catFilter = if (catFilter == catNome) null else catNome
                        shown = HISTORY_PAGE
                        render(false)
                    }
                }
                linha.addView(pill, LinearLayout.LayoutParams(WC, WC).apply { if (i > 0) marginStart = dp(6) })
            }
            card.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(linha, LinearLayout.LayoutParams(WC, WC))
            }, LinearLayout.LayoutParams(MP, WC).apply { topMargin = dp(8) })
        }
        summaryBox.addView(card, LinearLayout.LayoutParams(MP, WC))

        // Lista (60 de cada vez)
        rows.take(shown).forEach { r ->
            val def = defs[r.categoria] ?: CatDef(r.categoria, R.drawable.ic_cat_ztag, 0xFF9AA1AB.toInt())
            listBox.addView(historyRowView(r, def) { render(true) })
        }
        if (rows.size > shown) {
            listBox.addView(uiBtn(t(R.string.history_more, rows.size - shown), UI_NEUTRAL).apply {
                setOnClickListener { shown += HISTORY_PAGE; render(true) }
            }, LinearLayout.LayoutParams(MP, dp(44)).apply { setMargins(dp(12), dp(8), dp(12), dp(8)) })
        }
        if (keepScroll) scroll.post { scroll.scrollTo(0, keepY) }
    }

    uiSheetPresent(s, uiSheetHeight(0.88f), false)
    render(false)
}

/** Cartão de um registo, com swipe nos dois sentidos:
 * - Swipe-esquerdo: revela fundo vermelho com o caixote e pede confirmação para apagar;
 * - Swipe-direito: revela fundo azul com o lápis e abre diálogo de edição rápida de nota. */
private fun MainActivity.historyRowView(r: ExpenseRow, def: CatDef, onChanged: () -> Unit): View {
    val frame = FrameLayout(this)
    val hM = dp(10)
    val vM = dp(4)

    // Fundo esquerdo: swipe para a direita (Editar Nota) - cor azul UI_ACCENT
    val behindEdit = FrameLayout(this).apply { background = uiRounded(UI_ACCENT, 14) }
    behindEdit.addView(CatGlyphView(this).apply {
        icon = R.drawable.ic_cat_pencil; glyphColor = Color.WHITE; glyphScale = 0.5f
    }, FrameLayout.LayoutParams(dp(60), MP, Gravity.START))
    frame.addView(behindEdit, FrameLayout.LayoutParams(MP, MP).apply { setMargins(hM, vM, hM, vM) })

    // Fundo direito: swipe para a esquerda (Apagar) - cor vermelha UI_DANGER
    val behindDelete = FrameLayout(this).apply { background = uiRounded(UI_DANGER, 14) }
    behindDelete.addView(CatGlyphView(this).apply {
        icon = CatGlyphs.TRASH; glyphColor = Color.WHITE; glyphScale = 0.5f
    }, FrameLayout.LayoutParams(dp(60), MP, Gravity.END))
    frame.addView(behindDelete, FrameLayout.LayoutParams(MP, MP).apply { setMargins(hM, vM, hM, vM) })

    val card = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = uiRounded(UI_SURFACE, 14)
    }
    card.addView(CatGlyphView(this).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(def.cor) }
        icon = def.icon
        glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
    }, LinearLayout.LayoutParams(dp(44), dp(44)))
    val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
    mid.addView(TextView(this).apply {
        text = r.categoria; textSize = 16f; setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD); setSingleLine()
    })
    mid.addView(TextView(this).apply {
        text = AmountEditing.display(r.valor) + " " + r.moeda; textSize = 14f
        setTextColor(0xFFB9BEC6.toInt()); setSingleLine()
    })
    if (r.nota.isNotBlank()) mid.addView(TextView(this).apply {
        text = r.nota; textSize = 12f; setTextColor(UI_TEXT_FAINT); setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(0, dp(2), 0, 0)
    })
    card.addView(mid, LinearLayout.LayoutParams(0, WC, 1f))
    val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
    right.addView(TextView(this).apply {
        text = historyDateLabel(this@historyRowView, r.dataHora); textSize = 12f
        setTextColor(0xFF9AA1AB.toInt()); setSingleLine()
    })
    // EUR: EUR em EUR já aparece ao centro (só UMA vez); sem taxa gravada: nada inventado.
    val eurText: String? = if (r.moeda != "EUR" && r.valorEur != null) AmountEditing.display(r.valorEur) + " EUR" else null
    if (eurText != null) right.addView(TextView(this).apply {
        text = eurText; textSize = 15f; setTextColor(Color.WHITE); setSingleLine()
    })
    card.addView(right, LinearLayout.LayoutParams(WC, WC))
    frame.addView(card, FrameLayout.LayoutParams(MP, WC).apply { setMargins(hM, vM, hM, vM) })

    val slop = ViewConfiguration.get(this).scaledTouchSlop
    // Segurança: só depois de deslizar ~30% do ecrã se dispara a ação (scroll não aciona).
    val limiar = resources.displayMetrics.widthPixels * 0.30f
    var startX = 0f
    var startY = 0f
    var swiping = false
    card.setOnTouchListener { v, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { startX = ev.rawX; startY = ev.rawY; swiping = false; true }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - startX
                val dy = ev.rawY - startY
                if (!swiping && abs(dx) > slop && abs(dx) > abs(dy) * 1.3f) {
                    swiping = true; v.parent.requestDisallowInterceptTouchEvent(true)
                }
                if (swiping) {
                    val maxTravel = v.width * 0.5f
                    v.translationX = dx.coerceIn(-maxTravel, maxTravel)
                    if (dx > 0) {
                        behindEdit.visibility = View.VISIBLE
                        behindDelete.visibility = View.INVISIBLE
                    } else {
                        behindEdit.visibility = View.INVISIBLE
                        behindDelete.visibility = View.VISIBLE
                    }
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (swiping) {
                    val dxUp = ev.rawX - startX
                    v.animate().translationX(0f).setDuration(140).start()    // volta SEMPRE ao sítio
                    if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        if (dxUp <= -limiar) {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            uiConfirm(t(R.string.delete_record_title),
                                t(R.string.delete_record_msg, AmountEditing.display(r.valor), r.moeda, r.categoria,
                                    historyDateLabel(this, r.dataHora)),
                                t(R.string.ui_010), true) {
                                deleteExpense(this, r.id)
                                onChanged()
                            }
                        } else if (dxUp >= limiar) {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            showRecordNoteDialog(
                                title = t(R.string.note_for, AmountEditing.display(r.valor), r.moeda),
                                initialNote = r.nota
                            ) { novaNota ->
                                updateExpenseNote(this, r.id, novaNota)
                                onChanged()
                            }
                        }
                    }
                }
                v.parent.requestDisallowInterceptTouchEvent(false)
                true
            }
            else -> true
        }
    }
    return frame
}
