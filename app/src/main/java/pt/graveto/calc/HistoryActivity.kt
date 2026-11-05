package pt.graveto.calc

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * HistoryActivity — «Registos Recentes» (referência exata de Paulo, 15:45:21).
 *
 * ACTIVITY própria (pedido explícito: «Cria uma nova Activity/Fragment»),
 * aberta pelo item «Histórico» do menu «Mais» e por «More Transactions» da
 * Visão Rápida. Voltar: seta «‹» na TopBar ou botão/gesto de sistema (finish).
 * TopBar azul #3A91E1 (amostrada da referência), seta 24dp + título + botão
 * «Limpar <filtro>» dinâmico com apagar limitado ao filtro ativo (05-11 21:35/21:36)
 * à direita COM diálogo de confirmação. Cartões escuros #322D33: ícone
 * circular da categoria; nome + valor original ao centro; data + EUR à direita.
 * Swipe esquerdo revela fundo vermelho + caixote; SOLTAR após deslize > 50% do ecrã
 * apaga o registo da base; abaixo do limiar o cartão volta ao sítio.
 * EUR: moeda EUR → o próprio valor; outra moeda → só valor_eur GRAVADO no ato
 * (registos antigos sem taxa ficam sem linha EUR — nunca conversão inventada).
 */

private const val HMP = ViewGroup.LayoutParams.MATCH_PARENT
private const val HWC = ViewGroup.LayoutParams.WRAP_CONTENT

internal data class ExpenseRow(
    val id: Long, val valor: Double, val moeda: String, val categoria: String,
    val dataHora: Long, val nota: String, val valorEur: Double?)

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

class HistoryActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) { super.attachBaseContext(languageContext(base)) }


    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private lateinit var listBox: LinearLayout
    private lateinit var chipsBox: LinearLayout
    private lateinit var resumoBox: LinearLayout

    // Resumo Diário (Paulo 18:02:29): chips Hoje(padrão)/Ontem/Tudo + cartão de
    // totais. Filtro é ESTADO do ecrã — apagar um registo recalcula sem o perder.
    private enum class FiltroDia { HOJE, ONTEM, TUDO }
    private var filtro = FiltroDia.HOJE
    private lateinit var clearBtn: TextView

    /** Início/fim do dia civil LOCAL (Calendar trata virada de dia e DST). */
    private fun boundsDia(offset: Int): Pair<Long, Long> {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        c.add(Calendar.DAY_OF_YEAR, offset)
        val ini = c.timeInMillis
        c.add(Calendar.DAY_OF_YEAR, 1)
        return ini to c.timeInMillis
    }

    /** EUR do registo: EUR em EUR = o próprio valor; senão a taxa gravada no
     * ato; sem taxa = null (NUNCA converter ao câmbio atual — main 18:02). */
    private fun eurDe(r: ExpenseRow): Double? =
        if (r.moeda == "EUR") r.valor else r.valorEur

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF262128.toInt())
            fitsSystemWindows = true
        }
        // Edge-to-edge/cutout (Paulo 06-11: topo esquerdo AINDA cortado): garante
        // inset real da barra de status + cantos do ecrã por cima do paddingStart
        // 16dp da TopBar — sem depender só de fitsSystemWindows.
        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, 0)
            insets
        }
        // TopBar azul — REGRAS EXATAS de Paulo (05-11-2026 21:36:19, que
        // SUBSTITUEM a centragem horizontal anterior): paddingStart 16dp na
        // barra inteira; seta ← padrão 24dp; título depois da seta com gap
        // 16dp; os três centrados na vertical; botão Limpar a 16dp da borda
        // direita. O texto do botão é DINÂMICO (pedido 21:35): «Limpar
        // Hoje/Ontem/Tudo» consoante o filtro ativo. Lista/filtros intactos.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL          // os 3 na mesma linha vertical
            setBackgroundColor(0xFF3A91E1.toInt())
            setPadding(dp(16), 0, 0, 0)                // regra 1: paddingStart exato 16dp
        }
        top.addView(BackArrow(this).apply { setOnClickListener { finish() } },
            LinearLayout.LayoutParams(dp(24), dp(24)))  // regra 2: seta ← padrão 24dp
        top.addView(TextView(this).apply {
            text = t(R.string.ui_037); textSize = 18f; setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD); setSingleLine()
        }, LinearLayout.LayoutParams(HWC, HWC).apply { marginStart = dp(16) })   // gap 16dp após a seta
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))             // empurra o Limpar p/ a direita
        clearBtn = TextView(this).apply {
            textSize = 15f; setTextColor(Color.WHITE); setSingleLine()
            setPadding(dp(8), dp(10), 0, dp(10))       // alvo de toque sem mexer na margem exata
            setOnClickListener { confirmClearFiltered() }
        }
        top.addView(clearBtn, LinearLayout.LayoutParams(HWC, HWC).apply { marginEnd = dp(16) })  // regra 3
        root.addView(top, LinearLayout.LayoutParams(HMP, dp(56)))

        chipsBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), dp(8), dp(10), 0) }
        root.addView(chipsBox, LinearLayout.LayoutParams(HMP, HWC))
        resumoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(resumoBox, LinearLayout.LayoutParams(HMP, HWC))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(20)) }
        root.addView(ScrollView(this).apply { addView(listBox, LinearLayout.LayoutParams(HMP, HWC)) },
            LinearLayout.LayoutParams(HMP, 0, 1f))
        setContentView(root)
        renderRows()
    }

    override fun onResume() {
        super.onResume()
        if (::listBox.isInitialized) renderRows()   // recarrega a consulta sempre que o ecrã volta a aparecer
    }

    private fun chip(rotulo: String, f: FiltroDia): TextView = TextView(this).apply {
        text = rotulo; textSize = 14f; setTextColor(Color.WHITE)
        setPadding(dp(16), dp(7), dp(16), dp(7))
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(if (filtro == f) 0xFF3A91E1.toInt() else 0xFF3A343C.toInt())
        }
        setOnClickListener { if (filtro != f) { filtro = f; renderRows() } }
    }

    private fun renderRows() {
        chipsBox.removeAllViews()
        listOf(t(R.string.ui_038) to FiltroDia.HOJE, t(R.string.ui_039) to FiltroDia.ONTEM, t(R.string.ui_040) to FiltroDia.TUDO)
            .forEachIndexed { i, (rotulo, f) ->
                chipsBox.addView(chip(rotulo, f), LinearLayout.LayoutParams(HWC, HWC).apply {
                    if (i > 0) marginStart = dp(8)
                })
            }
        listBox.removeAllViews()
        resumoBox.removeAllViews()
        clearBtn.text = t(R.string.ui_041) + rotuloFiltro()   // texto dinâmico (05-11 21:35)
        val todas = listExpenses(this)
        val (ini, fim) = boundsFiltro()              // MESMO critério na lista, no X e no apagar
        val rows = todas.filter { it.dataHora >= ini && it.dataHora < fim }
        if (rows.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = when {
                    todas.isEmpty() -> t(R.string.ui_042)
                    filtro == FiltroDia.HOJE -> t(R.string.ui_043)
                    else -> t(R.string.ui_044)
                }
                textSize = 16f; setTextColor(0x99FFFFFF.toInt())
                gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0)
            })
            return
        }
        resumoBox.addView(cartaoResumo(rows), LinearLayout.LayoutParams(HMP, HWC).apply {
            setMargins(dp(10), dp(4), dp(10), dp(4))
        })
        rows.forEach { r -> listBox.addView(historyRow(r)) }
    }

    /** Cartão de resumo: total EUR do filtro + pílulas por categoria (ícone+total). */
    private fun cartaoResumo(rows: List<ExpenseRow>): View {
        val total = rows.mapNotNull { eurDe(it) }.sum()
        val incompletos = rows.count { eurDe(it) == null }
        val rotulo = when (filtro) {
            FiltroDia.HOJE -> t(R.string.total_today); FiltroDia.ONTEM -> t(R.string.total_yesterday); FiltroDia.TUDO -> t(R.string.total_all)
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(0xFF322D33.toInt()); cornerRadius = dp(12).toFloat() }
        }
        card.addView(TextView(this).apply {
            text = "$rotulo: ${AmountEditing.display(total)} EUR"
            textSize = 18f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        if (incompletos > 0) card.addView(TextView(this).apply {
            text = t(R.string.incomplete_records, incompletos)
            textSize = 12f; setTextColor(0xFFFFC107.toInt()); setPadding(0, dp(4), 0, 0)
        })
        // pílulas por categoria com gastos no período (maiores totais primeiro)
        val porCat = rows.groupBy { it.categoria }
            .mapValues { (_, rs) -> rs.mapNotNull { eurDe(it) }.sum() }
            .filterValues { it > 0.0 }
            .entries.sortedByDescending { it.value }
        if (porCat.isNotEmpty()) {
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            porCat.forEachIndexed { i, (cat, soma) ->
                val (cor, icon) = catDefFor(this, cat)
                linha.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(4), dp(10), dp(4))
                    background = GradientDrawable().apply { setColor(0xFF262128.toInt()); cornerRadius = dp(14).toFloat() }
                    addView(ImageView(this@HistoryActivity).apply {
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cor) }
                        setImageResource(icon); scaleType = ImageView.ScaleType.FIT_CENTER
                        val p = dp(4); setPadding(p, p, p, p)
                    }, LinearLayout.LayoutParams(dp(20), dp(20)))
                    addView(TextView(this@HistoryActivity).apply {
                        text = "${AmountEditing.display(soma)} €"; textSize = 13f; setTextColor(Color.WHITE)
                        setPadding(dp(6), 0, 0, 0)
                    })
                }, LinearLayout.LayoutParams(HWC, HWC).apply { if (i > 0) marginStart = dp(6) })
            }
            card.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(linha, LinearLayout.LayoutParams(HWC, HWC))
            }, LinearLayout.LayoutParams(HMP, HWC).apply { topMargin = dp(8) })
        }
        return card
    }

    private fun rotuloFiltro(): String = when (filtro) {
        FiltroDia.HOJE -> t(R.string.ui_038); FiltroDia.ONTEM -> t(R.string.ui_039); FiltroDia.TUDO -> t(R.string.ui_040)
    }

    private fun boundsFiltro(): Pair<Long, Long> = when (filtro) {
        FiltroDia.HOJE -> boundsDia(0)
        FiltroDia.ONTEM -> boundsDia(-1)
        FiltroDia.TUDO -> Long.MIN_VALUE to Long.MAX_VALUE
    }

    /** Limpeza SEGURA (Paulo 05-11-2026 21:35:14): apaga SÓ os registos do
     * filtro ativo (mesmo critério da lista), após AlertDialog ESCURO centrado
     * com título/texto/botões EXATOS do pedido — Cancelar cinza, Apagar
     * vermelho; efeito só na confirmação. */
    private fun confirmClearFiltered() {
        val (ini, fim) = boundsFiltro()
        val alvo = listExpenses(this).filter { it.dataHora >= ini && it.dataHora < fim }
        val dlg = AlertDialog.Builder(this)
            .setTitle(t(R.string.ui_046))
            .setMessage(t(R.string.delete_records_confirm, alvo.size, rotuloFiltro()))
            .setNegativeButton(t(R.string.ui_006), null)
            .setPositiveButton(t(R.string.ui_010)) { _, _ ->
                if (filtro == FiltroDia.TUDO) deleteAllExpenses(this)
                else deleteExpensesInRange(this, ini, fim)
                renderRows()
            }.show()
        dlg.window?.setBackgroundDrawable(GradientDrawable().apply {
            setColor(0xFF262128.toInt()); cornerRadius = dp(16).toFloat()   // diálogo escuro
        })
        fun pinta(v: View) {
            if (v is TextView) when (v.text) {
                t(R.string.ui_046) -> v.setTextColor(Color.WHITE)
                else -> if (v.text.startsWith("Tens a certeza")) v.setTextColor(0xFFE6E1E5.toInt())
            }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) pinta(v.getChildAt(i))
        }
        dlg.window?.decorView?.let { pinta(it) }
        dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(0xFF9E9E9E.toInt())  // Cancelar cinza
        dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(0xFFFF3B30.toInt())  // Apagar vermelho
    }

    /** Cartão com swipe-esquerdo: revela vermelho+caixote; SOLTAR após 50% do ecrã apaga. */
    private fun historyRow(r: ExpenseRow): View {
        val frame = FrameLayout(this)
        val hM = dp(10); val vM = dp(4)
        val behind = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(0xFFFF3B30.toInt()); cornerRadius = dp(12).toFloat() }
        }
        behind.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_delete); setPadding(dp(20), 0, dp(20), 0)
        }, FrameLayout.LayoutParams(HWC, HMP, Gravity.END or Gravity.CENTER_VERTICAL))
        frame.addView(behind, FrameLayout.LayoutParams(HMP, HMP).apply { setMargins(hM, vM, hM, vM) })

        val (cor, icon) = catDefFor(this, r.categoria)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(0xFF322D33.toInt()); cornerRadius = dp(12).toFloat() }
        }
        card.addView(ImageView(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cor) }
            setImageResource(icon); scaleType = ImageView.ScaleType.FIT_CENTER
            val p = dp(9); setPadding(p, p, p, p)
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
        mid.addView(TextView(this).apply {
            text = r.categoria; textSize = 16f; setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD); setSingleLine()
        })
        mid.addView(TextView(this).apply {
            text = "${AmountEditing.display(r.valor)} ${r.moeda}"; textSize = 14f; setTextColor(0xFFB9BEC6.toInt()); setSingleLine()
        })
        card.addView(mid, LinearLayout.LayoutParams(0, HWC, 1f))
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        right.addView(TextView(this).apply {
            text = historyDateLabel(this@HistoryActivity, r.dataHora); textSize = 12f; setTextColor(0xFF9AA1AB.toInt()); setSingleLine()
        })
        val eurText = when {
            r.moeda == "EUR" -> null                                          // EUR em EUR: já mostrado ao centro — só UMA vez (Paulo 06-11)
            r.valorEur != null -> "${AmountEditing.display(r.valorEur)} EUR" // taxa gravada no ato
            else -> null                                                      // sem taxa gravada: nada inventado
        }
        eurText?.let { t -> right.addView(TextView(this).apply {
            text = t; textSize = 15f; setTextColor(Color.WHITE); setSingleLine()
        }) }
        card.addView(right, LinearLayout.LayoutParams(HWC, HWC))
        frame.addView(card, FrameLayout.LayoutParams(HMP, HWC).apply { setMargins(hM, vM, hM, vM) })

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        // Segurança (Paulo 17:54:22): SOLTAR só apaga depois de deslizar
        // ~50% da largura do ECRÃ — arrasto curto/scroll cancelado não apaga.
        val limiar = resources.displayMetrics.widthPixels * 0.5f
        var startX = 0f; var startY = 0f; var swiping = false
        card.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = ev.rawX; startY = ev.rawY; swiping = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - startX; val dy = ev.rawY - startY
                    if (!swiping && dx < 0 && abs(dx) > slop && abs(dx) > abs(dy) * 1.3f) {
                        swiping = true; v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (swiping) v.translationX = dx.coerceIn(-v.width * 0.5f, 0f)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (swiping) {
                        // distância do DEDO (não o translationX, que tem cap visual)
                        val dxUp = ev.rawX - startX
                        if (dxUp <= -limiar && ev.actionMasked == MotionEvent.ACTION_UP) {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            deleteExpense(this, r.id)
                            v.animate().translationX(-v.width.toFloat()).alpha(0f).setDuration(160).withEndAction {
                                renderRows()   // recalcula totais mantendo o filtro (main 18:02)
                            }.start()
                        } else {
                            v.animate().translationX(0f).setDuration(140).start()
                        }
                    }
                    v.parent.requestDisallowInterceptTouchEvent(false); true
                }
                else -> true
            }
        }
        return frame
    }
}

/** Seta de voltar ← no tamanho padrão 24dp (regra exata 05-11 21:36),
 * desenhada em canvas — ZERO recursos novos em res/drawable. */
private class BackArrow(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val sc = minOf(width, height).toFloat()
        p.strokeWidth = sc / 10f
        val cx = width / 2f; val cy = height / 2f
        val h = sc / 2f - p.strokeWidth
        c.drawLine(cx - h, cy, cx + h * 0.8f, cy, p)
        c.drawLine(cx - h, cy, cx - h * 0.15f, cy - h * 0.55f, p)
        c.drawLine(cx - h, cy, cx - h * 0.15f, cy + h * 0.55f, p)
    }
}
