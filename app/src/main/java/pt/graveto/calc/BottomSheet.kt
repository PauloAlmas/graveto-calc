package pt.graveto.calc

import android.text.InputType
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import java.util.*
import kotlin.math.abs

/**
 * BottomSheet - category sheets ("Quick save" and "All categories").
 *
 * Tapping a category saves the expense to the SQLite database (DatabaseModule) and shows
 * the "Saved / Undo" pill. The single-tap trigger stays DISABLED
 * (sheetTapTrigger); the sheet now opens by DOUBLE-TAPPING the currency row.
 */

/** Category cell (coloured ball with glyph + name). The cell is a vertical
 * clickable LinearLayout [ball, name] - the tap returns the category. */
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

/** 4-column grid with ALL the categories (shared by the "All categories"
 * and "Quick save" sheets). */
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
 * DOUBLE TAP on a currency row -> "Quick save" sheet (enabled on 07-11):
 * shows the amount and the equivalent in the other currencies, a note field and the grid of
 * ALL categories. Tapping a category saves (with the note) and closes - the complete
 * record in a single gesture, without going through the Pencil.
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
        if (saveExpense(cat.nome)) closeSheet()   // failure/double tap: the sheet stays (saveExpense already warns on error)
    }
    panel.addView(ScrollView(this).apply { addView(grid, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))
    uiSheetPresent(s, uiSheetHeight(0.68f), true)
}


// The bar grid button: sheet with the grid of ALL categories; tapping one saves with the
// current amount and closes. Reuses the generic sheet/scrim/closeSheet.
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
    refreshInfoRow()      // "Today: x EUR": History may have deleted records
    // vc71 (Paulo 07-11 13:12, main review): close the SYSTEM keyboard when
    // closing the sheet - with adjustResize the main layout stays squashed
    // while the IME is open (seen in the screenshot: keyboard over the
    // numeric keypad after saving the note).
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
