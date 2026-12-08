package pt.graveto.calc

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import java.util.*

/**
 * KeypadComponent - the numeric keypad.
 *
 * ISOLATED keypad block: key construction and the input logic
 * (key/eval). Redesigns happen ONLY in this file, without touching the currency
 * list or the gestures.
 *
 * CURRENT layout (vc36) - rigid grid from Paulo 15:11:45 + 15:12:30:
 * EXACTLY 4 columns with weight=1 on all buttons (25% width), uniform
 * dp2 margins, 16dp cornerRadius, 5 rows:
 * 789/ 456* 123- ,0 00+ and backspace/C/= (the green #00C853 "=" takes 2 columns).
 * Numbers #2C2C2C, operators #4A4A4A. Sharing outside the keypad (preserved).
 */

// ------------------------------------------------------------ calculator
internal fun MainActivity.eval(s0: String): Double? = LiveExpression.evaluate(s0)

// fractional dp (geometry measured from mock 019v3, real device density 1.75)
internal fun MainActivity.dpf(v: Float) = (v * resources.displayMetrics.density).toInt()

internal fun MainActivity.key(k: String) {
    // Amount kept after saving (Paulo 16:14:10): the FIRST key of a new
    // number (digit, "00" or ",") starts a NEW number - it does not append to the
    // saved amount. Operators, "=", backspace and "C" keep their semantics on the
    // visible amount (continue the calculation / edit / clear) and resume editing.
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
    val digits = 0xFF2C2C2C.toInt()      // digits (exact colour specified by Paulo)
    val ops    = 0xFF4A4A4A.toInt()      // operadores (cor exata indicada por Paulo)
    val green  = 0xFF00C853.toInt()      // «=» (cor exata indicada por Paulo)
    val margin = dp(2)

    val pad = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(0xFF14171C.toInt())
        setPadding(dp(6), dp(2), dp(6), dp(2))
    }

    // Rigid 4-col x 5-row grid (Paulo 15:11:45 + 15:12:30): weight=1 on ALL
    // buttons (25% of the width), uniform dp2 margins, 16dp cornerRadius.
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

    // Row 5 (Paulo 15:12:30): [backspace][C][green = taking the 2 right columns].
    // Sharing REMOVED from the keypad on request - share() function and ic_share.xml preserved
    // in the code for future repositioning (e.g. top), with no action now.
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
