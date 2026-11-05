package pt.graveto.calc

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * QuickHistorySheet — «Visão Rápida» (pedido Paulo 15:46:32, imagem Gemini
 * apenas como conceito: NÃO copiar nomes/estrutura da imagem).
 *
 * Folha que sobe do fundo (scrim escuro por trás; tocar fora ou voltar fecha):
 * pega no topo, linha com as 4 primeiras categorias da app (filtro rápido —
 * tocar filtra a lista por essa categoria, tocar de novo remove o filtro;
 * comportamento não destrutivo), os últimos 5 registos REAIS da base
 * («valor moeda - pílula com a categoria na cor da categoria») e
 * «More Transactions ⌄» que abre o ecrã inteiro de Histórico.
 * Fundo da folha #2C2C2C; textos brancos.
 */

internal fun MainActivity.showQuickHistory() {
    if (quickView != null) return
    val scrim = FrameLayout(this).apply {
        setBackgroundColor(0x99000000.toInt())
        setOnClickListener { closeQuickHistory() }
    }
    val rad = dp(18).toFloat()
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF2C2C2C.toInt())
            cornerRadii = floatArrayOf(rad, rad, rad, rad, 0f, 0f, 0f, 0f)
        }
        setPadding(dp(16), dp(8), dp(16), dp(18))
    }
    // Pega (drag handle)
    panel.addView(View(this).apply {
        background = GradientDrawable().apply { setColor(0x66FFFFFF.toInt()); cornerRadius = dp(2).toFloat() }
    }, LinearLayout.LayoutParams(dp(36), dp(4)).apply {
        gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12)
    })

    var filtro: String? = null
    val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val chipsCats = categories.take(4).map { it.nome }   // 4 primeiras do MODELO (não hardcoded — acompanha edições/reordenação)
    val iconViews = HashMap<String, ImageView>()

    fun renderLista() {
        listBox.removeAllViews()
        val rows = listExpenses(this).let { l -> if (filtro == null) l else l.filter { it.categoria == filtro } }.take(5)
        if (rows.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "Sem registos."; textSize = 14f; setTextColor(0x99FFFFFF.toInt())
                setPadding(0, dp(10), 0, dp(10))
            })
            return
        }
        rows.forEach { r ->
            val (cor, _) = catDefFor(this, r.categoria)
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            line.addView(TextView(this).apply {
                text = "${fmt(r.valor)} ${r.moeda}"; textSize = 15f; setTextColor(Color.WHITE); setSingleLine()
            })
            line.addView(TextView(this).apply {
                text = "  -  "; textSize = 15f; setTextColor(0xFF9AA1AB.toInt())
            })
            line.addView(TextView(this).apply {
                text = r.categoria; textSize = 13f; setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD); setSingleLine()
                background = GradientDrawable().apply { setColor(cor); cornerRadius = dp(14).toFloat() }
                setPadding(dp(10), dp(3), dp(10), dp(3))
            })
            listBox.addView(line)
        }
    }

    // Linha dos 4 ícones (filtro rápido — tocar alterna; aro branco = ativo)
    val iconRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    chipsCats.forEach { nome ->
        val (cor, icon) = catDefFor(this, nome)
        val cell = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val iv = ImageView(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cor) }
            setImageResource(icon); scaleType = ImageView.ScaleType.FIT_CENTER
            val p = dp(11); setPadding(p, p, p, p)
            setOnClickListener {
                filtro = if (filtro == nome) null else nome
                iconViews.forEach { (n, v) ->
                    (v.background as GradientDrawable).setStroke(if (n == filtro) dp(2) else 0, Color.WHITE)
                }
                renderLista()
            }
        }
        iconViews[nome] = iv
        cell.addView(iv, LinearLayout.LayoutParams(dp(52), dp(52)))
        iconRow.addView(cell, LinearLayout.LayoutParams(0, WC, 1f))
    }
    panel.addView(iconRow, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = dp(14) })
    panel.addView(listBox, LinearLayout.LayoutParams(MP, WC))

    // «More Transactions ⌄» → abre o ecrã inteiro de Histórico
    panel.addView(TextView(this).apply {
        text = "More Transactions  ⌄"; textSize = 14f; setTextColor(0xFFB9BEC6.toInt())
        gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(2))
        setOnClickListener { closeQuickHistory(); startActivity(android.content.Intent(this@showQuickHistory, HistoryActivity::class.java)) }
    }, LinearLayout.LayoutParams(MP, WC))

    scrim.addView(panel, FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM))
    // tocar no próprio painel não fecha (só o scrim fora dele)
    panel.setOnClickListener { }
    contentBox.addView(scrim, FrameLayout.LayoutParams(MP, MP))
    quickView = scrim
    renderLista()
}

internal fun MainActivity.closeQuickHistory() {
    val q = quickView ?: return
    contentBox.removeView(q)
    quickView = null
}
