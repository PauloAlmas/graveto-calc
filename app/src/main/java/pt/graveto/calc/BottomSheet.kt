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
 * BottomSheet — folhas de categorias («Guardar rápido» e «Todas as categorias»).
 *
 * Tocar numa categoria guarda a despesa na base SQLite (DatabaseModule) e mostra
 * a pílula «Guardado / Desfazer». O gatilho do toque simples continua DESATIVADO
 * (sheetTapTrigger); a folha abre agora por DUPLO TOQUE na linha da moeda.
 */

/** Célula de categoria (bola colorida com glifo + nome). A célula é um LinearLayout
 * vertical [bola, nome] clicável — o toque devolve a categoria. */
internal fun MainActivity.categoryCell(cat: CatDef, onPick: (CatDef) -> Unit): View {
    val cell = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, dp(6), 0, dp(6))
        addTapRipple()
    }
    cell.addView(CatGlyphView(this).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cat.cor) }
        icon = cat.icon
        glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
    }, LinearLayout.LayoutParams(dp(52), dp(52)))
    cell.addView(TextView(this).apply {
        text = cat.nome; setTextColor(0xFFDDDDDD.toInt()); textSize = 11f
        gravity = Gravity.CENTER; maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(2), dp(4), dp(2), 0)
    }, LinearLayout.LayoutParams(MP, WC))
    cell.setOnClickListener {
        if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onPick(cat)
    }
    return cell
}

/** Grelha de 4 colunas com TODAS as categorias (partilhada pelas folhas «Todas as
 * categorias» e «Guardar rápido»). */
internal fun MainActivity.categoryGrid(cats: List<CatDef>, onPick: (CatDef) -> Unit): View {
    val cols = 4
    val grid = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(4), dp(10), dp(16))
    }
    var i = 0
    while (i < cats.size) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (c in 0 until cols) {
            if (i < cats.size) {
                val cat = cats[i]; i++
                row.addView(categoryCell(cat, onPick), LinearLayout.LayoutParams(0, WC, 1f))
            } else row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        grid.addView(row, LinearLayout.LayoutParams(MP, WC))
    }
    return grid
}

/**
 * DUPLO TOQUE na linha de uma moeda → folha «Guardar rápido» (ativada em 07-11):
 * mostra o valor e o equivalente nas outras moedas, um campo de nota e a grelha de
 * TODAS as categorias. Tocar numa categoria guarda (com a nota) e fecha — o registo
 * completo num só gesto, sem passar pelo Lápis.
 */
internal fun MainActivity.openSheet() {
    if (sheet != null || !onConverter || drawer != null) return
    hideAmountKeyboard()
    val v = valueForSaving()
    if (v == null || v == 0.0) { toast(t(R.string.enter_amount_first)); return }
    val code = selected.getOrNull(sel) ?: base
    val others = ArrayList<String>()
    selected.forEachIndexed { i, c ->
        if (i != sel) conv(v, code, c)?.let { others.add(fmt(it) + " " + c) }
    }
    val s = uiSheetShell(t(R.string.quick_save_title, fmt(v), code)) { closeSheet() }
    val panel = s.panel
    if (others.isNotEmpty()) panel.addView(TextView(this).apply {
        text = "≈ " + others.joinToString("  ·  "); textSize = 13f; setTextColor(UI_TEXT_DIM)
        gravity = Gravity.CENTER; setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(16), 0, dp(16), dp(8))
    }, LinearLayout.LayoutParams(MP, WC))
    val note = uiInput(t(R.string.quick_save_note_hint)).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setText(pendingNote)
    }
    panel.addView(note, LinearLayout.LayoutParams(MP, dp(46)).apply { setMargins(dp(20), dp(2), dp(20), dp(6)) })
    val grid = categoryGrid(categories) { cat ->
        pendingNote = note.text.toString().trim()
        if (saveExpense(cat.nome)) closeSheet()   // falha/duplo toque: a folha fica (saveExpense já avisa se for erro)
    }
    panel.addView(ScrollView(this).apply { addView(grid, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))
    uiSheetPresent(s, uiSheetHeight(0.68f), true)
}


// «⊞» da barra: folha com a grelha de TODAS as categorias; toque numa grava com o
// valor atual e fecha. Reutiliza sheet/scrim/closeSheet genéricos.
internal fun MainActivity.openAllCategoriesSheet() {
    if (sheet != null || drawer != null || !onConverter) return
    val cats = loadCategoriesFromDb(this)
    if (cats.isEmpty()) return
    val s = uiSheetShell(t(R.string.ui_001)) { closeSheet() }
    val grid = categoryGrid(cats) { cat -> saveExpense(cat.nome); closeSheet() }
    s.panel.addView(ScrollView(this).apply { addView(grid, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))
    uiSheetPresent(s, uiSheetHeight(0.60f), false)
}

internal fun MainActivity.closeSheet() {
    val panel = sheet ?: return
    val dim = scrim
    sheet = null; scrim = null
    refreshInfoRow()      // «Hoje: x EUR»: o Histórico pode ter apagado registos
    // vc71 (Paulo 07-11 13:12, revisao main): fechar o teclado do SISTEMA ao
    // fechar a folha — com adjustResize o layout principal fica esmagado
    // enquanto o IME estiver aberto (visto na captura: teclado sobre o
    // teclado numérico apos guardar a nota).
    (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
        .hideSoftInputFromWindow(panel.windowToken, 0)
    dim?.animate()?.alpha(0f)?.setDuration(180)?.start()
    panel.animate().translationY(panel.height.toFloat()).setDuration(200)
        .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction {
            contentBox.removeView(panel)
            dim?.let { contentBox.removeView(it) }
        }.start()
}

internal fun MainActivity.sheetTapTrigger(ev: MotionEvent): Boolean {
    if (!onConverter || drawer != null || gestureBusy || gestureMode != 0) return false
    val row = rowViews.getOrNull(sel) ?: return false
    val rect = android.graphics.Rect()
    if (!row.getGlobalVisibleRect(rect) || !rect.contains(ev.rawX.toInt(), ev.rawY.toInt())) return false
    if ((activeEditor as? CalcAmountEditor)?.hitsNumber(ev.rawX, ev.rawY) == true) return false
    val slop = ViewConfiguration.get(this).scaledTouchSlop
    if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) return false
    openSheet()
    return sheet != null
}
