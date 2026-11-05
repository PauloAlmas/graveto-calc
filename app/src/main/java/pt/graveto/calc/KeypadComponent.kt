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
 * KeypadComponent — o teclado numérico.
 *
 * Bloco ISOLADO do teclado: construção das teclas e a lógica de entrada
 * (key/eval). O redesenho faz-se SÓ neste ficheiro, sem tocar na lista de
 * moedas nem nos gestos.
 *
 * Layout ATUAL (vc36) — grelha rígida de Paulo 15:11:45 + 15:12:30:
 * 4 colunas EXATAS com weight=1 em todos os botões (25% largura), margens
 * uniformes dp2, cornerRadius 16dp, 5 linhas:
 * 789÷ / 456× / 123− / ,0 00+ / ⌫C= (o «=» verde #00C853 ocupa 2 colunas).
 * Números #2C2C2C, operadores #4A4A4A. Partilha fora do teclado (preservada).
 */

// ------------------------------------------------------------ calculadora
internal fun MainActivity.eval(s0: String): Double? = LiveExpression.evaluate(s0)

// dp fracionário (geometria medida da maquete 019v3, densidade real do dispositivo 1.75)
internal fun MainActivity.dpf(v: Float) = (v * resources.displayMetrics.density).toInt()

internal fun MainActivity.key(k: String) {
    // Valor mantido após gravar (Paulo 16:14:10): a PRIMEIRA tecla de um novo
    // número (dígito, «00» ou «,») inicia um NOVO número — não acrescenta ao
    // valor guardado. Operadores, «=», «⌫» e «C» mantêm a semântica sobre o
    // valor visível (continuar o cálculo / editar / limpar) e retomam a edição.
    if (awaitingNewInput) {
        awaitingNewInput = false
        if (k != "⌫" && k != "C" && k != "=" && k != "+" && k != "−" && k != "×" && k != "÷") {
            expr = ""
            retainedValue = null
        }
    }
    val editor = activeEditor
    val start = editor?.selectionStart?.coerceAtLeast(0) ?: expr.length
    val end = editor?.selectionEnd?.coerceAtLeast(0) ?: start
    val change = if(k == "=") {
        val value = retainedValue ?: eval(expr)
        if(value == null || !value.isFinite()) { toast(t(R.string.ui_036)); return }
        retainedValue = value
        val result = AmountEditing.editDisplay(value); AmountEditing.Change(result, result.length)
    } else { retainedValue = null; AmountEditing.key(expr, start, end, k) }
    expr = change.text
    if(editor != null) {
        updatingEditor = true
        editor.setText(expr.replace('.', ','))
        editor.setSelection(change.cursor.coerceIn(0,expr.length))
        updatingEditor = false
        editor.requestFocus()
        refreshAmounts()
    } else renderConverter()
    saveState()
}

private fun MainActivity.keyButton(label: String, color: Int, size: Float, bold: Boolean, onTap: () -> Unit): TextView {
    return TextView(this).apply {
        addTapRipple()
        text = label
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(if (bold) 0xFF111418.toInt() else Color.WHITE)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(color); cornerRadius = dp(16).toFloat() }
        setOnClickListener {
            if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onTap()
        }
    }
}

internal fun MainActivity.buildKeypad(): View {
    val digits = 0xFF2C2C2C.toInt()      // números (cor exata indicada por Paulo)
    val ops    = 0xFF4A4A4A.toInt()      // operadores (cor exata indicada por Paulo)
    val green  = 0xFF00C853.toInt()      // «=» (cor exata indicada por Paulo)
    val margin = dp(2)

    val pad = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(0xFF14171C.toInt())
        setPadding(dp(6), dp(2), dp(6), dp(2))
    }

    // Grelha rígida 4 col × 5 linhas (Paulo 15:11:45 + 15:12:30): weight=1 em TODOS os
    // botões (25% da largura), margens uniformes dp2, cornerRadius 16dp.
    val rows = listOf(
        listOf("7", "8", "9", "÷"),
        listOf("4", "5", "6", "×"),
        listOf("1", "2", "3", "−"),
        listOf(".", "0", "00", "+"))
    for (r in rows) {
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((c, k) in r.withIndex()) {
            val tv = keyButton(if (k == ".") "," else k, if (c == 3) ops else digits, 27.5f, false) {
                if (k == "00") { key("0"); key("0") } else key(k)
            }
            line.addView(tv, LinearLayout.LayoutParams(0, MP, 1f).apply { setMargins(margin, margin, margin, margin) })
        }
        pad.addView(line, LinearLayout.LayoutParams(MP, 0, 1f))
    }

    // Linha 5 (Paulo 15:12:30): [⌫][C][= verde a ocupar as 2 colunas da direita].
    // Partilha REMOVIDA do teclado a pedido — função share() e ic_share.xml preservados
    // no código para reposicionamento futuro (ex: topo), sem ação agora.
    val base = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    base.addView(keyButton("⌫", digits, 27.5f, false) { key("⌫") },
        LinearLayout.LayoutParams(0, MP, 1f).apply { setMargins(margin, margin, margin, margin) })
    base.addView(keyButton("C", digits, 27.5f, false) { key("C") },
        LinearLayout.LayoutParams(0, MP, 1f).apply { setMargins(margin, margin, margin, margin) })
    base.addView(keyButton("=", green, 30f, true) { key("=") },
        LinearLayout.LayoutParams(0, MP, 2f).apply { setMargins(margin, margin, margin, margin) })
    pad.addView(base, LinearLayout.LayoutParams(MP, 0, 1f))

    return pad
}
