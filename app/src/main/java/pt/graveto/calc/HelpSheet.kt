package pt.graveto.calc

import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.TextView

/**
 * HelpSheet — «?» da barra superior: folha (padrão Ui.kt) que explica as funções da app.
 * Texto 100% em strings PT/EN (help_*); cada secção = título azul + parágrafo.
 */
internal fun MainActivity.showHelpSheet() {
    val sections = listOf(
        R.string.help_s1_t to R.string.help_s1_b,   // registar
        R.string.help_s2_t to R.string.help_s2_b,   // lápis / nota
        R.string.help_s3_t to R.string.help_s3_b,   // moedas e gestos
        R.string.help_s4_t to R.string.help_s4_b,   // modo viagem
        R.string.help_s5_t to R.string.help_s5_b,   // histórico
        R.string.help_s6_t to R.string.help_s6_b,   // categorias
        R.string.help_s7_t to R.string.help_s7_b,   // taxas
        R.string.help_s8_t to R.string.help_s8_b,   // janela flutuante
        R.string.help_s9_t to R.string.help_s9_b    // perfis e subcategorias
    )
    dialogSheet(t(R.string.help_title)) { wrap ->
        sections.forEach { (titleRes, bodyRes) ->
            wrap.addView(TextView(this).apply {
                text = t(titleRes); textSize = 15f; setTextColor(UI_ACCENT)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(4), dp(14), dp(4), dp(2))
            }, LinearLayout.LayoutParams(MP, WC))
            wrap.addView(TextView(this).apply {
                text = t(bodyRes); textSize = 14f; setTextColor(UI_TEXT_DIM)
                setLineSpacing(0f, 1.15f)
                setPadding(dp(4), 0, dp(4), dp(2))
            }, LinearLayout.LayoutParams(MP, WC))
        }
    }
}
